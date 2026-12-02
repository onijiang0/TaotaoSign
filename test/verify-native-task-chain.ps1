$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$taskRunner = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/task/TaskRunner.kt')
$farm = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/task/FarmTask.kt')
$coin = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/task/CoinTask.kt')
$d11 = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/task/D11Task.kt')
$manual = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/task/customTasks/ManualTask.kt')

$checks = @(
    @{ Name = 'runner waits for a learned ASAC'; Text = $taskRunner; Pattern = 'AsacManager.latestAsac.isBlank()' },
    @{ Name = 'farm browse performs queryItem'; Text = $farm; Pattern = 'val qItemResp = RequestManager.requestString("mtop.taobao.pentaprism.scene.queryItem"' },
    @{ Name = 'farm browse refreshes taskParams'; Text = $farm; Pattern = 'currentParams = mergeTaskParams(currentParams, qItemParams)' },
    @{ Name = 'farm supports array queryItem model'; Text = $farm; Pattern = 'queryItemModel(qItemData, did)' },
    @{ Name = 'farm stops on source-rejected queryItem'; Text = $farm; Pattern = 'qItemResp.contains("REQUEST_SOURCE_REJECT", ignoreCase = true)' },
    @{ Name = 'farm verifies heartbeat before trigger'; Text = $farm; Pattern = 'if (!heartbeatOk)' },
    @{ Name = 'farm trigger forwards awardIndex'; Text = $farm; Pattern = 'put("awardIndex", currentParams.optString("awardIndex", "1"))' },
    @{ Name = 'farm trigger forwards samplingRate'; Text = $farm; Pattern = 'put("samplingRate", currentParams.optString("samplingRate", "10"))' },
    @{ Name = 'farm trigger carries ASAC'; Text = $farm; Pattern = 'put("asac", AsacManager.latestAsac)' },
    @{ Name = 'coin refreshes taskParams'; Text = $coin; Pattern = 'currentParams = mergeTaskParams(currentParams, qItemParams)' },
    @{ Name = 'coin supports array queryItem model'; Text = $coin; Pattern = 'queryItemModel(qItemData, deliveryId)' },
    @{ Name = 'coin stops on source-rejected queryItem'; Text = $coin; Pattern = 'qItemResp.contains("REQUEST_SOURCE_REJECT", ignoreCase = true)' },
    @{ Name = 'coin trigger forwards refreshed awardIndex'; Text = $coin; Pattern = 'put("awardIndex", currentParams.optString("awardIndex", "1"))' },
    @{ Name = 'coin trigger forwards refreshed samplingRate'; Text = $coin; Pattern = 'put("samplingRate", currentParams.optString("samplingRate", "10000"))' },
    @{ Name = 'D11 refreshes taskParams'; Text = $d11; Pattern = 'currentParams = mergeTaskParams(currentParams, qItemParams)' },
    @{ Name = 'D11 supports array queryItem model'; Text = $d11; Pattern = 'queryItemModel(qItemData, did)' },
    @{ Name = 'D11 trigger forwards refreshed awardIndex'; Text = $d11; Pattern = 'put("awardIndex", currentParams.optString("awardIndex", "1"))' },
    @{ Name = 'D11 trigger forwards refreshed samplingRate'; Text = $d11; Pattern = 'put("samplingRate", currentParams.optString("samplingRate", "10000"))' },
    @{ Name = 'coin tells users to verify actual credit'; Text = $coin; Pattern = 'ACTUAL_CREDIT_NOTICE' },
    @{ Name = 'D11 tells users to verify actual credit'; Text = $d11; Pattern = 'ACTUAL_CREDIT_NOTICE' },
    @{ Name = 'farm tells users to verify actual credit'; Text = $farm; Pattern = 'ACTUAL_CREDIT_NOTICE' },
    @{ Name = 'manual tasks call shared session validation'; Text = $manual; Pattern = 'CoroutineTaskRunner.sessionRejection()' },
    @{ Name = 'shared session validation requires ASAC'; Text = $taskRunner; Pattern = 'if (AsacManager.latestAsac.isBlank()) return "Taobao activity credential ASAC is missing' },
    # Two-phase trigger: reportClick -> queryItem -> trigger(start) -> heartbeat -> trigger(settle).
    # Missing the start trigger makes the server credit only the minimum unit (observed as +1).
    @{ Name = 'coin sends trigger(start) before heartbeat'; Text = $coin; Pattern = 'val startTrig = JSONObject().apply {' },
    @{ Name = 'coin refreshes credentials from trigger(start)'; Text = $coin; Pattern = 'val sParams = sModel?.optJSONObject("taskParams")' },
    @{ Name = 'farm sends trigger(start) before heartbeat'; Text = $farm; Pattern = 'val startTrig = JSONObject().apply {' },
    @{ Name = 'farm refreshes credentials from trigger(start)'; Text = $farm; Pattern = 'val sParams = sModel?.optJSONObject("taskParams")' },
    @{ Name = 'D11 sends trigger(start) before stay'; Text = $d11; Pattern = 'val startTrigReq = JSONObject().apply {' },
    @{ Name = 'D11 refreshes credentials from trigger(start)'; Text = $d11; Pattern = 'val sParams = sModel?.optJSONObject("taskParams")' }
)

$failed = @()
foreach ($check in $checks) {
    if (-not $check.Text.Contains($check.Pattern)) {
        $failed += $check.Name
    }
}

if ($failed.Count -gt 0) {
    throw "Native task-chain regression: missing $($failed -join '; ')"
}

if ($farm.Contains('put("awardIndex", "1")')) {
    throw 'Native task-chain regression: farm still hard-codes awardIndex instead of forwarding taskParams.'
}

if ([regex]::Matches($taskRunner, 'AsacManager\.latestAsac\.isBlank\(\)').Count -lt 2) {
    throw 'Native task-chain regression: ASAC is not rechecked before each task category.'
}

$misleadingRewardClaims = @(
    @{ Name = 'coin'; Text = $coin; Patterns = @('入账确认', '领取成功: +', '?: when (awardIdx)') },
    @{ Name = 'D11'; Text = $d11; Patterns = @('入账确认', '?: subItem.optJSONArray("rewards")', 'sessionEnergyGained') },
    @{ Name = 'farm'; Text = $farm; Patterns = @('获得 $fuqi') }
)
foreach ($group in $misleadingRewardClaims) {
    foreach ($pattern in $group.Patterns) {
        if ($group.Text.Contains($pattern)) {
            throw "Native task-chain regression: $($group.Name) still treats configured/display rewards as actual credit ('$pattern')."
        }
    }
}

Write-Host 'PASS: farm, coin and D11 preserve the native task credential chain.'
