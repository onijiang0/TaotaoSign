$ErrorActionPreference = 'Stop'
# Read-only handshake: no task, account change, or reward request is sent.
# Fails if the registered host receiver cannot acknowledge module commands.
$result = adb shell am broadcast -a com.taobao.taobao.taotaosign.status -p com.taobao.taobao
if ($LASTEXITCODE -ne 0) { throw 'ADB broadcast failed' }
if (($result -join "`n") -notmatch 'result=-1') {
    throw 'Host did not acknowledge readiness (expected result=-1). Keep Taobao foreground for this check.'
}
Write-Output 'PASS: host acknowledged readiness without executing a task.'
