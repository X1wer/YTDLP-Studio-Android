<#
.SYNOPSIS
  YTDLP Studio for Android – aláírt kiadási APK-k készítése.

.DESCRIPTION
  1. Lefuttatja az egységteszteket (kivéve -SkipTests).
  2. Első futáskor létrehozza az aláírókulcsot a %USERPROFILE%\.ytdlp-studio-android mappában.
     A kulcs jelszava véletlenszerű, és csak Windows DPAPI-val titkosítva kerül lemezre
     (csak ugyanez a Windows-felhasználó tudja visszafejteni). A tárolóba soha nem kerül.
  3. Elkészíti a kiadási APK-kat (arm64-v8a, armeabi-v7a, x86_64, universal), ellenőrzi az
     aláírást, és a dist mappába másolja őket SHA-256-összegekkel.

  FONTOS: az aláírókulcsról (a teljes .ytdlp-studio-android mappáról) készíts biztonsági
  mentést. Kulcs nélkül a telepített alkalmazást nem lehet frissíteni, csak újratelepíteni.
#>
param([switch]$SkipTests)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# -- JDK (az Android Studio saját JDK-ja) ------------------------------------------------- #
if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    $candidates = @("$env:ProgramFiles\Android\Android Studio\jbr", "$env:LOCALAPPDATA\Programs\Android Studio\jbr")
    $env:JAVA_HOME = $candidates | Where-Object { Test-Path (Join-Path $_ 'bin\java.exe') } | Select-Object -First 1
    if (-not $env:JAVA_HOME) { throw 'JDK nem található: telepítsd az Android Studiót vagy állítsd be a JAVA_HOME-ot.' }
}
$keytool = Join-Path $env:JAVA_HOME 'bin\keytool.exe'

# -- aláírókulcs ---------------------------------------------------------------------------- #
$keyDir = Join-Path $env:USERPROFILE '.ytdlp-studio-android'
$keystore = Join-Path $keyDir 'release.jks'
$passFile = Join-Path $keyDir 'keystore.pass.dpapi'

function Get-PlainPassword([string]$path) {
    $secure = (Get-Content -Raw $path).Trim() | ConvertTo-SecureString
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
}

if (-not (Test-Path $keystore)) {
    Write-Host 'Aláírókulcs létrehozása (egyszeri)…'
    New-Item -ItemType Directory -Force $keyDir | Out-Null
    $bytes = New-Object byte[] 32
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    $plain = [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', 'A').Replace('/', 'B')
    ConvertTo-SecureString $plain -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -Encoding ascii $passFile
    $env:YTS_KEYSTORE_PASSWORD = $plain
    try {
        & $keytool -genkeypair -keystore $keystore -storetype PKCS12 -alias ytdlpstudio -keyalg RSA -keysize 4096 `
            -validity 10000 -dname 'CN=YTDLP Studio, O=X1wer' -storepass:env YTS_KEYSTORE_PASSWORD -keypass:env YTS_KEYSTORE_PASSWORD | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'A kulcs létrehozása nem sikerült.' }
    } finally {
        Remove-Item Env:YTS_KEYSTORE_PASSWORD -ErrorAction SilentlyContinue
        $plain = $null
    }
    Write-Host "Kulcs kész: $keystore (készíts róla biztonsági mentést!)"
}

# -- build ----------------------------------------------------------------------------------- #
$version = (Select-String -Path 'app\build.gradle.kts' -Pattern 'versionName = "([^"]+)"').Matches[0].Groups[1].Value
$tasks = @()
if (-not $SkipTests) { $tasks += 'testDebugUnitTest' }
$tasks += 'assembleRelease'

$env:YTS_KEYSTORE = $keystore
$env:YTS_KEY_ALIAS = 'ytdlpstudio'
$env:YTS_KEYSTORE_PASSWORD = Get-PlainPassword $passFile
try {
    & .\gradlew.bat @tasks --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'A Gradle-build nem sikerült.' }
} finally {
    Remove-Item Env:YTS_KEYSTORE_PASSWORD, Env:YTS_KEYSTORE, Env:YTS_KEY_ALIAS -ErrorAction SilentlyContinue
}

# -- ellenőrzés és másolás ------------------------------------------------------------------- #
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$apksigner = Get-ChildItem (Join-Path $sdk 'build-tools') -Directory | Sort-Object Name -Descending |
    ForEach-Object { Join-Path $_.FullName 'apksigner.bat' } | Where-Object { Test-Path $_ } | Select-Object -First 1

$dist = Join-Path $root 'dist'
New-Item -ItemType Directory -Force $dist | Out-Null
Get-ChildItem $dist -Filter "YTDLPStudio-$version-android-*" -ErrorAction SilentlyContinue | Remove-Item
$sums = @()
foreach ($apk in Get-ChildItem 'app\build\outputs\apk\release' -Filter '*.apk') {
    $abi = $apk.BaseName -replace '^app-', '' -replace '-release$', ''
    if ($apksigner) {
        & $apksigner verify $apk.FullName
        if ($LASTEXITCODE -ne 0) { throw "Érvénytelen aláírás: $($apk.Name)" }
    }
    $name = "YTDLPStudio-$version-android-$abi.apk"
    Copy-Item $apk.FullName (Join-Path $dist $name)
    $hash = (Get-FileHash (Join-Path $dist $name) -Algorithm SHA256).Hash.ToLower()
    $sums += "$hash  $name"
    Write-Host ("{0,-48} {1,7:N1} MB" -f $name, ((Get-Item (Join-Path $dist $name)).Length / 1MB))
}
$sums | Set-Content -Encoding ascii (Join-Path $dist "YTDLPStudio-$version-android-SHA256SUMS.txt")
Write-Host "Kész: $dist"
