# Windows Dependency Installer for App Builder Dashboard
# Installs Java JDK 17 and Android SDK programmatically to user's Local AppData.

$ErrorActionPreference = "Stop"

$DepsDir = "$env:LOCALAPPDATA\MosqueConnectBuilder\deps"
$JdkDir = "$DepsDir\jdk17"
$SdkDir = "$DepsDir\android-sdk"

Write-Output "=== Starting Dependency Installation ==="
Write-Output "Target Directory: $DepsDir"

# Create destination directory
if (-not (Test-Path $DepsDir)) {
    New-Item -ItemType Directory -Force -Path $DepsDir | Out-Null
}

# 1. INSTALL JAVA JDK 17 (Portable Temurin)
if (-not (Test-Path "$JdkDir\bin\javac.exe")) {
    Write-Output "JDK 17 not found. Downloading Adoptium Temurin JDK 17..."
    $JdkUrl = "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.10%2B7/OpenJDK17U-jdk_x64_windows_hotspot_17.0.10_7.zip"
    $JdkZip = "$DepsDir\jdk17.zip"
    
    Write-Output "Downloading from: $JdkUrl"
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    Invoke-WebRequest -Uri $JdkUrl -OutFile $JdkZip -UseBasicParsing
    
    Write-Output "Extracting JDK 17..."
    $TempExtract = "$DepsDir\jdk_temp"
    if (Test-Path $TempExtract) { Remove-Item -Recurse -Force $TempExtract }
    
    Expand-Archive -Path $JdkZip -DestinationPath $TempExtract -Force
    
    # Locate subfolder and move contents to $JdkDir
    $SubFolder = Get-ChildItem -Path $TempExtract -Directory | Select-Object -First 1
    if (-not (Test-Path $JdkDir)) { New-Item -ItemType Directory -Path $JdkDir | Out-Null }
    Move-Item -Path "$($SubFolder.FullName)\*" -Destination $JdkDir -Force
    
    # Clean up zip and temp folder
    Remove-Item -Path $JdkZip -Force
    Remove-Item -Recurse -Force $TempExtract
    Write-Output "JDK 17 installed successfully!"
} else {
    Write-Output "JDK 17 is already installed."
}

# Set JAVA_HOME temporarily for this script
$env:JAVA_HOME = $JdkDir
$env:Path = "$JdkDir\bin;" + $env:Path

# 2. INSTALL ANDROID SDK
$CmdLineToolsPath = "$SdkDir\cmdline-tools\latest\bin\sdkmanager.bat"
if (-not (Test-Path $CmdLineToolsPath)) {
    Write-Output "Android SDK Command Line Tools not found. Downloading..."
    $SdkUrl = "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip"
    $SdkZip = "$DepsDir\sdk.zip"
    
    Write-Output "Downloading from: $SdkUrl"
    Invoke-WebRequest -Uri $SdkUrl -OutFile $SdkZip -UseBasicParsing
    
    Write-Output "Extracting SDK Command Line Tools..."
    $TempExtractSdk = "$DepsDir\sdk_temp"
    if (Test-Path $TempExtractSdk) { Remove-Item -Recurse -Force $TempExtractSdk }
    Expand-Archive -Path $SdkZip -DestinationPath $TempExtractSdk -Force
    
    # Structure must be: $SdkDir/cmdline-tools/latest
    $LatestDir = "$SdkDir\cmdline-tools\latest"
    if (-not (Test-Path "$SdkDir\cmdline-tools")) { New-Item -ItemType Directory -Path "$SdkDir\cmdline-tools" | Out-Null }
    if (Test-Path $LatestDir) { Remove-Item -Recurse -Force $LatestDir }
    
    Move-Item -Path "$TempExtractSdk\cmdline-tools" -Destination $LatestDir -Force
    
    # Clean up zip and temp folder
    Remove-Item -Path $SdkZip -Force
    Remove-Item -Recurse -Force $TempExtractSdk
    Write-Output "Android Command Line Tools extracted successfully!"
} else {
    Write-Output "Android Command Line Tools already present."
}

# 3. ACCEPT LICENSES AUTOMATICALLY
Write-Output "Accepting Android SDK Licenses..."
$LicensesDir = "$SdkDir\licenses"
if (-not (Test-Path $LicensesDir)) {
    New-Item -ItemType Directory -Path $LicensesDir | Out-Null
}

# Pre-populate license acceptance hashes to bypass interactive prompts
Set-Content -Path "$LicensesDir\android-sdk-license" -Value "24333f8a63b6825ea9c5514f83c2829b004d1fee`n8933bad161ad562d1a38114d6f3761a6b8560e11" -Force
Set-Content -Path "$LicensesDir\android-sdk-preview-license" -Value "84831b9409646a918e30573bab4c9c91346d8abd" -Force
Set-Content -Path "$LicensesDir\sdk-common-license" -Value "d975f751698a77b662f1854be83e0e70476484b2" -Force

# 4. DOWNLOAD REQUIRED BUILD PLATFORMS & TOOLS
Write-Output "Installing Android SDK Platforms and Build Tools..."
& $CmdLineToolsPath --sdk_root=$SdkDir "platform-tools" "build-tools;34.0.0" "platforms;android-34" | Out-Default

Write-Output "=== Dependency Installation Complete! ==="
