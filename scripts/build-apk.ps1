# Builds FileForge's APK with the SSD's shared build script (build-apk.ps1 at the SSD root).
# app\build.gradle.kts reads keystore.properties at the project root; the script copies it (and the keystore) in for the build and removes them after. Both are git-ignored.
# INTERNET and storage permissions are forbidden (S1, S2).
#   powershell -ExecutionPolicy Bypass -File scripts\build-apk.ps1            # signed release -> apps\Android app\FileForge\
#   powershell -ExecutionPolicy Bypass -File scripts\build-apk.ps1 -DebugApk  # debug build, with the self-tests
#   powershell -ExecutionPolicy Bypass -File scripts\build-apk.ps1 -Check     # shows what it would do
# Don't build with a hand-typed "Start-Process -Wait": it waits for Gradle's daemon and never returns.
param([switch]$DebugApk, [switch]$KeepDaemon, [switch]$Check)
$shared = Join-Path $PSScriptRoot "..\..\..\build-apk.ps1"
if (-not (Test-Path $shared)) { throw "Shared build script not found at $shared (this repo must sit in <SSD>\github\)." }
$forbid = "INTERNET", "ACCESS_NETWORK_STATE", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "MANAGE_EXTERNAL_STORAGE" | ForEach-Object { "android.permission.$_" }
& $shared -Project (Join-Path $PSScriptRoot "..") -App "FileForge" -Signing properties-file -PropertiesDest "." -KeysName fileforge -ForbidPermissions $forbid -DebugApk:$DebugApk -KeepDaemon:$KeepDaemon -Check:$Check
exit $LASTEXITCODE
