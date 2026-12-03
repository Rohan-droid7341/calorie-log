param(
    [string]$SdkPath,
    [switch]$WithTests
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

function Invoke-Checked {
    param([string]$Program, [string[]]$Arguments)
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$Program failed with exit code $LASTEXITCODE"
    }
}

if (-not $SdkPath) {
    $SdkPath = @(
        $env:ANDROID_HOME
        $env:ANDROID_SDK_ROOT
        (Join-Path $PSScriptRoot '.android-tools')
        (Join-Path $env:LOCALAPPDATA 'Android\Sdk')
    ) | Where-Object { $_ -and (Test-Path (Join-Path $_ 'platforms\android-35\android.jar')) } | Select-Object -First 1
}
if (-not $SdkPath) {
    throw 'Install Android SDK platform 35 and Build Tools 35.0.0 or set -SdkPath.'
}
$SdkPath = (Resolve-Path -LiteralPath $SdkPath).Path
$tools = Join-Path $SdkPath 'build-tools\35.0.0'
$android = Join-Path $SdkPath 'platforms\android-35\android.jar'
$src = Join-Path $PSScriptRoot 'src\main'
$build = Join-Path $PSScriptRoot 'build'
$generated = Join-Path $build 'generated'
$classes = Join-Path $build 'classes'
$dex = Join-Path $build 'dex'
$resources = Join-Path $build 'resources.zip'
$manifest = Join-Path $src 'AndroidManifest.xml'
$base = Join-Path $build 'base.apk'
$classArchive = Join-Path $build 'classes.jar'
$aligned = Join-Path $build 'aligned.apk'
$apk = Join-Path $build 'calorie-log.apk'
$key = Join-Path $PSScriptRoot 'personal-debug.jks'

New-Item -ItemType Directory -Force -Path $build, $generated, $classes, $dex | Out-Null
Invoke-Checked "$tools\aapt2.exe" @('compile', '--dir', "$src\res", '-o', $resources)
Invoke-Checked "$tools\aapt2.exe" @('link', '--manifest', $manifest, '-I', $android, '--java', $generated, '-o', $base, $resources)

$sources = @(Get-ChildItem -LiteralPath "$src\java", $generated -Filter '*.java' -Recurse | ForEach-Object FullName)
Invoke-Checked 'javac.exe' (@('--release', '17', '-encoding', 'UTF-8', '-classpath', $android, '-d', $classes) + $sources)
Invoke-Checked 'jar.exe' @('cf', $classArchive, '-C', $classes, '.')
Invoke-Checked "$tools\d8.bat" @('--release', '--min-api', '26', '--lib', $android, '--output', $dex, $classArchive)
Invoke-Checked 'jar.exe' @('uf', $base, '-C', $dex, 'classes.dex')
Invoke-Checked "$tools\zipalign.exe" @('-f', '4', $base, $aligned)

# Preserve this local signing key so subsequent APKs can update the installed app.
if (-not (Test-Path -LiteralPath $key)) {
    Invoke-Checked 'keytool.exe' @('-genkeypair', '-keystore', $key, '-storepass', 'android', '-keypass', 'android',
        '-alias', 'calorielog', '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000',
        '-dname', 'CN=Calorie Log Personal Build')
}

function Sign-Apk([string]$Unsigned, [string]$Output) {
    Invoke-Checked "$tools\apksigner.bat" @('sign', '--ks', $key, '--ks-key-alias', 'calorielog',
        '--ks-pass', 'pass:android', '--key-pass', 'pass:android', '--out', $Output, $Unsigned)
    Invoke-Checked "$tools\apksigner.bat" @('verify', '--verbose', $Output)
}

Sign-Apk $aligned $apk
Write-Output "Built $apk"

if ($WithTests) {
    $test = Join-Path $PSScriptRoot 'src\androidTest'
    $testClasses = Join-Path $build 'test-classes'
    $testDex = Join-Path $build 'test-dex'
    $testArchive = Join-Path $build 'test-classes.jar'
    $testBase = Join-Path $build 'test-base.apk'
    $testAligned = Join-Path $build 'test-aligned.apk'
    $testApk = Join-Path $build 'calorie-log-test.apk'
    New-Item -ItemType Directory -Force -Path $testClasses, $testDex | Out-Null
    $testSources = @(Get-ChildItem -LiteralPath "$test\java" -Filter '*.java' -Recurse | ForEach-Object FullName)
    Invoke-Checked 'javac.exe' (@('--release', '17', '-encoding', 'UTF-8', '-classpath', "$android;$classes", '-d', $testClasses) + $testSources)
    Invoke-Checked 'jar.exe' @('cf', $testArchive, '-C', $testClasses, '.')
    Invoke-Checked "$tools\d8.bat" @('--release', '--min-api', '26', '--lib', $android, '--classpath', $classArchive, '--output', $testDex, $testArchive)
    Invoke-Checked "$tools\aapt2.exe" @('link', '--manifest', "$test\AndroidManifest.xml", '-I', $android, '-o', $testBase)
    Invoke-Checked 'jar.exe' @('uf', $testBase, '-C', $testDex, 'classes.dex')
    Invoke-Checked "$tools\zipalign.exe" @('-f', '4', $testBase, $testAligned)
    Sign-Apk $testAligned $testApk
    Write-Output "Built $testApk"
}
