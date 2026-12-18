param(
    [int]$Port = 8080,
    [switch]$TestOnly,
    [switch]$UnitOnly
)

$ErrorActionPreference = "Stop"

function Resolve-JdkBin {
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME "bin") }
    $candidates += "C:\Program Files\Java\jdk-17\bin"
    $jdkDirs = Get-ChildItem "C:\Program Files\Java" -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending
    foreach ($d in $jdkDirs) {
        $candidates += (Join-Path $d.FullName "bin")
    }
    foreach ($bin in $candidates) {
        if ((Test-Path (Join-Path $bin "javac.exe")) -and (Test-Path (Join-Path $bin "java.exe"))) {
            return $bin
        }
    }
    if ((Get-Command javac -ErrorAction SilentlyContinue) -and (Get-Command java -ErrorAction SilentlyContinue)) {
        return ""
    }
    throw "Không tìm thấy JDK 17+ (javac/java). Vui lòng cài JDK 17 hoặc thiết lập JAVA_HOME."
}

$jdkBin = Resolve-JdkBin
$javac = if ($jdkBin) { Join-Path $jdkBin "javac.exe" } else { "javac" }
$java  = if ($jdkBin) { Join-Path $jdkBin "java.exe" } else { "java" }

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

$classesDir = Join-Path $root "target\classes"
$testClassesDir = Join-Path $root "target\test-classes"
New-Item -ItemType Directory -Force -Path $classesDir | Out-Null

Write-Host "[1/3] Biên dịch mã nguồn Java 17..." -ForegroundColor Cyan
$mainSources = Get-ChildItem -Path (Join-Path $root "src\main\java") -Filter "*.java" -Recurse | ForEach-Object { $_.FullName }
& $javac -encoding UTF-8 --release 17 -d $classesDir $mainSources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "[2/3] Sao chép tài nguyên static web..." -ForegroundColor Cyan
$resSrc = Join-Path $root "src\main\resources\*"
if (Test-Path (Join-Path $root "src\main\resources")) {
    Copy-Item -Path $resSrc -Destination $classesDir -Recurse -Force
}

if ($TestOnly) {
    New-Item -ItemType Directory -Force -Path $testClassesDir | Out-Null
    Write-Host "[3/3] Biên dịch và chạy bộ kiểm thử tự động AppSelfTest..." -ForegroundColor Yellow
    $testSources = Get-ChildItem -Path (Join-Path $root "src\test\java") -Filter "*.java" -Recurse | ForEach-Object { $_.FullName }
    & $javac -encoding UTF-8 --release 17 -cp $classesDir -d $testClassesDir $testSources
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    if ($UnitOnly) {
        & $java "-Dfile.encoding=UTF-8" -cp "$classesDir;$testClassesDir" com.bienkich.AppSelfTest --unit
    } else {
        & $java "-Dfile.encoding=UTF-8" -cp "$classesDir;$testClassesDir" com.bienkich.AppSelfTest
    }
    exit $LASTEXITCODE
}

Write-Host "[3/3] Khởi động Phòng Họp 7 AI trên http://localhost:$Port ..." -ForegroundColor Green
& $java "-Dfile.encoding=UTF-8" -cp $classesDir com.bienkich.Main $Port
