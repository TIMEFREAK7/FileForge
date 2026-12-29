#!/usr/bin/env python3
"""S4: file parsers may only be used by the code that runs in a parser process.

Android's own image decoders are part of the system and always loaded, so a running app cannot show who used
them. This reads the source instead: each parser may appear only in the files listed for it. The self-test
"S4: PDF parsers loaded in the main process" covers PDFs in the running app.

  python scripts/check_parsers.py              checks the source
  python scripts/check_parsers.py --self-test  checks that a misplaced parser is caught
"""
import re
import sys
from pathlib import Path

SELF_TEST = "SelfTest.kt"  # debug only, on files it made itself
RULES = [
    # (what, pattern, files that may use it)
    ("Android's image decoder", r"\bImageDecoder\s*\.", {"ImageConverter.kt", SELF_TEST}),
    # PdfEdit: stamps, in the isolated process. The other two: signatures and text FileForge drew itself.
    ("BitmapFactory", r"\bBitmapFactory\s*\.\s*decode|\bBitmapRegionDecoder\b", {"PdfEdit.kt", "Signatures.kt", "PdfEditorScreen.kt"}),
    # ImageEngineClient: writes photo details into the output FileForge just encoded.
    ("ExifInterface", r"\bExifInterface\s*\(", {"ImageConverter.kt", "ImageEngineClient.kt", SELF_TEST}),
    ("Android's PDF renderer", r"\bPdfRenderer\s*\(", {"PdfOps.kt"}),
    ("PDFBox", r"\bcom\.tom_roush\b", {"PdfOps.kt", "PdfEdit.kt", "SharedContent.kt", "FdRandomAccess.kt", "PdfEngineService.kt", SELF_TEST}),
    ("media parsers", r"\bMedia(Extractor|MetadataRetriever)\b", set()),
    ("FileForge's image parser", r"\bImageConverter\s*\.\s*(decode|convert|readMetadata)\b", {"ImageEngineService.kt", SELF_TEST}),
    ("FileForge's PDF parser", r"\bPdf(Ops|Edit)\s*\.", {"PdfEngineService.kt", "PdfOps.kt", "PdfEdit.kt", "SharedContent.kt"}),
]


def problems(name, source):
    source = re.sub(r"/\*.*?\*/|//[^\n]*", "", source, flags=re.S)
    if name == SELF_TEST:
        source = re.sub(r"val PDF_PARSERS = listOf\(.*?\)", "", source, flags=re.S)  # names only, checked below
    return [what for what, pattern, allowed in RULES if name not in allowed and re.search(pattern, source)]


def main():
    if sys.argv[1:] == ["--self-test"]:
        bad = "val b = BitmapFactory.decodeStream(s); val r = PdfRenderer(fd); PdfOps.info(fd, \"\")"
        ok = len(problems("JobQueue.kt", bad)) == 3 and not problems("JobQueue.kt", "// PdfRenderer(fd)") and not problems("PdfOps.kt", "PdfRenderer(fd)")
        print("Self-test passed" if ok else "Self-test FAILED")
        return 0 if ok else 1
    root = Path(__file__).resolve().parent.parent
    # engine-media is a spike the app does not include.
    files = [f for f in root.glob("*/src/main/**/*") if f.suffix in (".kt", ".java") and f.relative_to(root).parts[0] != "engine-media"]
    sources = {f: f.read_text(encoding="utf-8") for f in files}
    found = [f"S4: {f.relative_to(root).as_posix()} uses {what}" for f, s in sources.items() for what in problems(f.name, s)]
    # The running check looks classes up by name, and a renamed class would never be found.
    listed = re.search(r"val PDF_PARSERS = listOf\((.*?)\)", next(s for f, s in sources.items() if f.name == SELF_TEST), re.S)
    names = re.findall(r'"([\w.]+)"', listed.group(1)) if listed else []
    code = "\n".join(s for f, s in sources.items() if f.name != SELF_TEST)
    for name in names:
        package, simple = name.rsplit(".", 1)
        if f"import {name}\n" not in code and not (f"package {package}\n" in code and re.search(rf"\bobject {simple}\b", code)):
            found.append(f"S4: the self-test looks for {name}, which no longer exists")
    if not names:
        found.append("S4: the self-test's list of PDF parsers is missing")
    print("\n".join(found) if found else f"S4: parsers are only used where they may be ({len(files)} files, {len(names)} class names)")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
