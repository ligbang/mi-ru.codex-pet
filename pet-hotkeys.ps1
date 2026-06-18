param(
  [int]$Step = 40,
  [string]$StatePath = "$env:USERPROFILE\.codex\.codex-global-state.json"
)

$ErrorActionPreference = "Stop"

Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing

Add-Type -ReferencedAssemblies "System.Windows.Forms.dll","System.Drawing.dll" -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
using System.Windows.Forms;

public static class HotkeyNative {
  public const int WM_HOTKEY = 0x0312;
  public const uint MOD_ALT = 0x0001;
  public const uint MOD_CONTROL = 0x0002;

  [DllImport("user32.dll", SetLastError = true)]
  public static extern bool RegisterHotKey(IntPtr hWnd, int id, uint fsModifiers, uint vk);

  [DllImport("user32.dll", SetLastError = true)]
  public static extern bool UnregisterHotKey(IntPtr hWnd, int id);
}

public class PetHotkeyForm : Form {
  public event Action<int> HotkeyPressed;

  public PetHotkeyForm() {
    ShowInTaskbar = false;
    WindowState = FormWindowState.Minimized;
    Opacity = 0;
  }

  protected override void SetVisibleCore(bool value) {
    base.SetVisibleCore(false);
  }

  protected override void WndProc(ref Message m) {
    if (m.Msg == HotkeyNative.WM_HOTKEY && HotkeyPressed != null) {
      HotkeyPressed(m.WParam.ToInt32());
    }
    base.WndProc(ref m);
  }
}
"@

function Backup-StateFile {
  if (-not (Test-Path -LiteralPath $StatePath)) {
    throw "Cannot find Codex state file: $StatePath"
  }

  $backupPath = "$StatePath.pet-hotkeys.bak"
  if (-not (Test-Path -LiteralPath $backupPath)) {
    Copy-Item -LiteralPath $StatePath -Destination $backupPath
  }
}

function Move-BoundsObject {
  param(
    [Parameter(Mandatory = $true)] $Bounds,
    [Parameter(Mandatory = $true)] [int] $DeltaX
  )

  if ($null -eq $Bounds) { return }

  if ($Bounds.PSObject.Properties.Name -contains "x") {
    $Bounds.x = [int]$Bounds.x + $DeltaX
  }

  if ($Bounds.PSObject.Properties.Name -contains "anchor" -and $null -ne $Bounds.anchor) {
    if ($Bounds.anchor.PSObject.Properties.Name -contains "x") {
      $Bounds.anchor.x = [int]$Bounds.anchor.x + $DeltaX
    }
  }
}

function Get-JsonObjectRange {
  param(
    [Parameter(Mandatory = $true)] [string] $Text,
    [Parameter(Mandatory = $true)] [string] $PropertyName
  )

  $propertyToken = '"' + $PropertyName + '"'
  $propertyIndex = $Text.IndexOf($propertyToken, [StringComparison]::Ordinal)
  if ($propertyIndex -lt 0) {
    throw "Cannot find $PropertyName in $StatePath"
  }

  $colonIndex = $Text.IndexOf(":", $propertyIndex + $propertyToken.Length)
  if ($colonIndex -lt 0) {
    throw "Cannot find value for $PropertyName in $StatePath"
  }

  $startIndex = $Text.IndexOf("{", $colonIndex + 1)
  if ($startIndex -lt 0) {
    throw "Cannot find object for $PropertyName in $StatePath"
  }

  $depth = 0
  $inString = $false
  $escaped = $false

  for ($i = $startIndex; $i -lt $Text.Length; $i++) {
    $char = $Text[$i]

    if ($inString) {
      if ($escaped) {
        $escaped = $false
      }
      elseif ($char -eq "\") {
        $escaped = $true
      }
      elseif ($char -eq '"') {
        $inString = $false
      }
      continue
    }

    if ($char -eq '"') {
      $inString = $true
    }
    elseif ($char -eq "{") {
      $depth++
    }
    elseif ($char -eq "}") {
      $depth--
      if ($depth -eq 0) {
        return [PSCustomObject]@{ Start = $startIndex; End = $i }
      }
    }
  }

  throw "Cannot parse object for $PropertyName in $StatePath"
}

function Move-BoundsJsonText {
  param(
    [Parameter(Mandatory = $true)] [string] $BoundsJson,
    [Parameter(Mandatory = $true)] [int] $DeltaX
  )

  $pattern = '("x"\s*:\s*)(-?\d+)'
  $evaluator = [System.Text.RegularExpressions.MatchEvaluator]{
    param([System.Text.RegularExpressions.Match] $match)

    $prefixStart = [Math]::Max(0, $match.Index - 32)
    $prefixLength = $match.Index - $prefixStart
    $prefix = $BoundsJson.Substring($prefixStart, $prefixLength)

    if ($prefix -match 'displayBounds"\s*:\s*\{\s*$') {
      return $match.Value
    }

    $newValue = [int]$match.Groups[2].Value + $DeltaX
    return $match.Groups[1].Value + $newValue
  }

  return [System.Text.RegularExpressions.Regex]::Replace($BoundsJson, $pattern, $evaluator)
}

function Move-Pet {
  param([Parameter(Mandatory = $true)] [int] $DeltaX)

  Backup-StateFile

  $utf8 = New-Object System.Text.UTF8Encoding($false)
  $json = [System.IO.File]::ReadAllText($StatePath, $utf8)
  $range = Get-JsonObjectRange -Text $json -PropertyName "electron-avatar-overlay-bounds"
  $boundsJson = $json.Substring($range.Start, $range.End - $range.Start + 1)
  $newBoundsJson = Move-BoundsJsonText -BoundsJson $boundsJson -DeltaX $DeltaX
  $newJson = $json.Substring(0, $range.Start) + $newBoundsJson + $json.Substring($range.End + 1)

  [System.IO.File]::WriteAllText($StatePath, $newJson, $utf8)
  Write-Host ("Pet position changed: {0:+#;-#;0}px" -f $DeltaX)
}

$script:notifyIcon = $null

function Show-Notice {
  param(
    [Parameter(Mandatory = $true)] [string] $Text
  )

  if ($null -ne $script:notifyIcon) {
    $script:notifyIcon.ShowBalloonTip(1200, "Codex Pet", $Text, [System.Windows.Forms.ToolTipIcon]::Info)
  }
}

function Invoke-MovePet {
  param([Parameter(Mandatory = $true)] [int] $DeltaX)

  try {
    Move-Pet -DeltaX $DeltaX
    Show-Notice -Text ("Position changed: {0:+#;-#;0}px" -f $DeltaX)
  }
  catch {
    Write-Host $_.Exception.Message
    if ($null -ne $script:notifyIcon) {
      $script:notifyIcon.ShowBalloonTip(3000, "Codex Pet", $_.Exception.Message, [System.Windows.Forms.ToolTipIcon]::Error)
    }
  }
}

function New-TrayIcon {
  $contextMenu = New-Object System.Windows.Forms.ContextMenuStrip

  $moveLeftItem = New-Object System.Windows.Forms.ToolStripMenuItem
  $moveLeftItem.Text = "Move Left    Ctrl+Alt+Left"
  $moveLeftItem.Add_Click({ Invoke-MovePet -DeltaX (-$Step) })
  [void]$contextMenu.Items.Add($moveLeftItem)

  $moveRightItem = New-Object System.Windows.Forms.ToolStripMenuItem
  $moveRightItem.Text = "Move Right   Ctrl+Alt+Right"
  $moveRightItem.Add_Click({ Invoke-MovePet -DeltaX $Step })
  [void]$contextMenu.Items.Add($moveRightItem)

  [void]$contextMenu.Items.Add((New-Object System.Windows.Forms.ToolStripSeparator))

  $exitItem = New-Object System.Windows.Forms.ToolStripMenuItem
  $exitItem.Text = "Exit"
  $exitItem.Add_Click({
    if ($null -ne $script:notifyIcon) {
      $script:notifyIcon.Visible = $false
      $script:notifyIcon.Dispose()
    }
    [System.Windows.Forms.Application]::Exit()
  })
  [void]$contextMenu.Items.Add($exitItem)

  $icon = New-Object System.Windows.Forms.NotifyIcon
  $icon.Text = "Codex Pet Controls"
  $icon.Icon = [System.Drawing.SystemIcons]::Application
  $icon.ContextMenuStrip = $contextMenu
  $icon.Visible = $true
  $script:notifyIcon = $icon

  return $icon
}

$hotkeys = @{
  1 = @{ Name = "Ctrl+Alt+Left";  Delta = -$Step; Key = 0x25 }
  2 = @{ Name = "Ctrl+Alt+Right"; Delta =  $Step; Key = 0x27 }
}

try {
  [void](New-TrayIcon)
  $form = New-Object PetHotkeyForm

  foreach ($entry in $hotkeys.GetEnumerator()) {
    $ok = [HotkeyNative]::RegisterHotKey($form.Handle, [int]$entry.Key, [HotkeyNative]::MOD_CONTROL -bor [HotkeyNative]::MOD_ALT, [uint32]$entry.Value.Key)
    if (-not $ok) {
      throw "Failed to register $($entry.Value.Name). It may already be used by another app."
    }
  }

  Write-Host "Codex pet hotkeys are running."
  Write-Host "Right-click the tray icon for a menu."
  Write-Host "Ctrl+Alt+Left  : move left"
  Write-Host "Ctrl+Alt+Right : move right"
  Write-Host "Use the tray menu Exit item or close this PowerShell window to stop."
  Write-Host "If the pet does not move immediately, reopen the pet overlay or restart Codex."

  $form.add_HotkeyPressed({
    param([int]$id)

    if ($hotkeys.ContainsKey($id)) {
      Invoke-MovePet -DeltaX $hotkeys[$id].Delta
    }
  })

  [System.Windows.Forms.Application]::Run($form)
}
finally {
  if ($null -ne $form) {
    foreach ($id in $hotkeys.Keys) {
      [void][HotkeyNative]::UnregisterHotKey($form.Handle, [int]$id)
    }
    $form.Dispose()
  }

  if ($null -ne $script:notifyIcon) {
    $script:notifyIcon.Visible = $false
    $script:notifyIcon.Dispose()
  }
}
