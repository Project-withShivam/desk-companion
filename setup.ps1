# Puffy: guided setup for the Windows PC. Run setup.cmd (double-click) and answer the questions.
# It never needs your passwords or keys, and it asks before every change to Windows.
param(
    [string]$InstallDir,
    [switch]$Test   # Developers: copy the files only. No questions, firewall, shortcut or launch.
)
$ErrorActionPreference = 'Stop'
$Repo = 'Project-withShivam/desk-companion'
$Releases = "https://github.com/$Repo/releases/latest"

function Step($n, $text) { Write-Host ""; Write-Host "[$n/5] $text" -ForegroundColor Cyan }
function Ask($question) {
    if ($Test) { return $false }
    return (Read-Host "$question (y/n)") -match '^\s*y'
}
# Runs one script as administrator; Windows shows its own "Yes/No" box first.
function Invoke-Admin($script) {
    $encoded = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes("`$ErrorActionPreference='Stop'; $script"))
    try {
        $p = Start-Process powershell.exe -Verb RunAs -Wait -PassThru -WindowStyle Hidden -ArgumentList "-NoProfile -EncodedCommand $encoded"
        return $p.ExitCode -eq 0
    } catch { return $false }
}

Write-Host "Puffy setup" -ForegroundColor Magenta
if ([Environment]::OSVersion.Version.Major -lt 10) { throw "Puffy needs Windows 10 or 11." }

if (-not $InstallDir) {
    $old = Join-Path $env:LOCALAPPDATA 'Programs\ORBIT'
    $InstallDir = if (Test-Path (Join-Path $old 'Orbit.exe')) { $old } else { Join-Path $env:LOCALAPPDATA 'Programs\Puffy' }
}
$exe = Join-Path $InstallDir 'Orbit.exe'

Step 1 "Getting the PC app"
$work = Join-Path $env:TEMP ("puffy-setup-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $work | Out-Null
$project = Join-Path $PSScriptRoot 'windows\Orbit.Tray\Orbit.Tray.csproj'
$hasSdk = [bool](Get-Command dotnet -ErrorAction SilentlyContinue) -and ((& dotnet --list-sdks) -match '^1\d\.')

if (Test-Path (Join-Path $PSScriptRoot 'Orbit.exe')) {
    $source = $PSScriptRoot
    Write-Host "Using the app in this folder."
} else {
    $source = $null
    if (-not (Test-Path $project) -or -not $Test) {
        try {
            Write-Host "Downloading the latest release..."
            $zip = Join-Path $work 'puffy-pc.zip'
            [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
            Invoke-WebRequest "$Releases/download/puffy-pc.zip" -OutFile $zip -UseBasicParsing
            Expand-Archive $zip (Join-Path $work 'app')
            $source = Join-Path $work 'app'
        } catch { Write-Host "No download available. Will build it from the code instead." }
    }
    if (-not $source) {
        if (-not (Test-Path $project)) { throw "Could not download. Check your internet, or get puffy-pc.zip from $Releases" }
        if (-not $hasSdk) {
            Write-Host "Building needs the free Microsoft .NET 10 SDK."
            if (-not (Ask "Install it now with winget?")) { throw "Install the .NET 10 SDK, then run setup again." }
            winget install --id Microsoft.DotNet.SDK.10 -e
            $env:Path += ";$env:ProgramFiles\dotnet"
        }
        $source = Join-Path $work 'app'
        & dotnet publish $project -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true -p:IncludeNativeLibrariesForSelfExtract=true -p:EnableCompressionInSingleFile=true -o $source --nologo -v quiet
        if ($LASTEXITCODE -ne 0) { throw "The build failed. Send the messages above with your bug report." }
    }
}

Step 2 "Installing to $InstallDir"
$running = Get-Process Orbit -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq $exe }
if ($running) {
    if (-not (Ask "Puffy is running. Close it to update?")) { throw "Close Puffy, then run setup again." }
    $running | Stop-Process
    $running | Wait-Process
}
New-Item -ItemType Directory -Force -Path $InstallDir | Out-Null
Get-ChildItem $source -File | Where-Object { $_.Name -ne 'Puffy.apk' -and $_.Extension -ne '.pdb' } | Copy-Item -Destination $InstallDir -Force
if (-not (Test-Path $exe)) { throw "Orbit.exe is missing after copying." }
Write-Host "Done."
Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue

Step 3 "Letting your phone reach this PC (Windows Firewall)"
Write-Host "Adds two rules, only for Puffy, only on PRIVATE networks, only from your own Wi-Fi:"
Write-Host "  TCP 47821 (connection)   UDP 47822 (finding the PC again)"
if (Ask "Add them? Windows will ask for administrator permission") {
    $p = $exe.Replace("'", "''")
    $rules = "Get-NetFirewallRule -DisplayName 'Puffy connection','Puffy discovery' -ErrorAction SilentlyContinue | Remove-NetFirewallRule; " +
        "New-NetFirewallRule -DisplayName 'Puffy connection' -Direction Inbound -Action Allow -Protocol TCP -LocalPort 47821 -Program '$p' -Profile Private -RemoteAddress LocalSubnet | Out-Null; " +
        "New-NetFirewallRule -DisplayName 'Puffy discovery' -Direction Inbound -Action Allow -Protocol UDP -LocalPort 47822 -Program '$p' -Profile Private -RemoteAddress LocalSubnet | Out-Null"
    if (Invoke-Admin $rules) { Write-Host "Rules added." } else { Write-Host "Not added. Run setup again to retry." -ForegroundColor Yellow }
} else { Write-Host "Skipped. The phone will not connect without them." -ForegroundColor Yellow }

foreach ($net in @(Get-NetConnectionProfile -ErrorAction SilentlyContinue | Where-Object { $_.NetworkCategory -eq 'Public' })) {
    Write-Host ""
    Write-Host "Windows treats the network '$($net.Name)' as PUBLIC, so the rules do not apply there." -ForegroundColor Yellow
    Write-Host "Say yes ONLY if this is your own home network, never a cafe, hotel, college or office."
    if (Ask "Mark '$($net.Name)' as Private?") {
        if (-not (Invoke-Admin "Set-NetConnectionProfile -InterfaceIndex $($net.InterfaceIndex) -NetworkCategory Private")) {
            Write-Host "Could not change it. Use Settings > Network & internet." -ForegroundColor Yellow
        }
    }
}

Step 4 "Start menu shortcut"
if (-not $Test) {
    $link = (New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path ([Environment]::GetFolderPath('Programs')) 'Puffy.lnk'))
    $link.TargetPath = $exe
    $link.Save()
    Write-Host "Added 'Puffy' to the Start menu."
} else { Write-Host "Skipped (test)." }

Step 5 "Your phone"
Write-Host "1. On the phone, open  $Releases"
Write-Host "2. Download Puffy.apk, open it and allow installing when Android asks."
Write-Host "3. On the PC, in the Puffy window, press 'Pair a phone'."
Write-Host "4. On the phone, scan the QR code."
if (-not $Test) {
    Start-Process $exe
    Write-Host ""
    Write-Host "Puffy is starting. Optional: tick 'Start Puffy when I sign in to Windows' in its window."
}
Write-Host ""
Write-Host "Setup finished." -ForegroundColor Green
