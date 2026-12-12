# FSX Quick Runner
# cd to FSX folder first, then: .\run.ps1

Write-Host "=== FSX Build & Run ===" -ForegroundColor Cyan

# Build
Write-Host "Building..." -ForegroundColor Yellow
.\gradlew.bat assembleDebug
if ($LASTEXITCODE -ne 0) { Write-Host "BUILD FAILED - check errors above" -ForegroundColor Red; exit 1 }

# Check device
$d = adb devices | Select-String "device$"
if (-not $d) { Write-Host "No phone connected via USB" -ForegroundColor Red; exit 1 }

# Install
Write-Host "Installing on phone..." -ForegroundColor Yellow
adb install -r app\build\outputs\apk\debug\app-debug.apk

# Launch
Write-Host "Launching FSX..." -ForegroundColor Yellow
adb shell am start -n dev.renomerx.fsx.debug/dev.renomerx.fsx.MainActivity

Write-Host "Done! FSX is running." -ForegroundColor Green
Write-Host "Logs below (Ctrl+C to stop):" -ForegroundColor Gray
adb logcat -s Timber:V AndroidRuntime:E