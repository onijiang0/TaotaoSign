$ErrorActionPreference = 'Stop'

# Regression test: D11 cumulative milestone awards (10 / 20 / 50 tiers)
# Locks down the real defects found in the previous implementation:
#   1) claiming used a stale pre-execution model snapshot
#   2) tiers were claimed in subList order, not by threshold ascending
#   3) no read-only verification pass after claiming

$root = Split-Path -Parent $PSScriptRoot
$d11 = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/task/D11Task.kt')
$failures = New-Object System.Collections.Generic.List[string]

function Assert-Contains($source, $fragment, $why) {
    if (-not $source.Contains($fragment)) {
        $script:failures.Add("[$why] missing: $fragment")
    }
}

# ---- 1. must refresh scene model before claiming ----
Assert-Contains $d11 'private fun refreshSceneModel(' 'refresh helper exists'
Assert-Contains $d11 'val latest = refreshSceneModel(sceneId) ?: model' 'claim uses refreshed model, falls back safely'

# ---- 2. tier model exists at class level (not a local data class) ----
Assert-Contains $d11 'private data class Tier(' 'Tier data class at class level'
Assert-Contains $d11 'val threshold: Int' 'tier carries threshold'

# ---- 3. tiers sorted ascending by threshold (low tier first) ----
Assert-Contains $d11 'tiers.sortedWith(compareBy(' 'tiers sorted'
Assert-Contains $d11 'it.threshold.takeIf { t -> t > 0 } ?: Int.MAX_VALUE' 'unknown threshold sorts last'

# ---- 4. threshold-based reach check ----
Assert-Contains $d11 'val doneCount = itemProg?.optInt("times", times) ?: times' 'uses server task count'
Assert-Contains $d11 'tier.threshold > 0 && doneCount >= tier.threshold' 'reach by count'

# ---- 5. never award before reaching ----
Assert-Contains $d11 'if (!reached) {' 'skips unreached tiers'

# ---- 6. read-only verification pass ----
# Use unicode escapes so the check is independent of script file encoding.
$kwVerify = [string]([char]0x53EA) + [string]([char]0x8BFB) + [string]([char]0x515C) + [string]([char]0x5E95)  # read-only fallback
Assert-Contains $d11 $kwVerify 'read-only fallback comment present'
Assert-Contains $d11 'val verifyModel = refreshSceneModel(sceneId)' 'verification re-fetches model'

$kwPending = [string]([char]0x5DF2) + [string]([char]0x8FBE) + [string]([char]0x6807) + [string]([char]0x4F46) + [string]([char]0x4ECD) + [string]([char]0x672A) + [string]([char]0x9886) + [string]([char]0x53D6)
if (-not $d11.Contains($kwPending)) {
    $failures.Add("[verify] missing reached-but-unclaimed warning; probe=[$kwPending] len=$($d11.Length)")
}

# ---- 7. task_not_complete must NOT be marked done today (retryable) ----
$kwNotComplete = [string]([char]0x670D) + [string]([char]0x52A1) + [string]([char]0x7AEF) + [string]([char]0x4ECD) + [string]([char]0x5224) + [string]([char]0x672A) + [string]([char]0x8FBE) + [string]([char]0x6807)
$notCompleteIdx = $d11.IndexOf($kwNotComplete)
if ($notCompleteIdx -lt 0) {
    $failures.Add('[retry] task_not_complete branch not found')
} else {
    $start = [Math]::Max(0, $notCompleteIdx - 320)
    $branch = $d11.Substring($start, $notCompleteIdx - $start)
    if ($branch.Contains('Status.setFlagToday(tier.key)')) {
        $failures.Add('[retry] task_not_complete must not set today flag (server count may land late)')
    }
}

# ---- 8. claimSceneAwards must be suspend (uses delay between tiers) ----
Assert-Contains $d11 'private suspend fun claimSceneAwards(' 'claimSceneAwards is suspend'

if ($failures.Count -gt 0) {
    Write-Host 'FAIL: D11 cumulative award regression checks failed'
    $failures | ForEach-Object { Write-Host "  - $_" }
    exit 1
}

Write-Host 'PASS: D11 cumulative milestone awards use fresh counts, ascending tiers and read-only verification.'
