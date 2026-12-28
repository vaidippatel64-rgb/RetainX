$ErrorActionPreference = "Stop"

$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) {
    Write-Error "ADB not found at $adb. Please verify Android SDK Platform-Tools is installed."
    exit 1
}

Write-Host "Forwarding local TCP port 8787 to CurveGuard on your Android phone..." -ForegroundColor Cyan
& $adb forward tcp:8787 tcp:8787
if ($LASTEXITCODE -ne 0) {
    Write-Warning "ADB port forward failed. Make sure your phone is connected via USB with USB Debugging enabled."
    Write-Host "Or open the Wi-Fi / Hotspot URL shown inside CurveGuard -> Settings on your phone." -ForegroundColor Yellow
    exit 1
}

Write-Host ""
Write-Host "CurveGuard Laptop Web Sync is active!" -ForegroundColor Green
Write-Host "  Planner App : http://localhost:8787/" -ForegroundColor White
Write-Host "  Vault App   : http://localhost:8787/vault" -ForegroundColor Yellow
Write-Host "  Tip: On the same Wi-Fi/Hotspot without USB, open the LAN IP shown in CurveGuard Settings." -ForegroundColor Gray
Write-Host ""

Start-Process "http://localhost:8787/"
