$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $Root

if (Test-Path "out") {
    Remove-Item -Recurse -Force "out"
}
New-Item -ItemType Directory -Path "out" | Out-Null

$JavaFiles = @()
if (Test-Path "src") {
    $JavaFiles += Get-ChildItem -Path "src" -Recurse -Filter "*.java" | ForEach-Object { '"' + ($_.FullName -replace '\\', '/') + '"' }
}
if (Test-Path "test") {
    $JavaFiles += Get-ChildItem -Path "test" -Recurse -Filter "*.java" | ForEach-Object { '"' + ($_.FullName -replace '\\', '/') + '"' }
}

if ($JavaFiles.Count -eq 0) {
    throw "No Java source files found."
}

$SourcesFile = Join-Path $Root "out\sources.txt"
$Utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllLines($SourcesFile, $JavaFiles, $Utf8NoBom)

Write-Host "[BUILD] Compiling $($JavaFiles.Count) Java files (--release 21)..."
& javac --release 21 -encoding UTF-8 -cp "lib/*" -d out "@$SourcesFile"
if ($LASTEXITCODE -ne 0) {
    throw "Compilation failed with exit code $LASTEXITCODE"
}

Write-Host "[TEST] Running DeTai11TestSuite..."
& java --enable-native-access=ALL-UNNAMED -cp "out;lib/*" ptit.ltm.detai11.DeTai11TestSuite
if ($LASTEXITCODE -ne 0) {
    throw "Test suite failed with exit code $LASTEXITCODE"
}
