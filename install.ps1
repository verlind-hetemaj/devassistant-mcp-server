# DevAssistant one-step installer for Windows
$ErrorActionPreference = 'Stop'

function Install-Package($id, $name) {
    Write-Host "Installing $name ..."
    winget install -e --id $id --accept-package-agreements --accept-source-agreements
}

function Find-Java {
    $dirs = "$env:ProgramFiles\Eclipse Adoptium\jre-21*", "$env:ProgramFiles\Eclipse Adoptium\jdk-21*"
    Get-Item $dirs -ErrorAction SilentlyContinue |
        ForEach-Object { Join-Path $_.FullName 'bin\java.exe' } |
        Where-Object { Test-Path $_ } | Select-Object -Last 1
}

if (-not (Get-Command winget -ErrorAction SilentlyContinue)) {
    throw "winget is missing. Install 'App Installer' from the Microsoft Store, then run this again."
}
$jar = Join-Path $PSScriptRoot 'extension\devassistant.jar'
if (-not (Test-Path $jar)) { throw "Extract the whole ZIP first, then run install.bat from that folder." }

# 1. Requirements
if (-not (Find-Java)) { Install-Package 'EclipseAdoptium.Temurin.21.JRE' 'Java 21' }
$java = Find-Java
if (-not $java) { throw "Java 21 was not found after installing." }

$tesseract = "$env:ProgramFiles\Tesseract-OCR\tesseract.exe"
if (-not (Test-Path $tesseract)) { Install-Package 'UB-Mannheim.TesseractOCR' 'Tesseract OCR' }

if ((Read-Host "Install picture descriptions too (Ollama, a large download)? y/n") -eq 'y') {
    $ollama = "$env:LOCALAPPDATA\Programs\Ollama\ollama.exe"
    if (-not (Test-Path $ollama)) { Install-Package 'Ollama.Ollama' 'Ollama' }
    if (Test-Path $ollama) { & $ollama pull moondream }
    else { Write-Warning "Open a new terminal later and run: ollama pull moondream" }
}

# 2. Choose the folder DevAssistant may read
Add-Type -AssemblyName System.Windows.Forms
$dialog = New-Object System.Windows.Forms.FolderBrowserDialog
$dialog.Description = 'Choose the folder DevAssistant is allowed to read'
if ($dialog.ShowDialog() -ne 'OK') { throw "No folder chosen. Nothing was configured." }
$folder = $dialog.SelectedPath

if ($folder -eq [IO.Path]::GetPathRoot($folder) -or $folder -eq $env:USERPROFILE) {
    throw "Choose a smaller folder, not a whole drive or your user folder."
}
# 3. Copy the server to a permanent place
Read-Host "Quit Claude Desktop completely (tray icon > Quit), then press Enter"
$target = "$env:LOCALAPPDATA\DevAssistant"
New-Item -ItemType Directory -Force $target | Out-Null
Copy-Item $jar "$target\devassistant.jar" -Force

# 4. Add DevAssistant to Claude Desktop (other servers are kept)
$configDir = "$env:APPDATA\Claude"
$store = Get-Item "$env:LOCALAPPDATA\Packages\Claude_*\LocalCache\Roaming\Claude" -ErrorAction SilentlyContinue | Select-Object -First 1
if ($store) { $configDir = $store.FullName }
New-Item -ItemType Directory -Force $configDir | Out-Null
$configFile = Join-Path $configDir 'claude_desktop_config.json'

$config = New-Object PSObject
if (Test-Path $configFile) {
    Copy-Item $configFile "$configFile.backup-$(Get-Date -Format yyyyMMdd-HHmmss)"
    $raw = Get-Content $configFile -Raw -Encoding UTF8
    if ($raw -and $raw.Trim()) { $config = $raw | ConvertFrom-Json }
}
if (-not $config.mcpServers) {
    $config | Add-Member -NotePropertyName mcpServers -NotePropertyValue (New-Object PSObject) -Force
}
$server = [ordered]@{
    command = $java
    args    = @('-jar', "$target\devassistant.jar")
    env     = [ordered]@{
        DEVASSISTANT_ALLOWED_ROOTS = $folder
        DEVASSISTANT_TESSERACT     = $tesseract
    }
}
$config.mcpServers | Add-Member -NotePropertyName devassistant -NotePropertyValue $server -Force
$json = $config | ConvertTo-Json -Depth 32
[IO.File]::WriteAllText($configFile, $json, (New-Object Text.UTF8Encoding $false))

Write-Host "`nDone. Start Claude Desktop and ask it to scan: $folder" -ForegroundColor Green
