# Temporary, not for main. Defender as on a PC at home, and what it says about a file from the internet.
$defender = "$env:ProgramFiles\Windows Defender\MpCmdRun.exe"
$downloads = "$env:USERPROFILE\Downloads"
function Everything-On {
  $p = Get-MpPreference
  "BEFORE exclusions: $($p.ExclusionPath -join ' '), real time off: $($p.DisableRealtimeMonitoring), cloud: $($p.MAPSReporting)"
  Remove-Item 'HKLM:\SOFTWARE\Policies\Microsoft\Windows Advanced Threat Protection' -Recurse -ErrorAction SilentlyContinue
  if ($p.ExclusionPath) { Remove-MpPreference -ExclusionPath $p.ExclusionPath }
  Set-MpPreference -DisableRealtimeMonitoring $false -DisableBehaviorMonitoring $false -DisableIOAVProtection $false -DisableScriptScanning $false -DisableBlockAtFirstSeen $false -DisableArchiveScanning $false
  Set-MpPreference -MAPSReporting Advanced -SubmitSamplesConsent SendSafeSamples -PUAProtection Enabled
  Start-Service WinDefend, WdNisSvc -ErrorAction SilentlyContinue
  foreach ($i in 1..30) { if ((Get-MpComputerStatus).RealTimeProtectionEnabled) { break }; Start-Sleep 3; Set-MpPreference -DisableRealtimeMonitoring $false }
  & $defender -SignatureUpdate | Select -Last 2
  & $defender -ValidateMapsConnection | Select -Last 3
  $s = Get-MpComputerStatus; $p = Get-MpPreference
  "AFTER exclusions: $($p.ExclusionPath -join ' '), real time $($s.RealTimeProtectionEnabled), behavior $($s.BehaviorMonitorEnabled), downloads $($s.IoavProtectionEnabled), cloud $($p.MAPSReporting), first seen off: $($p.DisableBlockAtFirstSeen), samples $($p.SubmitSamplesConsent), $($s.AMEngineVersion), $($s.AntivirusSignatureVersion)"
}
function Picture($name) {
  Add-Type -AssemblyName System.Windows.Forms, System.Drawing; $s = [Windows.Forms.SystemInformation]::VirtualScreen; $b = New-Object Drawing.Bitmap $s.Width, $s.Height
  [Drawing.Graphics]::FromImage($b).CopyFromScreen($s.Location, [Drawing.Point]::Empty, $s.Size); $b.Save("$pwd\$name.png")
}
function Versions { @(Get-ItemProperty HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\* -ErrorAction SilentlyContinue | ? DisplayName -eq 'Magma Client').DisplayVersion -join ' ' }
function Look($name, $when, $file) { "TRY $name`: $when, there $(Test-Path $file), launcher runs $(@(Get-Process Magma -ErrorAction SilentlyContinue).Count), installed '$(Versions)', threats $(@(Get-MpThreatDetection).Count)" }
function Scan($name, $file) { & $defender -Scan -ScanType 3 -File $file -DisableRemediation | ? { $_ -match 'found|Threat  ' } | % { "TRY $name`: $_" } }
function Mark($folder) { Get-ChildItem -Recurse -File $folder | % { Set-Content $_.FullName -Stream Zone.Identifier -Value "[ZoneTransfer]`r`nZoneId=3" } }
function Close-All { Get-Process Magma*, smartscreen -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue }
# Like a download, then a click on it, then as if somebody had said yes to the question of Windows
function Try-It($name, $file) {
  $there = "$downloads\$name"; New-Item -ItemType Directory $there | Out-Null
  try { Copy-Item $file $there -ErrorAction Stop } catch { "TRY $name`: $($_.Exception.Message)"; return }
  $file = "$there\$(Split-Path -Leaf $file)"; Mark $there
  Start-Sleep 8; Look $name 'after the download' $file; Scan $name $file
  explorer.exe $file; Start-Sleep 12; Look $name 'after a click on it' $file; Picture "$name-click"; Close-All
  Unblock-File $file; Start-Process $file; Start-Sleep 5; Picture "$name-runs"; Start-Sleep 25; Look $name 'after running it' $file; Picture "$name-ran"
}
function Found {
  Get-MpThreat | % { "THREAT $($_.ThreatName) $($_.ThreatID) $($_.Resources -join ' ')" }
  Get-MpThreatDetection | % { "DETECTION $($_.ThreatID) source $($_.DetectionSourceTypeID) $($_.ProcessName) $($_.Resources -join ' ')" }
  "FOUND $(@(Get-MpThreatDetection).Count)"
}
