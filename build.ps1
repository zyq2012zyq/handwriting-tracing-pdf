param(
    [string]$TestFont = "",
    [switch]$BuildInstaller
)

$ErrorActionPreference = 'Stop'
$project = [System.IO.Path]::GetFullPath($PSScriptRoot)
$javaRoot = Join-Path $project 'java'
$libDir = Join-Path $javaRoot 'lib'
$buildDir = Join-Path $javaRoot 'build'
$jarName = 'pdfbox-app-3.0.8.jar'
$appVersion = '1.1.0'
$expectedHash = '768847238f683568507bf73570a2b6fedcbe58b25c7b4f97fba536ba110b290fe96ba065aed58629d41fb94857d76bc1978c2f31d294b553c69f287f71ee9600'
$dependency = Join-Path $libDir $jarName

New-Item -ItemType Directory -Force -Path $libDir | Out-Null
if (-not (Test-Path -LiteralPath $dependency)) {
    Invoke-WebRequest -Uri "https://dlcdn.apache.org/pdfbox/3.0.8/$jarName" -OutFile $dependency
}
$actualHash = (Get-FileHash -Algorithm SHA512 -LiteralPath $dependency).Hash.ToLowerInvariant()
if ($actualHash -ne $expectedHash) {
    throw "PDFBox 校验和不匹配，请检查下载文件：$dependency"
}

# The only recursive removal target is the project's fixed build directory.
$expectedBuild = [System.IO.Path]::GetFullPath((Join-Path $project 'java\build'))
if ($buildDir -ne $expectedBuild -or -not $expectedBuild.StartsWith($project + [System.IO.Path]::DirectorySeparatorChar,
        [System.StringComparison]::OrdinalIgnoreCase)) {
    throw '构建目录不在项目内，已停止。'
}
if (Test-Path -LiteralPath $buildDir) {
    Remove-Item -LiteralPath $buildDir -Recurse -Force
}
$classes = Join-Path $buildDir 'classes'
$testClasses = Join-Path $buildDir 'test-classes'
$inputDir = Join-Path $buildDir 'input'
$packageDir = Join-Path $buildDir 'package'
New-Item -ItemType Directory -Force -Path $classes, $testClasses, $inputDir, $packageDir | Out-Null

$sources = @(Get-ChildItem -LiteralPath (Join-Path $javaRoot 'src\main\java') -Filter '*.java' -Recurse |
    ForEach-Object { $_.FullName })
& javac -encoding UTF-8 --release 17 -cp $dependency -d $classes $sources
if ($LASTEXITCODE -ne 0) { throw 'Java 编译失败。' }

if ($TestFont) {
    $tests = @(Get-ChildItem -LiteralPath (Join-Path $javaRoot 'src\test\java') -Filter '*.java' -Recurse |
        ForEach-Object { $_.FullName })
    & javac -encoding UTF-8 --release 17 -cp "$dependency;$classes" -d $testClasses $tests
    if ($LASTEXITCODE -ne 0) { throw 'Java 测试编译失败。' }
    & java -cp "$dependency;$classes;$testClasses" tracing.PdfEngineSelfTest $TestFont
    if ($LASTEXITCODE -ne 0) { throw 'Java 测试失败。' }
}

$appJar = Join-Path $inputDir 'HandwritingTracing.jar'
$manifest = Join-Path $buildDir 'manifest.mf'
@("Main-Class: tracing.TracingApp", "Class-Path: $jarName", "") |
    Set-Content -LiteralPath $manifest -Encoding ascii
& jar --create --file $appJar --manifest $manifest -C $classes .
if ($LASTEXITCODE -ne 0) { throw 'JAR 打包失败。' }
Copy-Item -LiteralPath $dependency -Destination (Join-Path $inputDir $jarName)

& jpackage --type app-image --name HandwritingTracing --app-version $appVersion `
    --vendor 'Handwriting Tracing' --description 'Selectable-text handwriting tracing PDF creator' `
    --input $inputDir --main-jar 'HandwritingTracing.jar' --main-class tracing.TracingApp `
    --icon (Join-Path $javaRoot 'assets\app.ico') --dest $packageDir
if ($LASTEXITCODE -ne 0) { throw 'Windows 应用打包失败。' }

Write-Host "完成：$(Join-Path $packageDir 'HandwritingTracing\HandwritingTracing.exe')"

if ($BuildInstaller) {
    $wixDir = Join-Path $libDir 'wix314'
    if (-not (Test-Path -LiteralPath (Join-Path $wixDir 'candle.exe')) -and
        -not (Get-Command candle.exe -ErrorAction SilentlyContinue)) {
        $wixZip = Join-Path $libDir 'wix314-binaries.zip'
        if (-not (Test-Path -LiteralPath $wixZip)) {
            Invoke-WebRequest -Uri 'https://github.com/wixtoolset/wix3/releases/download/wix3141rtm/wix314-binaries.zip' -OutFile $wixZip
        }
        $wixHash = (Get-FileHash -Algorithm SHA256 -LiteralPath $wixZip).Hash.ToLowerInvariant()
        if ($wixHash -ne '6ac824e1642d6f7277d0ed7ea09411a508f6116ba6fae0aa5f2c7daa2ff43d31') {
            throw 'WiX 校验和不匹配，已停止构建安装版。'
        }
        Expand-Archive -LiteralPath $wixZip -DestinationPath $wixDir -Force
    }
    if (Test-Path -LiteralPath (Join-Path $wixDir 'candle.exe')) {
        $env:PATH = "$wixDir;$env:PATH"
    }
    $installerDir = Join-Path $buildDir 'installer'
    New-Item -ItemType Directory -Force -Path $installerDir | Out-Null
    & jpackage --type exe --name HandwritingTracing --app-version $appVersion `
        --vendor 'Handwriting Tracing' --description 'Selectable-text handwriting tracing PDF creator' `
        --app-image (Join-Path $packageDir 'HandwritingTracing') --dest $installerDir `
        --win-per-user-install --win-shortcut --win-menu --license-file (Join-Path $project 'LICENSE')
    if ($LASTEXITCODE -ne 0) { throw 'Windows 安装版打包失败。' }
    Write-Host "安装版：$(Join-Path $installerDir "HandwritingTracing-$appVersion.exe")"
}
