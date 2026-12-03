# Lệnh tắt cài / chạy / gỡ SHA Bank. Gọi qua sha.cmd ở thư mục gốc:  .\sha <lệnh> [emu|phone|serial]
param(
    [string]$cmd = "help",
    [string]$target = ""
)
$ErrorActionPreference = "Stop"
Set-Location (Split-Path $PSScriptRoot -Parent)

$pkg = "com.tdtu.mobilebanking"
$apk = "app\build\outputs\apk\debug\app-debug.apk"
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { $adb = "adb" }

function Get-Serial {
    $list = & $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match "\tdevice$" } |
            ForEach-Object { ($_ -split "\t")[0] }
    $list = @($list)
    if ($list.Count -eq 0) { throw "Không thấy máy nào. Mở máy ảo hoặc cắm điện thoại (bật USB debugging) rồi thử lại." }
    if ($target -eq "emu")   { $s = $list | Where-Object { $_ -like "emulator-*" } | Select-Object -First 1 }
    elseif ($target -eq "phone") { $s = $list | Where-Object { $_ -notlike "emulator-*" } | Select-Object -First 1 }
    elseif ($target -ne "")  { $s = $target }
    elseif ($list.Count -eq 1) { $s = $list[0] }
    else { throw "Đang có nhiều máy: $($list -join ', '). Thêm 'emu' hoặc 'phone' sau lệnh." }
    if (-not $s) { throw "Không thấy máy '$target'. Đang có: $($list -join ', ')" }
    Write-Host ">> Máy: $s" -ForegroundColor Cyan
    return $s
}

function Build([switch]$clean) {
    if ($clean) { Write-Host ">> Xoá app\build" -ForegroundColor Cyan; Remove-Item -Recurse -Force app\build -ErrorAction SilentlyContinue }
    & .\gradlew assembleDebug
    if ($LASTEXITCODE -ne 0) { throw "Build lỗi" }
}

function Install($s) { & $adb -s $s install -r $apk; if ($LASTEXITCODE -ne 0) { throw "Cài lỗi (Xiaomi: bật 'Install via USB' trong Developer options)" } }
function Launch($s)  { & $adb -s $s shell monkey -p $pkg -c android.intent.category.LAUNCHER 1 | Out-Null; Write-Host ">> Đã mở app" -ForegroundColor Green }
function Uninstall($s) { & $adb -s $s uninstall $pkg }

switch ($cmd) {
    "devices"   { & $adb devices -l }
    "build"     { Build }
    "run"       { $s = Get-Serial; Build; Install $s; Launch $s }
    "fresh"     { $s = Get-Serial; Uninstall $s; Build -clean; Install $s; Launch $s }
    "uninstall" { $s = Get-Serial; Uninstall $s }
    "clear"     { $s = Get-Serial; & $adb -s $s shell pm clear $pkg; Launch $s }
    "log"       {
        $s = Get-Serial
        $appPid = (& $adb -s $s shell pidof -s $pkg)
        if (-not $appPid) { throw "App chưa chạy. Mở app trước rồi gõ lại." }
        & $adb -s $s logcat -c
        Write-Host ">> Log của app (Ctrl+C để thoát)" -ForegroundColor Cyan
        & $adb -s $s logcat --pid=$($appPid.Trim())
    }
    default {
        Write-Host @"
Cách dùng:  .\sha <lệnh> [emu | phone]

  devices     liệt kê máy đang kết nối
  run         build + cài đè + mở app        (dùng hằng ngày)
  fresh       gỡ app + xoá build + build lại + cài + mở   (khi UI cũ / lỗi lạ)
  uninstall   gỡ app
  clear       xoá dữ liệu app (như cài mới, không cần build)
  log         xem log riêng của app (OTP, Chatbot...)

Ví dụ:  .\sha run emu     .\sha fresh phone     .\sha log emu
"@
    }
}
