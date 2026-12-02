$ErrorActionPreference = 'Stop'
$adb = 'C:\Android\SdkReal\platform-tools\adb.exe'
$remote = '/sdcard/tts-home-check-' + [guid]::NewGuid().ToString('N') + '.xml'
try {
    & $adb shell uiautomator dump $remote | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Unable to read home UI' }
    $xml = (& $adb shell cat $remote) -join "`n"
    if ($LASTEXITCODE -ne 0 -or $xml -notmatch 'package="com\.mangi\.taotaosign"') { throw 'TaotaoSign home UI not available' }
    if ($xml -match 'text="[^"\r\n]*\d{8,}[^"\r\n]*"') { throw 'Home displays a long unmasked numeric identifier' }
    if ($xml -match 'text="\u6dd8\u5b9d\uff1a' -or $xml -match 'text="(Verify ID|Product|Device|Android Version|System Version|Build Date):') { throw 'Home still displays host status or device information' }
    if ($xml -notmatch 'text="\u6a21\u5757\u5df2\u6fc0\u6d3b') { throw 'Expected activation status missing' }
    Write-Output 'PASS: activation is visible without host status or device information.'
} finally {
    & $adb shell rm $remote | Out-Null
}
