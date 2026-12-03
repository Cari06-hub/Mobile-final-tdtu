# Nen source code de nop bai.
# Chay o thu muc goc project (PowerShell):
#   powershell -ExecutionPolicy Bypass -File .\nen-bai-nop.ps1
#
# Cach lam: dung "git archive" nen dung cac file dang duoc Git quan ly, nen tu dong
# bo qua build/, .gradle/, .idea/, local.properties, *.jks, seed/node_modules,
# seed/serviceAccountKey.json (deu nam trong .gitignore).
# Sau do them app/google-services.json (file nay bi .gitignore) de thay build duoc ngay.

param(
    # Ten file zip dau ra (mac dinh: SHA-Bank-src.zip, nam o thu muc cha cua project)
    [string]$Output = "",
    # Them co nay neu KHONG muon dua google-services.json vao file nop
    [switch]$NoFirebase
)

$ErrorActionPreference = "Stop"

# Cac file noi bo cua nhom, khong can nop. Muon nop file nao thi xoa dong do.
$exclude = @(
    "nen-bai-nop.ps1",                              # chinh script nay
    "keystore/KEYSTORE_INFO.md",                    # ghi chu mat khau keystore
    "docs/todolist.md",                             # ghi chu cong viec
    "docs/handoff-summary.md",                      # ghi chu ban giao giua cac thanh vien
    "Ke-hoach-Mobile-Banking-App-Android-v2.docx"   # ke hoach noi bo
)

$root = (git rev-parse --show-toplevel 2>$null)
if (-not $root) { throw "Hay chay script trong thu muc project (co thu muc .git)." }
Set-Location $root

$folderName = "SHA-Bank-src"
if (-not $Output) { $Output = Join-Path (Split-Path $root -Parent) "$folderName.zip" }
$Output = [System.IO.Path]::GetFullPath($Output)

# File da sua nhung chua commit: "git stash create" tao snapshot tam (khong dong vao
# working tree) de file zip lay dung ban dang sua. Khong co thay doi thi dung HEAD.
$ref = (git stash create)
if (-not $ref) { $ref = "HEAD" } else { Write-Host "Co file da sua chua commit -> van dua ban dang sua vao zip." -ForegroundColor Yellow }

# File moi tao nhung chua "git add" se KHONG co trong zip -> canh bao de kiem tra.
$untracked = git ls-files --others --exclude-standard
if ($untracked) {
    Write-Host "Canh bao: cac file sau chua git add nen KHONG duoc nen:" -ForegroundColor Yellow
    $untracked | ForEach-Object { Write-Host "  $_" }
}

if (Test-Path $Output) { Remove-Item $Output -Force }

$pathspec = @(".") + ($exclude | ForEach-Object { ":(exclude)$_" })
git archive --format=zip --prefix="$folderName/" -o "$Output" $ref -- $pathspec
if ($LASTEXITCODE -ne 0) { throw "git archive that bai." }

# Them google-services.json vao dung vi tri app/ trong zip
$gs = Join-Path $root "app/google-services.json"
if (-not $NoFirebase) {
    if (Test-Path $gs) {
        Add-Type -AssemblyName System.IO.Compression
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $zip = [System.IO.Compression.ZipFile]::Open($Output, [System.IO.Compression.ZipArchiveMode]::Update)
        try {
            [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                $zip, $gs, "$folderName/app/google-services.json") | Out-Null
        } finally {
            $zip.Dispose()
        }
        Write-Host "Da them app/google-services.json"
    } else {
        Write-Host "Khong thay app/google-services.json -> nguoi cham phai tu them file nay." -ForegroundColor Yellow
    }
}

# Kiem tra nhanh: khong duoc lot file bi mat
Add-Type -AssemblyName System.IO.Compression.FileSystem
$check = [System.IO.Compression.ZipFile]::OpenRead($Output)
try {
    $names = $check.Entries | ForEach-Object { $_.FullName }
    $bad = $names | Where-Object { $_ -match "local\.properties$|serviceAccountKey\.json$|\.jks$|/build/|node_modules/" }
    if ($bad) { throw "Zip chua file khong duoc nop: $($bad -join ', ')" }
    $count = ($names | Where-Object { -not $_.EndsWith("/") }).Count
} finally {
    $check.Dispose()
}

$sizeMb = [math]::Round((Get-Item $Output).Length / 1MB, 1)
Write-Host ""
Write-Host "Xong: $Output" -ForegroundColor Green
Write-Host "  $count file, $sizeMb MB"
Write-Host "Nho: local.properties (khoa API) KHONG nam trong zip; README da huong dan cach tao."
