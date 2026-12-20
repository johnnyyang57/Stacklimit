param(
    [string]$ProjectPath = (Join-Path $PWD 'AutoPickup-StackLimit')
)

$ErrorActionPreference = 'Stop'

if (-not (Get-Command git -ErrorAction SilentlyContinue)) {
    throw '找不到 Git。請先安裝 Git for Windows。'
}
if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) {
    throw '找不到 Maven。這個腳本用於編譯 AutoPickup；請安裝 Maven，或使用你自己的 GitHub Actions workflow 編譯。'
}

if (-not (Test-Path $ProjectPath)) {
    git clone --branch 1.3 --depth 1 https://github.com/JadedMC/AutoPickup.git $ProjectPath
    if ($LASTEXITCODE -ne 0) { throw 'Clone JadedMC/AutoPickup 失敗。' }
}

$ProjectPath = (Resolve-Path $ProjectPath).Path
if (-not (Test-Path (Join-Path $ProjectPath 'pom.xml'))) {
    throw "找不到 AutoPickup pom.xml：$ProjectPath"
}

$Python = Get-Command python -ErrorAction SilentlyContinue
if (-not $Python) { $Python = Get-Command py -ErrorAction SilentlyContinue }
if (-not $Python) { throw '找不到 Python 3，無法套用 AutoPickup 相容修補。' }
$PatchScript = Join-Path $PSScriptRoot 'patch_autopickup.py'
& $Python.Source $PatchScript $ProjectPath
if ($LASTEXITCODE -ne 0) { throw 'AutoPickup 相容性修正失敗。' }

Push-Location $ProjectPath
try {
    mvn -B clean package
    if ($LASTEXITCODE -ne 0) { throw 'AutoPickup Maven 編譯失敗。' }

    $Jar = Get-ChildItem (Join-Path $ProjectPath 'target') -Filter '*.jar' -File |
        Where-Object { $_.Name -notmatch '(sources|javadoc|original)' } |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 1
    if (-not $Jar) { throw '編譯完成但 target 找不到 JAR。' }

    $Output = Join-Path $ProjectPath 'dist'
    New-Item -ItemType Directory -Force $Output | Out-Null
    $Destination = Join-Path $Output 'AutoPickup-StackLimit-Compat.jar'
    Copy-Item $Jar.FullName $Destination -Force
    Write-Host "已輸出：$Destination" -ForegroundColor Green
    Write-Host '將此 JAR 用來替換原本的 AutoPickup 1.3；請保留上游 MIT 授權與版權聲明。'
}
finally {
    Pop-Location
}
