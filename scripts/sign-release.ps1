[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)][string]$InputApk,
    [Parameter(Mandatory=$true)][ValidatePattern('^[a-fA-F0-9]{64}$')][string]$ExpectedSha256,
    [ValidatePattern('^[A-Za-z0-9._-]+\.apk$')][string]$OutputName = 'OpenME-latest-arm64.apk',
    [string]$IdentityFile = (Join-Path $PSScriptRoot '..\release\identity.json')
)
$ErrorActionPreference = 'Stop'
$identity = Get-Content -LiteralPath $IdentityFile -Raw | ConvertFrom-Json
$root = Join-Path $env:LOCALAPPDATA 'OpenME\ReleaseSigning'
$key = Join-Path $root 'openme-release.p12'
$encrypted = Join-Path $root 'signing-password.dpapi'
if (!(Test-Path -LiteralPath $key) -or !(Test-Path -LiteralPath $encrypted)) {
    throw 'The persistent release signing key is unavailable. Do not generate a replacement or change application ID.'
}
$inputPath = (Resolve-Path -LiteralPath $InputApk).Path
if ((Get-FileHash -LiteralPath $inputPath -Algorithm SHA256).Hash -ne $ExpectedSha256) { throw 'Input APK checksum mismatch.' }
$tools = Join-Path $root 'tools'
$jdk = Get-ChildItem -LiteralPath $tools -Directory | Where-Object Name -like 'jdk-*' | Select-Object -First 1
$java = Join-Path $jdk.FullName 'bin\java.exe'
$bt = Join-Path $tools 'android-15'
$signer = Join-Path $bt 'lib\apksigner.jar'
$aapt = Join-Path $bt 'aapt.exe'
$zipalign = Join-Path $bt 'zipalign.exe'
$badging = & $aapt dump badging $inputPath
if ($LASTEXITCODE -ne 0 -or $badging[0] -notmatch "^package: name='([^']+)' versionCode='([0-9]+)'") { throw 'Cannot read input app identity.' }
if ($Matches[1] -cne $identity.applicationId -or [int]$Matches[2] -lt [int]$identity.latestPublishedVersionCode) { throw 'Wrong package or downgraded version.' }
& $zipalign -c -P 16 4 $inputPath
if ($LASTEXITCODE -ne 0) { throw 'Input APK must already be 16 KiB aligned.' }
$out = Join-Path $root $OutputName
if (Test-Path -LiteralPath $out) { throw 'Output already exists. Choose a distinct local filename.' }
try {
    $secured = (Get-Content -LiteralPath $encrypted -Raw).Trim() | ConvertTo-SecureString
    $env:OPENME_SIGNING_PASSWORD = [System.Net.NetworkCredential]::new('', $secured).Password
    & $java -jar $signer sign --ks $key --ks-key-alias openme-release --ks-pass env:OPENME_SIGNING_PASSWORD --key-pass env:OPENME_SIGNING_PASSWORD --out $out $inputPath
    if ($LASTEXITCODE -ne 0) { throw 'APK signing failed.' }
    $verified = & $java -jar $signer verify --verbose --print-certs $out
    if ($LASTEXITCODE -ne 0) { throw 'APK verification failed.' }
    $certs = @($verified | Select-String 'certificate SHA-256 digest: ([0-9a-fA-F]{64})')
    if ($certs.Count -ne 1 -or $certs[0].Matches[0].Groups[1].Value -ne $identity.certificateSha256) {
        throw 'APK signer differs from the pinned public release certificate. DO NOT publish.'
    }
    & $zipalign -c -P 16 4 $out
    if ($LASTEXITCODE -ne 0) { throw 'Signed APK alignment check failed.' }
    $after = & $aapt dump badging $out
    if ($LASTEXITCODE -ne 0 -or $after[0] -cne $badging[0]) { throw 'Package metadata changed during signing.' }
    $verified | Where-Object { $_ -match 'Verifies|scheme v[23]|certificate SHA-256 digest' }
    $after[0]
    Get-FileHash -LiteralPath $out -Algorithm SHA256
    Get-Item -LiteralPath $out | Select-Object Length
} finally {
    Remove-Item Env:OPENME_SIGNING_PASSWORD -ErrorAction SilentlyContinue
}
