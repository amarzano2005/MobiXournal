<#
.SYNOPSIS
  Builds the Windows desktop artifacts: the executable setup, its inner MSI and the portable zip.

.DESCRIPTION
  One command for what the release ships (`docs/tools.md`, *Desktop installer*):

    .\scripts\desktop-package.ps1

  It builds the app image with `:desktop:createDistributable -PdesktopOnly` (so the Android module and the
  Android SDK are never configured), harvests that image with WiX's `heat`, compiles
  `desktop/installer/main.wxs` with `candle` and links `desktop/build/installer/MobiXournal-<version>.msi`
  with `light`, then compiles `desktop/installer/Setup.cs` with the .NET Framework `csc.exe` into
  `desktop/build/installer/MobiXournal-<version>-setup.exe`, embedding the MSI as a resource. The setup is
  the file a reader runs: it reads the Uninstall registry keys, so it detects both a standalone MSI from
  an earlier build and its own earlier installation, then offers Install, Update, Repair or Uninstall per
  user. The MSI keeps the feature tree, the licence and `util:CloseApplication` (which prompts before
  closing a running window). The MSI stays an internal part of the setup and is kept beside it for
  inspection; the release publishes the setup and the portable zip.

  The portable build is `desktop/build/installer/MobiXournal-<version>-portable.zip`: the same app image
  with an empty `portable.marker` file beside `MobiXournal.exe`, so the window keeps its settings and
  recovery data in `MobiXournal-data` beside the executable instead of `%APPDATA%`. It installs nothing
  and writes no registry entries.

  The version is the one in `desktop/build.gradle.kts` (`packageVersion`), the same number
  `scripts/todo.sh versions` prints.

  **Signing is automatic when signing material is present** — any one of:
    * `MOBIX_SIGN_PFX_BASE64` + `MOBIX_SIGN_PFX_PASSWORD` (a .pfx delivered as a CI secret),
    * `MOBIX_SIGN_PFX` (+ the password) — a .pfx on this machine,
    * `MOBIX_SIGN_THUMBPRINT` — a certificate already in the reader's store.
  `MOBIX_SIGN_TIMESTAMP` overrides the timestamp server. With none of them the artifacts are left
  **unsigned** and the script says so: SmartScreen then reads them as an unknown publisher, which is a
  certificate this project does not have yet.

.PARAMETER WixBin
  The folder holding candle.exe, light.exe, heat.exe, WixUIExtension.dll and WixUtilExtension.dll.
  Defaults to `$env:WIX_BIN`, then `$env:WIX\bin`, then the standard WiX 3.14 install.
  Unpack `wix314-binaries.zip` and pass its folder to build without an install.
#>
param(
    [string]$WixBin = ""
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# jpackage is the JDK's own packager; a JDK without it cannot write an app image at all.
if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME "bin\jpackage.exe"))) {
    $fallback = Join-Path $env:USERPROFILE ".jdks\jbr-21.0.11"
    if (-not (Test-Path (Join-Path $fallback "bin\jpackage.exe"))) {
        throw "JAVA_HOME must point at a JDK 21 with jpackage.exe (see AGENTS.md, *JDKs*)."
    }
    Write-Host "JAVA_HOME was not a JDK 21; using $fallback" -ForegroundColor Yellow
    $env:JAVA_HOME = $fallback
}

# heat/candle/light plus the UI and Util extensions are the whole toolchain the installer needs.
# They are resolved here so a missing WiX is one sentence instead of light.exe's own path error.
$wix = $WixBin
if (-not $wix) { $wix = $env:WIX_BIN }
if (-not $wix -and $env:WIX) { $wix = Join-Path $env:WIX "bin" }
if (-not $wix) { $wix = "C:\Program Files (x86)\WiX Toolset v3.14\bin" }
foreach ($tool in @("candle.exe", "light.exe", "heat.exe", "WixUIExtension.dll", "WixUtilExtension.dll")) {
    if (-not (Test-Path (Join-Path $wix $tool))) {
        throw "WiX Toolset 3 is not at '$wix' ($tool missing). Install WiX 3.14, or unpack wix314-binaries.zip and pass -WixBin <folder> (or set WIX_BIN)."
    }
}
$env:PATH = "$wix;$env:PATH"

# The version the package carries is the Gradle file's own, not a copy kept here.
$gradle = Get-Content (Join-Path $root "desktop\build.gradle.kts") -Raw
$match = [regex]::Match($gradle, 'packageVersion\s*=\s*"([^"]+)"')
if (-not $match.Success) { throw "desktop/build.gradle.kts has no packageVersion, so the installer has no version." }
$version = $match.Groups[1].Value

Write-Host "Building the MobiXournal $version app image" -ForegroundColor Cyan
& .\gradlew.bat :desktop:createDistributable -PdesktopOnly --console=plain
if ($LASTEXITCODE -ne 0) { throw "Gradle failed with exit code $LASTEXITCODE, so the app image was not built." }

$image = Join-Path $root "desktop\build\compose\binaries\main\app\MobiXournal"
if (-not (Test-Path (Join-Path $image "MobiXournal.exe"))) { throw "the app image is missing: $image" }

$out = Join-Path $root "desktop\build\installer"
Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $out | Out-Null

$harvest = Join-Path $out "appfiles.wxs"
$main = Join-Path $root "desktop\installer\main.wxs"
$setupSource = Join-Path $root "desktop\installer\Setup.cs"
$setupManifest = Join-Path $root "desktop\installer\setup.manifest"
$license = Join-Path $root "desktop\installer\license.rtf"
$icon = Join-Path $root "desktop\icon\mobixournal.ico"
$msi = Join-Path $out "MobiXournal-$version.msi"
$setup = Join-Path $out "MobiXournal-$version-setup.exe"
$portable = Join-Path $out "MobiXournal-$version-portable.zip"

# --- Signing setup: runs before MSI harvest so installed and portable MobiXournal.exe are both signed. ---

function Get-SignTool {
    $found = Get-Command signtool.exe -ErrorAction SilentlyContinue
    if ($found) { return $found.Source }
    $kits = Join-Path ${env:ProgramFiles(x86)} "Windows Kits\10\bin"
    if (Test-Path $kits) {
        $candidate = Get-ChildItem $kits -Recurse -Filter signtool.exe -ErrorAction SilentlyContinue |
            Where-Object { $_.FullName -match '\\x64\\' } |
            Sort-Object FullName -Descending |
            Select-Object -First 1
        if ($candidate) { return $candidate.FullName }
    }
    return $null
}

$timestamp = if ($env:MOBIX_SIGN_TIMESTAMP) { $env:MOBIX_SIGN_TIMESTAMP } else { "http://timestamp.digicert.com" }
$pfxFromSecret = $null
$signTool = $null
$signArgs = $null
$requireSigning = ($env:MOBIX_REQUIRE_DESKTOP_SIGNING -eq "1")
if ($env:MOBIX_SIGN_PFX_BASE64 -or $env:MOBIX_SIGN_PFX -or $env:MOBIX_SIGN_THUMBPRINT) {
    $signTool = Get-SignTool
    if (-not $signTool) {
        throw "Signing material is configured but signtool.exe was not found. Install the Windows SDK (or clear the MOBIX_SIGN_* variables to build unsigned artifacts)."
    }
    $signArgs = @("sign", "/fd", "SHA256", "/td", "SHA256", "/tr", $timestamp)
    if ($env:MOBIX_SIGN_THUMBPRINT) {
        $signArgs += @("/sha1", $env:MOBIX_SIGN_THUMBPRINT)
    } else {
        $pfxPath = $env:MOBIX_SIGN_PFX
        if ($env:MOBIX_SIGN_PFX_BASE64) {
            $pfxFromSecret = Join-Path $env:TEMP "mobixournal-sign-$([guid]::NewGuid().ToString('n')).pfx"
            [IO.File]::WriteAllBytes($pfxFromSecret, [Convert]::FromBase64String($env:MOBIX_SIGN_PFX_BASE64))
            $pfxPath = $pfxFromSecret
        }
        $signArgs += @("/f", $pfxPath)
        if ($env:MOBIX_SIGN_PFX_PASSWORD) { $signArgs += @("/p", $env:MOBIX_SIGN_PFX_PASSWORD) }
    }
} elseif ($requireSigning) {
    throw "MOBIX_REQUIRE_DESKTOP_SIGNING=1 is set, but no signing material is configured (MOBIX_SIGN_PFX_BASE64, MOBIX_SIGN_PFX or MOBIX_SIGN_THUMBPRINT)."
} else {
    Write-Host "Unsigned: no signing material is configured (MOBIX_SIGN_PFX_BASE64, MOBIX_SIGN_PFX or MOBIX_SIGN_THUMBPRINT), so SmartScreen reads an unknown publisher." -ForegroundColor Yellow
}

function Invoke-Sign([string]$target) {
    if (-not $signArgs) { return }
    Write-Host "Signing $target" -ForegroundColor Cyan
    & $signTool @signArgs $target
    if ($LASTEXITCODE -ne 0) { throw "signtool failed with exit code $LASTEXITCODE, so $target is not signed." }
    & $signTool verify /pa $target
    if ($LASTEXITCODE -ne 0) { throw "the signature on $target did not verify (signtool verify exit $LASTEXITCODE)." }
}

try {
    # Sign the app image launcher before heat harvests it so the installed copy matches the portable one.
    Invoke-Sign (Join-Path $image "MobiXournal.exe")

    Write-Host "Harvesting the app image with heat (WiX: $wix)" -ForegroundColor Cyan
    & (Join-Path $wix "heat.exe") dir $image -cg AppFiles -gg -g1 -sreg -scom -srd -dr INSTALLDIR `
        -var var.AppImage -out $harvest
    if ($LASTEXITCODE -ne 0) { throw "heat failed with exit code $LASTEXITCODE, so no file list was written." }

    Write-Host "Compiling the MSI source with candle" -ForegroundColor Cyan
    & (Join-Path $wix "candle.exe") -nologo -arch x64 -ext WixUIExtension -ext WixUtilExtension `
        "-dAppImage=$image" "-dVersion=$version" "-dLicenseFile=$license" -out "$out\" $main $harvest
    if ($LASTEXITCODE -ne 0) { throw "candle failed with exit code $LASTEXITCODE, so no MSI source was compiled." }

    Write-Host "Linking the MSI with light" -ForegroundColor Cyan
    # ICE38/ICE64/ICE91 are the per-user install's own shape, not a defect: the app image lands in the
    # reader's %LOCALAPPDATA% and every harvested component is keyed on its file, which is exactly what a
    # per-user package does (those three ICEs assume a per-machine layout, and ICE64 cannot prove that the
    # directories it created are removed on uninstall). Everything else in the ICE suite stays on.
    & (Join-Path $wix "light.exe") -nologo -ext WixUIExtension -ext WixUtilExtension -cultures:en-us `
        -sice:ICE38 -sice:ICE64 -sice:ICE91 -out $msi `
        (Join-Path $out "main.wixobj") (Join-Path $out "appfiles.wixobj")
    if ($LASTEXITCODE -ne 0) { throw "light failed with exit code $LASTEXITCODE, so no MSI was written." }
    if (-not (Test-Path $msi)) { throw "light succeeded but the MSI is not at $msi." }

    # The setup is a small .NET Framework WinForms executable compiled by the csc.exe Windows ships: it
    # detects a standalone MSI as well as its own installations, then runs the embedded MSI.
    $csc = Join-Path $env:WINDIR "Microsoft.NET\Framework64\v4.0.30319\csc.exe"
    if (-not (Test-Path $csc)) { $csc = Join-Path $env:WINDIR "Microsoft.NET\Framework\v4.0.30319\csc.exe" }
    if (-not (Test-Path $csc)) { throw "The .NET Framework compiler csc.exe was not found under $env:WINDIR; the setup cannot be compiled." }
    $info = Join-Path $out "setup-info.cs"
@"
using System.Reflection;
[assembly: AssemblyTitle("MobiXournal Setup")]
[assembly: AssemblyProduct("MobiXournal")]
[assembly: AssemblyCompany("MobiXournal")]
[assembly: AssemblyFileVersion("$version.0")]
[assembly: AssemblyVersion("$version.0")]
internal static class BuildInfo { public const string Version = "$version"; }
"@ | Set-Content -Path $info -Encoding ASCII

    Write-Host "Compiling the setup executable with csc" -ForegroundColor Cyan
    & $csc /nologo /target:winexe /platform:x64 /optimize+ /win32icon:$icon /win32manifest:$setupManifest `
        "/out:$setup" "/resource:$msi,MobiXournal.msi" $info $setupSource
    if ($LASTEXITCODE -ne 0) { throw "csc failed with exit code $LASTEXITCODE, so no setup was written." }
    if (-not (Test-Path $setup)) { throw "csc succeeded but the setup is not at $setup." }

    Invoke-Sign $msi
    Invoke-Sign $setup

    Write-Host "Staging the portable folder" -ForegroundColor Cyan
    $portableRoot = Join-Path $root "desktop\build\portable"
    $portableStage = Join-Path $portableRoot "MobiXournal"
    Remove-Item $portableRoot -Recurse -Force -ErrorAction SilentlyContinue
    New-Item -ItemType Directory -Force -Path $portableStage | Out-Null
    Copy-Item -Path (Join-Path $image "*") -Destination $portableStage -Recurse -Force
    # The marker switches DesktopHome to MobiXournal-data beside the executable (DesktopHome.kt).
    New-Item -ItemType File -Force -Path (Join-Path $portableStage "portable.marker") | Out-Null
    if (-not (Test-Path $portable)) { }
    Add-Type -AssemblyName System.IO.Compression
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    if (Test-Path $portable) { Remove-Item $portable -Force }
    # Entries are added one by one with forward slashes: .NET Framework's CreateFromDirectory writes
    # backslashes, which other tools read as part of the file name instead of a folder separator.
    $zip = [IO.Compression.ZipFile]::Open($portable, [IO.Compression.ZipArchiveMode]::Create)
    try {
        $prefixLength = $portableRoot.Length + 1
        Get-ChildItem $portableStage -Recurse -File | ForEach-Object {
            $entry = $_.FullName.Substring($prefixLength).Replace('\', '/')
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                $zip, $_.FullName, $entry, [IO.Compression.CompressionLevel]::Optimal) | Out-Null
        }
    } finally {
        $zip.Dispose()
    }
    if (-not (Test-Path $portable)) { throw "the portable zip was not written at $portable." }
} finally {
    if ($pfxFromSecret -and (Test-Path $pfxFromSecret)) { Remove-Item $pfxFromSecret -Force }
}

$setupSize = [math]::Round((Get-Item $setup).Length / 1MB, 1)
$portableSize = [math]::Round((Get-Item $portable).Length / 1MB, 1)
$msiSize = [math]::Round((Get-Item $msi).Length / 1MB, 1)
Write-Host "MobiXournal $version setup:    $setup ($setupSize MB)" -ForegroundColor Green
Write-Host "MobiXournal $version portable: $portable ($portableSize MB)" -ForegroundColor Green
Write-Host "MobiXournal $version MSI:      $msi ($msiSize MB, inner package of the setup)" -ForegroundColor DarkGray
