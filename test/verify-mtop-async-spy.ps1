$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$hook = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/java/com/mangi/taotaosign/hook/ApplicationHook.kt')
$start = $hook.IndexOf('private fun hookMtopAsyncResponse(')
$end = $hook.IndexOf('private fun hookJumpSpy(', $start)
if ($start -lt 0 -or $end -lt 0) { throw 'Mtop async spy regression: observer helper boundaries not found' }
$observer = $hook.Substring($start, $end - $start)

$checks = @(
    @{ Name = 'hooks Taobao async completion callback'; Pattern = 'hookMtopAsyncResponse\(loader\)'; Text = $hook },
    @{ Name = 'selects the native finish callback signature'; Pattern = 'method\.name == "onFinished" && method\.parameterTypes\.size == 2'; Text = $observer },
    @{ Name = 'validates the callback second parameter'; Pattern = 'method\.parameterTypes\[1\] == Any::class\.java'; Text = $observer },
    @{ Name = 'reads the native finish event response'; Pattern = 'getMtopResponse'; Text = $observer },
    @{ Name = 'logs captured async response'; Pattern = '\[SPY-RESP\]'; Text = $observer },
    @{ Name = 'uses the existing sensitive-api exclusions'; Pattern = '(?s)api\.startsWith\("mtop\.taobao\.log"\).*api\.contains\("behavior\.report"\).*api\.contains\("accs\."\).*api\.lowercase\(\)\.contains\("gettimestamp"\).*return'; Text = $observer },
    @{ Name = 'isolates observer exceptions'; Pattern = 'catch \(_:\s*Throwable\)'; Text = $observer },
    @{ Name = 'does not alter callback arguments or result'; Pattern = 'param\.(args\s*\[|result\s*=)'; Text = $observer; Negate = $true }
)

$failed = @()
foreach ($check in $checks) {
    $matches = $check.Text -match $check.Pattern
    if (($check.Negate -and $matches) -or (-not $check.Negate -and -not $matches)) { $failed += $check.Name }
}

if ($failed.Count -gt 0) {
    throw "Mtop async spy regression: missing $($failed -join '; ')"
}

Write-Host 'PASS: native Mtop async completion responses are observed without changing requests.'
