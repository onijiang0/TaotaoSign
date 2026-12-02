$ErrorActionPreference = 'Stop'

# Regression test: parallel lane scheduling
# Verifies the parallel-lane feature has a complete, real call chain:
#   setting -> lane parsing -> per-lane serial execution -> concurrent lanes

$root = Split-Path -Parent $PSScriptRoot
$runner = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/task/TaskRunner.kt')
$base = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/model/BaseModel.kt')

$failures = New-Object System.Collections.Generic.List[string]

function Assert-Contains($source, $fragment, $why) {
    if (-not $source.Contains($fragment)) {
        $script:failures.Add("[$why] missing: $fragment")
    }
}

# ---- settings exist and default to OFF (serial stays the safe default) ----
Assert-Contains $base 'val enableParallelScheduling: BooleanModelField' 'parallel switch declared'
Assert-Contains $base '"enableParallelScheduling",' 'parallel switch key'
Assert-Contains $base 'val parallelLanes: StringModelField' 'lane config declared'

if (-not ($base -match 'BooleanModelField\(\s*"enableParallelScheduling",\s*"[^"]*",\s*false')) {
    $failures.Add('[default] enableParallelScheduling must default to false')
}

# ---- the switch is actually consumed ----
Assert-Contains $runner 'BaseModel.enableParallelScheduling.value' 'switch is read'
Assert-Contains $runner 'BaseModel.parallelLanes.value' 'lane config is read'
Assert-Contains $runner 'private fun splitIntoParallelLanes(' 'lane parser exists'
Assert-Contains $runner 'private suspend fun runLane(' 'per-lane serial runner exists'

# ---- lanes run concurrently but stay serial inside ----
Assert-Contains $runner 'async {' 'lanes launched concurrently'
Assert-Contains $runner 'awaitAll()' 'all lanes awaited'

# runLane must iterate tasks sequentially (a for loop), never launch them
$laneIdx = $runner.IndexOf('private suspend fun runLane(')
if ($laneIdx -lt 0) {
    $failures.Add('[lane] runLane not found')
} else {
    $laneBody = $runner.Substring($laneIdx, [Math]::Min(1200, $runner.Length - $laneIdx))
    if (-not $laneBody.Contains('for ((idx, task) in laneTasks.withIndex())')) {
        $failures.Add('[lane] tasks inside a lane must run serially via for-loop')
    }
    if ($laneBody.Contains('async {')) {
        $failures.Add('[lane] tasks inside a lane must not be launched concurrently')
    }
}

# ---- every board keyword is mapped, unmapped boards fall into overflow ----
# Use unicode escapes so the check is independent of script file encoding.
$kwFarm = [string]([char]0x519C) + [string]([char]0x573A)
$kwD11 = [string]([char]0x53CC) + '11'
$kwCoin = [string]([char]0x91D1) + [string]([char]0x5E01)
$kwOther = [string]([char]0x5176) + [string]([char]0x4ED6)

Assert-Contains $runner $kwFarm 'lane keyword farm handled'
Assert-Contains $runner $kwD11 'lane keyword d11 handled'
Assert-Contains $runner $kwCoin 'lane keyword coin handled'
Assert-Contains $runner $kwOther 'lane keyword other handled'
Assert-Contains $runner 'overflow' 'unmatched boards collected instead of dropped'

# ---- serial path must still exist as the default ----
Assert-Contains $runner 'for ((idx, task) in sortedTasks.withIndex())' 'serial default path retained'

if ($failures.Count -gt 0) {
    Write-Host 'FAIL: parallel lane regression checks failed'
    $failures | ForEach-Object { Write-Host "  - $_" }
    exit 1
}

Write-Host 'PASS: parallel lane scheduling has a complete call chain.'
