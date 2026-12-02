$root = Split-Path -Parent $PSScriptRoot
$hook = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/hook/ApplicationHook.kt')
$model = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/model/BaseModel.kt')
foreach ($needle in @('"定时执行点: $timeStr"', '"定时唤醒: $timeStr"', '"轮询任务"', '"每日0点任务"')) {
    if ($hook.Contains($needle)) { throw "Legacy schedule remains: $needle" }
}
foreach ($field in @('execAtTimeList', 'wakenAtTimeList', 'enableTimerSchedule', 'checkInterval', 'manualTriggerAutoSchedule')) {
    if ($model.Contains("modelFields.addField($field)")) { throw "Legacy setting remains: $field" }
}
Write-Output 'PASS: legacy time points, wakeups and polling are removed from scheduling and settings.'
