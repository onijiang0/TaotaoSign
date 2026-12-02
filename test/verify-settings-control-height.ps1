$ErrorActionPreference = 'Stop'
$adb = 'C:\Android\SdkReal\platform-tools\adb.exe'
& $adb shell input tap 170 970
& $adb shell uiautomator dump --compressed /sdcard/tts_settings_height_test.xml | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'UI dump failed' }
[xml]$ui = (& $adb shell cat /sdcard/tts_settings_height_test.xml) -join ''
$switch = $ui.SelectSingleNode('//node[@class="android.widget.Switch"]')
$provider = $ui.SelectSingleNode('//node[@class="android.widget.Button"]')
if ($null -eq $switch -or $null -eq $provider) { throw 'AI settings controls not visible' }
function Height($node) {
    if ($node.bounds -notmatch '^\[\d+,(\d+)\]\[\d+,(\d+)\]$') { throw 'Invalid bounds' }
    return [int]$Matches[2] - [int]$Matches[1]
}
$switchHeight = Height $switch
$providerHeight = Height $provider
Write-Output "switch=$switchHeight provider=$providerHeight"
if ($switchHeight -ne $providerHeight) { throw 'Settings controls must use the same minimum height' }
