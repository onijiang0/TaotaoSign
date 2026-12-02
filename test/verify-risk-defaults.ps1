$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$coin = Get-Content -Raw (Join-Path $root 'app\src\main\java\com\mangi\taotaosign\task\CoinTask.kt')
$d11 = Get-Content -Raw (Join-Path $root 'app\src\main\java\com\mangi\taotaosign\task\D11Task.kt')
$base = Get-Content -Raw (Join-Path $root 'app\src\main\java\com\mangi\taotaosign\model\BaseModel.kt')
$runner = Get-Content -Raw (Join-Path $root 'app\src\main\java\com\mangi\taotaosign\task\TaskRunner.kt')

$checks = @(
    @{ source = $coin; fragment = 'BooleanModelField("coin_fixup", "任务补齐", false)' },
    @{ source = $d11; fragment = 'BooleanModelField("probe_scene", "双11手动多场景探测", false)' },
    @{ source = $base; fragment = 'MultiplyIntegerModelField("checkInterval", "执行间隔(分钟)", 60, 1, 12 * 60, 60000)' },
    @{ source = $runner; fragment = 'for ((idx, task) in sortedTasks.withIndex())' }
)

foreach ($check in $checks) {
    if (-not $check.source.Contains($check.fragment)) {
        throw "Missing safe execution default: $($check.fragment)"
    }
}

Write-Host 'PASS: safe defaults and serial task execution are present.'
