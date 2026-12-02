$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

$base = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/model/BaseModel.kt')
$hook = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/hook/ApplicationHook.kt')
$runner = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/task/TaskRunner.kt')
$adapter = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/task/TaskRunnerAdapter.java')
$manual = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/task/customTasks/ManualTask.kt')
$activity = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/ui/ManualTaskActivity.kt')
$mainActivity = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/ui/MainActivity.kt')
$screen = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/ui/screen/ManualTaskScreen.kt')

$checks = @(
    @{ Name = 'global auto switch defaults off'; Text = $base; Pattern = '(?s)autoTasksEnabled.*?BooleanModelField\(\s*"autoTasksEnabled".*?\sfalse\s*,' },
    @{ Name = 'automatic runs honor model enable'; Text = $runner; Pattern = 'task\.isEnable &&' },
    @{ Name = 'scheduled dispatch is globally gated'; Text = $hook; Pattern = 'BaseModel\.autoTasksEnabled\.value' },
    @{ Name = 'manual runs use shared admission state'; Text = "$manual`n$adapter"; Pattern = 'TaskRunState\.tryStart' },
    @{ Name = 'manual admission reports a reason'; Text = $manual; Pattern = 'fun start\(tasks: List<CustomTask>.*String\?' },
    @{ Name = 'rejected manual runs publish failed or cooldown state'; Text = $manual; Pattern = 'return reject\(tasks, "(FAILED|COOLDOWN)"' },
    @{ Name = 'full manual run uses same admission path'; Text = $hook; Pattern = 'ManualTask\.start\(listOf\(CustomTask\.ALL_TASKS\)\)' },
    @{ Name = 'manual admission reports cooldown before accepting'; Text = $manual; Pattern = '(?s)fun start\(tasks: List<CustomTask>.*?cooldownUntil.*?if \(tasks == listOf\(CustomTask\.ALL_TASKS\)\)' },
    @{ Name = 'unknown task is rejected instead of running all'; Text = $hook; Pattern = 'error\("Unknown task: \$targetTask"\)' },
    @{ Name = 'missing manual target is rejected'; Text = $hook; Pattern = 'targetTask\.isNullOrBlank\(\) -> error\("Missing task target"\)' },
    @{ Name = 'alarm dispatch is recognized and master gated'; Text = $hook; Pattern = '(?s)isScheduledAlarm.*?if \(!BaseModel\.autoTasksEnabled\.value\).*?Automatic task scheduling is disabled' },
    @{ Name = 'delayed host-resume dispatch rechecks switches'; Text = $hook; Pattern = '(?s)postDelayed\(\{.*?if \(!BaseModel\.autoTasksEnabled\.value \|\| !BaseModel\.autoRunOnHostStart\.value\).*?return@Runnable.*?TaskRunnerAdapter\(\)\.run' },
    @{ Name = 'home manual trigger names ALL_TASKS explicitly'; Text = $mainActivity; Pattern = 'putExtra\("task", "ALL_TASKS"\)' },
    @{ Name = 'home manual trigger uses one ordered broadcast'; Text = $mainActivity; Pattern = 'sendOrderedBroadcast\(intent' },
    @{ Name = 'host completes asynchronous admission reply'; Text = $hook; Pattern = '(?s)pendingResult\?\.let \{ result ->.*?result\.setResultCode\(.*?result\.setResultData\(.*?result\.finish\(\)' },
    @{ Name = 'UI surfaces host rejection reason'; Text = $activity; Pattern = 'reply\.resultData\.removePrefix\("REJECTED:"\)' },
    @{ Name = 'manual UI refreshes shared task states'; Text = $activity; Pattern = 'TaskRunState|states' },
    @{ Name = 'task screen shows run status'; Text = $screen; Pattern = 'taskStates' },
    @{ Name = 'manual click does not relaunch ready host'; Text = $activity; Pattern = '(?s)if \(!status\.ready\).*?launchHostApp\(\)' }
)

$failed = @()
foreach ($check in $checks) {
    if ($check.Text -notmatch $check.Pattern) { $failed += $check.Name }
}
if ($failed.Count -gt 0) { throw "Task control regression: missing $($failed -join '; ')" }
Write-Host 'PASS: automatic and manual task controls share admission and visible status.'
