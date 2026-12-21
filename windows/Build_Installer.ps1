# STORM SATURN - Automated Windows x64 Release & StormInstaller Build Pipeline (Low-CPU Compliant)
$ErrorActionPreference = "Stop"
[System.Diagnostics.Process]::GetCurrentProcess().PriorityClass = [System.Diagnostics.ProcessPriorityClass]::BelowNormal

$scriptDir = $PSScriptRoot
if (-not $scriptDir) { $scriptDir = "f:\STORM SATURN\windows" }
$repoRoot = Split-Path -Parent $scriptDir
$desktopProj = Join-Path $scriptDir "src\StormSaturn.Desktop\StormSaturn.Desktop.csproj"
$installerDir = Join-Path $scriptDir "installer\StormSaturn.Installer"
$installerProj = Join-Path $installerDir "StormSaturn.Installer.csproj"
$payloadDir = Join-Path $installerDir "Payload"
$payloadZip = Join-Path $payloadDir "Payload.zip"
$releasesDir = Join-Path $repoRoot "releases"

if (-not (Test-Path $payloadDir)) { New-Item -ItemType Directory -Path $payloadDir -Force | Out-Null }
if (-not (Test-Path $releasesDir)) { New-Item -ItemType Directory -Path $releasesDir -Force | Out-Null }

$appVersion = "2.4.11"
try {
    [xml]$projXml = Get-Content $desktopProj
    $verNode = ($projXml.Project.PropertyGroup | ForEach-Object { $_.Version } | Where-Object { $_ } | Select-Object -First 1)
    if ($verNode) { $appVersion = ([string]$verNode).Trim().TrimStart('v', 'V') }
} catch { }

Write-Host "=== STORM SATURN $appVersion Windows x64 Build & Pack ===" -ForegroundColor Cyan

# Step 0: Stop running instances
foreach ($proc in @("STORM_SATURN", "StormSaturn.Desktop", "StormInstaller")) {
    Get-Process -Name $proc -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
}
Start-Sleep -Milliseconds 400

# Step 1: Publish self-contained win-x64 StormSaturn.Desktop (Low-CPU -m:2)
$publishDir = Join-Path $scriptDir "src\StormSaturn.Desktop\bin\Release\net10.0\win-x64\publish"
if (Test-Path $publishDir) { Remove-Item $publishDir -Recurse -Force -ErrorAction SilentlyContinue }

Write-Host "[1/6] Publishing StormSaturn.Desktop (net10.0 win-x64, Low-CPU -m:2)..." -ForegroundColor Yellow
& dotnet publish $desktopProj -c Release -r win-x64 --self-contained true -m:2 /nr:false
if ($LASTEXITCODE -ne 0) { throw "StormSaturn.Desktop publish failed (rc=$LASTEXITCODE)" }

# Step 2: Ensure all native cores, Ymir standalone, librashader, shaders, and storm_saturn_core.dll are staged
Write-Host "[2/6] Staging native cores, Ymir 0.4.1, librashader, and shaders..." -ForegroundColor Yellow
$coreDllSrc = Join-Path $repoRoot "core\build_win\storm_saturn_core.dll"
if (-not (Test-Path $coreDllSrc)) {
    $coreDllSrc = Join-Path $repoRoot "core\build_win\Release\storm_saturn_core.dll"
}
if (Test-Path $coreDllSrc) {
    Copy-Item $coreDllSrc (Join-Path $publishDir "storm_saturn_core.dll") -Force
} else {
    Write-Warning "storm_saturn_core.dll not found at core\build_win yet; packaging managed + third_party cores."
}

$winCoresSrc = Join-Path $repoRoot "third_party\cores\win64"
$winCoresDst = Join-Path $publishDir "cores"
if (Test-Path $winCoresSrc) {
    New-Item -ItemType Directory -Path $winCoresDst -Force | Out-Null
    Copy-Item "$winCoresSrc\*.dll" $winCoresDst -Force
}

$ymirSrc = Join-Path $repoRoot "third_party\cores\ymir_standalone"
$ymirDst = Join-Path $publishDir "cores\ymir"
if (Test-Path $ymirSrc) {
    New-Item -ItemType Directory -Path $ymirDst -Force | Out-Null
    Copy-Item "$ymirSrc\*" $ymirDst -Recurse -Force
}

$librashaderSrc = Join-Path $repoRoot "third_party\librashader_win64\librashader_capi.dll"
if (Test-Path $librashaderSrc) {
    Copy-Item $librashaderSrc (Join-Path $publishDir "librashader_capi.dll") -Force
}

$bezelsSrc = Join-Path $scriptDir "assets\bezels"
$bezelsDst = Join-Path $publishDir "bezels"
if (Test-Path $bezelsSrc) {
    New-Item -ItemType Directory -Path $bezelsDst -Force | Out-Null
    Copy-Item "$bezelsSrc\*" $bezelsDst -Recurse -Force
}

$shadersSrc = Join-Path $scriptDir "assets\shaders"
$shadersDst = Join-Path $publishDir "shaders"
if (Test-Path $shadersSrc) {
    New-Item -ItemType Directory -Path $shadersDst -Force | Out-Null
    Copy-Item "$shadersSrc\*" $shadersDst -Recurse -Force
}

$appExe = Join-Path $publishDir "STORM_SATURN.exe"
$appDll = Join-Path $publishDir "STORM_SATURN.dll"
$coreDll = Join-Path $publishDir "storm_saturn_core.dll"
if (-not (Test-Path $appExe)) { throw "Missing published executable: $appExe" }

# Step 3: Locate CN=STORM TEAM Master Certificate & Sign Binaries
Write-Host "[3/6] Signing desktop binaries with CN=STORM TEAM certificate..." -ForegroundColor Yellow
$trustedThumb = "D996584B7CA0B17D2A348D321D06F1071CA46E58"
$cert = Get-ChildItem Cert:\CurrentUser\My, Cert:\LocalMachine\My -ErrorAction SilentlyContinue |
    Where-Object { $_.HasPrivateKey -and $_.Thumbprint -eq $trustedThumb } |
    Select-Object -First 1
if (-not $cert) {
    $cert = Get-ChildItem Cert:\CurrentUser\My, Cert:\LocalMachine\My -ErrorAction SilentlyContinue |
        Where-Object { $_.HasPrivateKey -and $_.Subject -like "*CN=STORM TEAM*" } |
        Select-Object -First 1
}
if (-not $cert) {
    throw "CRITICAL ERROR: CN=STORM TEAM certificate with private key not found in CurrentUser\My or LocalMachine\My!"
}
$certThumb = $cert.Thumbprint
Write-Host "  Certificate: $($cert.Subject) [$certThumb]" -ForegroundColor Green

$cerInstaller = Join-Path $installerDir "STORM_Certificate.cer"
[System.IO.File]::WriteAllBytes($cerInstaller, $cert.Export([System.Security.Cryptography.X509Certificates.X509ContentType]::Cert))
Copy-Item $cerInstaller (Join-Path $publishDir "STORM_Certificate.cer") -Force

$signtool = Get-ChildItem "C:\Program Files (x86)\Windows Kits\10\bin\*\x64\signtool.exe" -ErrorAction SilentlyContinue |
    Sort-Object FullName -Descending |
    Select-Object -First 1 -ExpandProperty FullName

function Invoke-StormSign([string]$TargetPath) {
    $tsUrls = @(
        "http://timestamp.digicert.com",
        "http://timestamp.sectigo.com",
        "http://tsa.starfieldtech.com",
        "http://timestamp.entrust.net/TSS/RFC3161sha2TS"
    )
    $signed = $false
    foreach ($ts in $tsUrls) {
        for ($attempt = 1; $attempt -le 2; $attempt++) {
            if ($signtool -and (Test-Path $signtool)) {
                & $signtool sign /fd SHA256 /tr $ts /td SHA256 /d "STORM SATURN" /du "https://github.com/ReiKatari/STORM_SATURN" /sha1 $certThumb $TargetPath
                if ($LASTEXITCODE -eq 0) { $signed = $true; break }
            } else {
                $res = Set-AuthenticodeSignature -FilePath $TargetPath -Certificate $cert -HashAlgorithm SHA256 -TimestampServer $ts
                if ($res.Status -eq [System.Management.Automation.SignatureStatus]::Valid) { $signed = $true; break }
            }
            Start-Sleep -Milliseconds 500
        }
        if ($signed) { break }
    }
    if (-not $signed) {
        Write-Warning "Timestamp signing failed for $TargetPath, signing without timestamp..."
        if ($signtool -and (Test-Path $signtool)) {
            & $signtool sign /fd SHA256 /d "STORM SATURN" /du "https://github.com/ReiKatari/STORM_SATURN" /sha1 $certThumb $TargetPath
            if ($LASTEXITCODE -ne 0) { throw "signtool failed for $TargetPath" }
        } else {
            Set-AuthenticodeSignature -FilePath $TargetPath -Certificate $cert -HashAlgorithm SHA256 | Out-Null
        }
    }
}

# (Unblock-File skipped for freshly built output - avoids 15-45s scan)
Invoke-StormSign $appExe
if (Test-Path $appDll) { Invoke-StormSign $appDll }
if (Test-Path $coreDll) { Invoke-StormSign $coreDll }

# Step 4: Package Portable ZIP and Payload.zip (Low-CPU -mmt=2)
Write-Host "[4/6] Packaging Portable ZIP and Payload.zip..." -ForegroundColor Yellow
$portableZip = Join-Path $releasesDir "STORM_SATURN_${appVersion}_Windows_x64.zip"
if (Test-Path $portableZip) { Remove-Item $portableZip -Force }
if (Test-Path $payloadZip) { Remove-Item $payloadZip -Force }

$sevenZip = @("F:\STORM SWITCH BOX\tools\7z.exe", "C:\Program Files\7-Zip\7z.exe") | Where-Object { Test-Path $_ } | Select-Object -First 1
if ($sevenZip) {
    & $sevenZip a -tzip -mx=7 -mmt=2 $portableZip "$publishDir\*"
    if ($LASTEXITCODE -ne 0) { throw "7z packaging failed (rc=$LASTEXITCODE)" }
} else {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [System.IO.Compression.ZipFile]::CreateFromDirectory($publishDir, $portableZip, [System.IO.Compression.CompressionLevel]::Optimal, $false)
}
Copy-Item $portableZip $payloadZip -Force

# Step 5: Publish StormSaturn.Installer
Write-Host "[5/6] Publishing StormInstaller (win-x64 single-file, Low-CPU -m:2)..." -ForegroundColor Yellow
$instPublishDir = Join-Path $installerDir "bin\Release\net10.0-windows\win-x64\publish"
if (Test-Path $instPublishDir) { Remove-Item $instPublishDir -Recurse -Force -ErrorAction SilentlyContinue }

& dotnet publish $installerProj -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true -p:IncludeNativeLibrariesForSelfExtract=true -p:EnableCompressionInSingleFile=true -m:2 /nr:false
if ($LASTEXITCODE -ne 0) { throw "StormSaturn.Installer publish failed (rc=$LASTEXITCODE)" }

$builtSetup = Join-Path $instPublishDir "StormInstaller.exe"
if (-not (Test-Path $builtSetup)) { throw "Built installer not found: $builtSetup" }

# Step 6: Sign Setup.exe & Verify
Write-Host "[6/6] Signing STORM_SATURN_${appVersion}_Setup.exe..." -ForegroundColor Yellow
$setupDest = Join-Path $releasesDir "STORM_SATURN_${appVersion}_Setup.exe"
Copy-Item $builtSetup $setupDest -Force
Unblock-File -Path $setupDest -ErrorAction SilentlyContinue
Invoke-StormSign $setupDest
Unblock-File -Path $setupDest -ErrorAction SilentlyContinue

$sig = Get-AuthenticodeSignature $setupDest
Write-Host "=== DONE ===" -ForegroundColor Green
Write-Host "Signature: $($sig.Status) | $($sig.SignerCertificate.Subject)" -ForegroundColor Green
Write-Host "Setup:     $setupDest ($((Get-Item $setupDest).Length) bytes)" -ForegroundColor Green
Write-Host "Portable:  $portableZip ($((Get-Item $portableZip).Length) bytes)" -ForegroundColor Green
if ($sig.Status -ne [System.Management.Automation.SignatureStatus]::Valid) {
    throw "Signature verification failed: $($sig.Status)"
}
