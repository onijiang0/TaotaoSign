param([int]$X = 920, [int]$Y = 1645)
$ErrorActionPreference = 'Stop'
# Integration test: open the manual task page first, with Taobao backgrounded.
# Coordinates must identify the coin Run button on the connected device.
# This deliberately executes the requested coin task once.
function Count-Receipts {
    $lines = adb shell cat /storage/emulated/0/Android/media/com.taobao.taobao/TaotaoSign/log/record.log
    if ($LASTEXITCODE -ne 0) { throw 'Cannot read host log' }
    return @($lines | Select-String -SimpleMatch '(task=COIN_TASK)').Count
}
$before = Count-Receipts
adb shell input tap $X $Y
if ($LASTEXITCODE -ne 0) { throw 'Cannot tap coin Run button' }
$deadline = (Get-Date).AddSeconds(22)
do {
    Start-Sleep -Milliseconds 700
    $count = Count-Receipts
} while ($count -eq $before -and (Get-Date) -lt $deadline)
if ($count -ne ($before + 1)) { throw "Expected exactly one host receipt; observed $($count - $before)" }
Start-Sleep -Seconds 3
if ((Count-Receipts) -ne ($before + 1)) { throw 'Duplicate task receipt after one click' }
Write-Output 'PASS: one UI click reached host exactly once.'
