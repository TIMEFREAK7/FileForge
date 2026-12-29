#!/usr/bin/env python3
"""UI checks that need a running app: B2 (rotation), B3 (donut at the edge), B5 (Back), B7 (file:// share),
and Home (Pick files stays put above the bottom bar).

Drives a debug build on an EMULATOR over adb (it changes rotation, dark mode and font size, then puts
them back). Install the app first; a fresh install is fine, the first-run folder is picked here.

  python scripts/ui_check.py             all the UI checks
  python scripts/ui_check.py b3 b7       only these
  python scripts/ui_check.py home-upright home-sideways   these also save screenshots of Home in screenshots/
  python scripts/ui_check.py self-test   the app's own Quick self-tests, read off the screen
  python scripts/ui_check.py self-test-full   the same with 1,000 damaged files per format
"""
import re
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET
from pathlib import Path

APP = "io.github.timefreak7.fileforge"
ACTIVITY = f"{APP}/.MainActivity"
DUMP = "/sdcard/ffcheck.xml"
SHOTS = Path("screenshots")
failures = []


def adb(*args):
    return subprocess.run(["adb", "-e", *args], capture_output=True, text=True, encoding="utf-8", timeout=60).stdout


def sh(command):
    return adb("shell", command)


def nodes():
    raw = sh(f"uiautomator dump {DUMP} >/dev/null 2>&1; cat {DUMP}; rm -f {DUMP}")
    try:
        return list(ET.fromstring(raw[raw.index("<?xml"):]).iter("node"))
    except (ValueError, ET.ParseError):
        return []


def find(text, exact=False):
    """The first node whose text or description holds [text]."""
    for n in nodes():
        for value in (n.get("text"), n.get("content-desc")):
            if value and (value.lower() == text.lower() if exact else text.lower() in value.lower()):
                return n
    return None


def wait(text, seconds=15, exact=False):
    end = time.time() + seconds
    while time.time() < end:
        n = find(text, exact)
        if n is not None:
            return n
    return None


def centre(node):
    x0, y0, x1, y1 = map(int, re.findall(r"\d+", node.get("bounds")))
    return (x0 + x1) // 2, (y0 + y1) // 2


def tap(text, seconds=15, exact=False):
    n = wait(text, seconds, exact)
    if n is None:
        seen = [t for t in (n.get("text") or n.get("content-desc") for n in nodes()) if t]
        raise SystemExit(f"Set-up step failed: \"{text}\" is not on screen. On screen: {seen}")
    x, y = centre(n)
    sh(f"input tap {x} {y}")


def check(name, ok, detail=""):
    print(("PASS  " if ok else "FAIL  ") + name + (f": {detail}" if detail else ""), flush=True)
    if not ok:
        failures.append(name)


def test_pdf(pages):
    kids = b" ".join(b"%d 0 R" % (3 + i) for i in range(pages))
    objects = [b"<</Type/Catalog/Pages 2 0 R>>", b"<</Type/Pages/Count %d/Kids[%s]>>" % (pages, kids)]
    objects += [b"<</Type/Page/Parent 2 0 R/MediaBox[0 0 595 842]/Resources<<>>>>"] * pages
    out, offsets = b"%PDF-1.4\n", []
    for i, body in enumerate(objects, 1):
        offsets.append(len(out))
        out += b"%d 0 obj\n%s\nendobj\n" % (i, body)
    xref = len(out)
    size = len(objects) + 1
    out += b"xref\n0 %d\n" % size + b"0000000000 65535 f \n" + b"".join(b"%010d 00000 n \n" % o for o in offsets)
    return out + b"trailer<</Size %d/Root 1 0 R>>\nstartxref\n%d\n%%%%EOF\n" % (size, xref)


def shared_uri(name, pages=2):
    """Puts a PDF in Downloads and returns its content:// address."""
    with tempfile.TemporaryDirectory() as d:
        local = Path(d) / name
        local.write_bytes(test_pdf(pages))
        adb("push", str(local), f"/sdcard/Download/{name}")
    sh(f"content call --uri content://media --method scan_file --arg /sdcard/Download/{name}")
    row = sh(f"content query --uri content://media/external/file --projection _id --where \"_display_name='{name}'\"")
    ids = re.findall(r"_id=(\d+)", row)
    if not ids:
        raise SystemExit(f"Set-up step failed: {name} did not reach the media store.")
    return f"content://media/external/file/{ids[-1]}"


def open_with(uri):
    sh(f"am start -n {ACTIVITY} -a android.intent.action.VIEW -d {uri} -t application/pdf --grant-read-uri-permission")


def density():
    return int(re.findall(r"\d+", sh("wm density"))[-1]) / 160


def undo_enabled():
    # Undo is the last item of the toolbar, which scrolls sideways under this hint.
    hint = wait("Drag to draw.", 5)
    if hint is None:
        return False
    y = centre(hint)[1] + 40 * density()
    n = find("Undo", exact=True)
    for _ in range(4):
        if n is not None:
            break
        sh(f"input swipe 600 {y:.0f} 100 {y:.0f} 300")
        n = find("Undo", exact=True)
    if n is None:
        return False
    # Compose puts "enabled" on the button around the label.
    bounds = centre(n)
    around = [m for m in nodes() if m.get("clickable") == "true" and m.get("class", "").endswith(("Button", "View"))]
    for m in around:
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", m.get("bounds")))
        if x0 <= bounds[0] <= x1 and y0 <= bounds[1] <= y1 and x1 - x0 < 500:
            return m.get("enabled") == "true"
    return False


def open_editor_with_mark(uri):
    open_with(uri)
    tap("Sign & mark up", exact=True)
    if wait("Page 1 of 2") is None:
        raise SystemExit("Set-up step failed: the editor did not open.")
    tap("Box", exact=True)
    x, y = centre(wait("Page 1", exact=True))
    sh(f"input swipe {x - 150} {y - 150} {x + 150} {y + 150} 400")


def set_up():
    for command in ("settings put system accelerometer_rotation 0", "settings put system user_rotation 0",
                    "settings put system font_scale 1.0", "cmd uimode night no",
                    f"pm grant {APP} android.permission.POST_NOTIFICATIONS", f"am force-stop {APP}"):
        sh(command)
    sh(f"am start -n {ACTIVITY}")
    # A slow emulator can take a while to show either screen.
    end = time.time() + 40
    while time.time() < end and find("Choose folder", exact=True) is None and find("Pick files") is None:
        pass
    if find("Choose folder", exact=True) is not None:
        tap("Choose folder", exact=True)
        tap("Use this folder")
        tap("Allow", exact=True)
    if wait("Pick files") is None:
        raise SystemExit("Set-up step failed: Home did not open.")


def b2(uri):
    open_editor_with_mark(uri)
    check("B2 set-up: a mark is on the page", undo_enabled())
    for name, on, off in (
        ("rotation", "settings put system user_rotation 1", "settings put system user_rotation 0"),
        ("dark mode", "cmd uimode night yes", "cmd uimode night no"),
        ("font size", "settings put system font_scale 1.3", "settings put system font_scale 1.0"),
    ):
        sh(on)
        time.sleep(2)
        kept = wait("Page 1 of 2", 4) is not None
        sh(off)
        time.sleep(2)
        check(f"B2 {name} keeps the editor and its marks", kept and undo_enabled())
        if not kept:
            open_editor_with_mark(uri)
    # Android stopping the app loses the marks (by design), but the same PDF must open again.
    sh("input keyevent HOME")
    time.sleep(2)
    sh(f"am kill {APP}")
    sh(f"am start -n {ACTIVITY} -a android.intent.action.MAIN -c android.intent.category.LAUNCHER")
    back = wait("Page 1 of 2") is not None
    check("B2 the open PDF comes back after Android stops the app", back)
    sh(f"am force-stop {APP}; am start -n {ACTIVITY}")
    wait("Pick files")


def b5(uri):
    open_editor_with_mark(uri)
    sh("input keyevent BACK")
    asked = wait("Keep editing", 4, exact=True) is not None
    check("B5 Back in the editor asks before discarding marks", asked)
    if asked:
        tap("Keep editing", exact=True)
        check("B5 Keep editing keeps the marks", undo_enabled())
        sh("input keyevent BACK")
        tap("Discard", exact=True)
        check("B5 Discard closes the editor", wait("Pick files", 5) is not None)
    open_with(uri)
    tap("Edit pages", exact=True)
    wait("2 pages")  # Select all does nothing until the pages are in
    tap("Select all", exact=True)
    tap("Rotate", exact=True)
    sh("input keyevent BACK")
    asked = wait("Keep editing", 4, exact=True) is not None
    check("B5 Back in the organiser asks before discarding changes", asked)
    if asked:
        tap("Discard", exact=True)
    open_with(uri)
    tap("Edit pages", exact=True)
    wait("2 pages")
    sh("input keyevent BACK")
    check("B5 Back with no changes closes at once", wait("Pick files", 5) is not None)


def b3(uri):
    # Recents needs one output; two copies of the page saved as one PDF will do.
    open_with(uri)
    tap("Edit pages", exact=True)
    wait("2 pages")
    tap("Save as PDF", exact=True)
    row = wait("Long-press to convert again", 30)
    if row is None:
        raise SystemExit("Set-up step failed: nothing in Recents.")
    x0, y0, x1, y1 = map(int, re.findall(r"\d+", row.get("bounds")))
    y = (y0 + y1) // 2
    for side, x in (("left", x0 + 8), ("right", x1 - 8)):
        # Held well past the 600 ms that opens a segment's options, with the finger still.
        sh(f"input motionevent DOWN {x} {y}; sleep 1.8; input motionevent UP {x} {y}")
        check(f"B3 long-press at the {side} edge, finger still, only opens the donut", wait("Tap a format", 5) is not None)
        if side == "left":
            segment = find("JPG pages", exact=True)
        sh("input keyevent BACK")
        sh(f"am force-stop {APP}; am start -n {ACTIVITY}")
        wait("Long-press to convert again", 15)
    # A finger that moves still picks: press near the left edge (the ring is still nudged there), slide onto a segment, lift.
    # Not in the outer 30 dp: Android takes a slide from there as Back. It gives up on a held finger, but adb gives each
    # event a new start time, so the hold does not count.
    if segment is None:
        raise SystemExit("Set-up step failed: the donut did not open at the left edge.")
    x = round(40 * density())
    sx, sy = centre(segment)
    steps = "; ".join(f"input motionevent MOVE {x + (sx - x) * i // 4} {y + (sy - y) * i // 4}" for i in range(1, 5))
    sh(f"input motionevent DOWN {x} {y}; sleep 1; {steps}; sleep 0.2; input motionevent UP {sx} {sy}")
    ok = wait(".jpg. Long-press", 20) is not None
    shown = "" if ok else f"; on screen: {[n.get('text') for n in nodes() if n.get('text')]}"
    check("B3 a finger that moved onto a segment converts on lift", ok, f"pressed {x},{y}, lifted {sx},{sy}, navigation mode {sh('settings get secure navigation_mode').strip()}{shown}")


def b7(_uri):
    # A path inside the app's own storage, as a hostile app would send it.
    sh(f"am force-stop {APP}; am start -n {ACTIVITY}")
    wait("Pick files")
    private = f"file:///data/data/{APP}/files/secret.pdf"
    sh(f"am start -n {ACTIVITY} -a android.intent.action.SEND -t application/pdf --eu android.intent.extra.STREAM {private}")
    check("B7 a shared file:// address is ignored", wait("Tap a format", 4) is None)


def bounds(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds"))))


def home_state():
    """Pick files' bounds (None when it is not on screen) and the Recents rows as (description, bounds), top to bottom."""
    shown = nodes()
    button = None
    label = next((n for n in shown if n.get("text") == "Pick files"), None)
    if label is not None:
        x, y = centre(label)
        # The whole button is the smallest clickable thing around its label.
        around = [b for b in (bounds(n) for n in shown if n.get("clickable") == "true") if b[0] <= x <= b[2] and b[1] <= y <= b[3]]
        button = min(around, key=lambda b: (b[2] - b[0]) * (b[3] - b[1]), default=None)
    rows = [(n.get("content-desc"), bounds(n)) for n in shown if "Long-press to convert again" in (n.get("content-desc") or "")]
    return button, sorted(rows, key=lambda r: r[1][1])


def scroll_home(width, height, to_end):
    """Flings Home towards its end or top, swipes sent together to save time."""
    low, high = round(height * 0.5), round(height * 0.15)
    a, b = (low, high) if to_end else (high, low)
    sh(f"for i in 1 2 3 4 5 6 7 8 9 10 11 12; do input swipe {width // 2} {a} {width // 2} {b} 150; done")
    time.sleep(1.5)


def screenshot(name):
    SHOTS.mkdir(exist_ok=True)
    png = subprocess.run(["adb", "-e", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout
    (SHOTS / f"{name}.png").write_bytes(png)


def home(modes):
    open_with(shared_uri("ffhome.pdf", 12))
    tap("JPG pages", exact=True)
    tap("Jobs", exact=True)
    if wait("12 saved", 40) is None:
        raise SystemExit("Set-up step failed: the 12 pages were not saved.")
    # A fresh start clears the "View" message, which would sit over the list.
    sh(f"am force-stop {APP}; am start -n {ACTIVITY}")
    wait("Pick files")
    for name, commands in modes:
        for command in commands:
            sh(command)
        time.sleep(3)
        width, height = bounds(nodes()[0])[2:]
        file = name.replace(", ", "-").replace(" ", "-")
        scroll_home(width, height, to_end=False)
        before, top_rows = home_state()
        screenshot(f"{file}-top")
        for _ in range(3):  # at the largest text, sideways, one round can stop a row short
            scroll_home(width, height, to_end=True)
            after, rows = home_state()
            if rows and "_p012." in rows[-1][0]:
                break
        screenshot(f"{file}-end")
        check(f"Home {name}: Pick files stays put while Recents scrolls",
              before is not None and before == after and top_rows != rows, f"{before} then {after}")
        # The last page is the last file, so this also proves the list was scrolled to its end.
        clear = bool(rows and after) and "_p012." in rows[-1][0] and rows[-1][1][3] <= after[1]
        check(f"Home {name}: the last file ends above the button", clear, str(rows[-1:]))
        if rows:
            x0, y0, x1, y1 = rows[-1][1]
            x, y = x0 + (x1 - x0) // 4, (y0 + y1) // 2
            sh(f"input motionevent DOWN {x} {y}; sleep 1.8; input motionevent UP {x} {y}")
            opened = wait("Tap a format", 5) is not None
            check(f"Home {name}: long-press on the last file opens the donut", opened)
            if opened:
                sh("input keyevent BACK")
                time.sleep(1)
            else:
                screenshot(f"{file}-long-press-failed")
    tap("Jobs", exact=True)
    time.sleep(1)
    check("Home: Pick files is not on the Jobs tab", find("Pick files") is None)


UPRIGHT, SIDEWAYS = "settings put system user_rotation 0", "settings put system user_rotation 1"
NORMAL, LARGEST = "settings put system font_scale 1.0", "settings put system font_scale 2.0"


def home_upright(_uri):
    home((("upright", (UPRIGHT, NORMAL)), ("upright, largest text", (UPRIGHT, LARGEST)),
          ("dark", (NORMAL, "cmd uimode night yes"))))


def home_sideways(_uri):
    home((("sideways", (SIDEWAYS, NORMAL)), ("sideways, largest text", (SIDEWAYS, LARGEST))))


def self_test(size, seconds):
    """Runs the Quick or Full self-tests and prints every result line."""
    tap("Settings", exact=True)
    for _ in range(12):
        if find("Run self-tests") is not None:
            break
        sh("input swipe 500 1600 500 500 200")
    tap("Run self-tests")
    tap(size, exact=True)
    summary = wait_any(("checks passed", "checks failed"), seconds)
    print(summary.get("text") if summary is not None else "The self-tests did not finish.", flush=True)
    lines, still = [], 0
    while still < 2:
        new = [t for t in (n.get("text") or "" for n in nodes()) if t[:1] in "\u2705\u274c\u2139" and t and t not in lines]
        lines += new
        still = 0 if new else still + 1
        sh("input swipe 500 1700 500 700 300")
    print("\n".join(lines))
    if summary is None or "passed" not in summary.get("text"):
        failures.append("self-tests")


def wait_any(texts, seconds):
    end = time.time() + seconds
    while time.time() < end:
        shown = nodes()
        for n in shown:
            if any(t in (n.get("text") or "") for t in texts):
                return n
        time.sleep(5)
    return None


def main():
    if "emulator" not in adb("get-serialno"):
        raise SystemExit("No emulator is running. This script changes device settings, so it does not run on a phone.")
    try:
        set_up()
        if sys.argv[1:] in (["self-test"], ["self-test-full"]):
            self_test(*(("Full", 2100) if sys.argv[1] == "self-test-full" else ("Quick", 1200)))
            return 1 if failures else 0
        uri = shared_uri("ffcheck.pdf")
        for name, run in (("b2", b2), ("b5", b5), ("b3", b3), ("b7", b7), ("home-upright", home_upright), ("home-sideways", home_sideways)):
            if not sys.argv[1:] or name in sys.argv[1:]:
                run(uri)
    finally:
        for command in ("settings put system user_rotation 0", "settings put system font_scale 1.0", "cmd uimode night no",
                        "rm -f /sdcard/Download/ffcheck.pdf /sdcard/Download/ffhome.pdf"):
            sh(command)
    print(f"{len(failures)} failed" if failures else "All passed")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
