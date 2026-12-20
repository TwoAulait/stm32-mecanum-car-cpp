param(
    [Parameter(Mandatory)][string] $PlatformJar,
    [Parameter(Mandatory)][string] $BuildTools,
    [Parameter(Mandatory)][string] $BuildDirectory,
    [Parameter(Mandatory)][string] $OutputApk
)

$ErrorActionPreference = 'Stop'
if ($env:JAVA_HOME) {
    $env:Path = (Join-Path $env:JAVA_HOME 'bin') + ';' + $env:Path
}
function Invoke-Tool($Executable, [string[]] $Arguments) {
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$Executable exited with $LASTEXITCODE"
    }
}

$PlatformJar = (Resolve-Path -LiteralPath $PlatformJar).Path
$BuildTools = (Resolve-Path -LiteralPath $BuildTools).Path
$BuildDirectory = (New-Item -ItemType Directory -Force $BuildDirectory).FullName
$OutputApk = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputApk)
New-Item -ItemType Directory -Force (Split-Path -Parent $OutputApk) | Out-Null

$classes = (New-Item -ItemType Directory -Force (Join-Path $BuildDirectory 'classes')).FullName
$dex = (New-Item -ItemType Directory -Force (Join-Path $BuildDirectory 'dex')).FullName
$manifest = Join-Path $PSScriptRoot 'AndroidManifest.xml'
$resources = Join-Path $BuildDirectory 'resources.zip'
$generated = (New-Item -ItemType Directory -Force (Join-Path $BuildDirectory 'generated')).FullName
$classJar = Join-Path $BuildDirectory 'classes.jar'
$unsigned = Join-Path $BuildDirectory 'unsigned.apk'
$aligned = Join-Path $BuildDirectory 'aligned.apk'
$keystore = Join-Path $BuildDirectory 'debug.keystore'
$sources = @(Get-ChildItem -Path (Join-Path $PSScriptRoot 'src') -Recurse -Filter '*.java' |
    ForEach-Object FullName)

Invoke-Tool (Join-Path $BuildTools 'aapt2.exe') @('compile', '--dir', (Join-Path $PSScriptRoot 'res'), '-o', $resources)
Invoke-Tool (Join-Path $BuildTools 'aapt2.exe') @('link', '-I', $PlatformJar, '--manifest', $manifest,
    '--java', $generated, '-o', $unsigned, $resources)
$sources += @(Get-ChildItem -Path $generated -Recurse -Filter 'R.java' | ForEach-Object FullName)
Invoke-Tool 'javac' (@('--release', '8', '-encoding', 'UTF-8', '-classpath', $PlatformJar, '-d', $classes) + $sources)
Invoke-Tool 'jar' @('cf', $classJar, '-C', $classes, '.')
Invoke-Tool (Join-Path $BuildTools 'd8.bat') @('--lib', $PlatformJar, '--min-api', '23', '--output', $dex, $classJar)
Invoke-Tool 'jar' @('uf', $unsigned, '-C', $dex, 'classes.dex')
Invoke-Tool (Join-Path $BuildTools 'zipalign.exe') @('-f', '4', $unsigned, $aligned)
if (!(Test-Path -LiteralPath $keystore)) {
    Invoke-Tool 'keytool' @('-genkeypair', '-keystore', $keystore, '-storepass', 'android',
        '-keypass', 'android', '-alias', 'androiddebugkey', '-keyalg', 'RSA', '-keysize', '2048',
        '-validity', '3650', '-dname', 'CN=Cube Shuttle Debug')
}
Invoke-Tool (Join-Path $BuildTools 'apksigner.bat') @('sign', '--ks', $keystore,
    '--ks-key-alias', 'androiddebugkey', '--ks-pass', 'pass:android', '--key-pass', 'pass:android',
    '--v4-signing-enabled', 'false', '--out', $OutputApk, $aligned)
Invoke-Tool (Join-Path $BuildTools 'apksigner.bat') @('verify', '--verbose', $OutputApk)
