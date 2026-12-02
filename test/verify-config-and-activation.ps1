$ErrorActionPreference = 'Stop'

# Regression test: config save chain + activation status truthfulness
# Locks down two defect classes:
#   1) settings toggles changed but never persisted (feature appears broken)
#   2) module shows "activated" while it is not actually loaded

$root = Split-Path -Parent $PSScriptRoot

function Read-Source($relative) {
    $path = Join-Path $root $relative
    if (-not (Test-Path $path)) {
        throw "missing file: $relative"
    }
    return Get-Content -Raw $path
}

$config = Read-Source 'app\src\main\java\com\mangi\taotaosign\data\Config.java'
$setting = Read-Source 'app\src\main\java\com\mangi\taotaosign\ui\SettingActivity.java'
$statusMgr = Read-Source 'app\src\main\java\com\mangi\taotaosign\util\StatusManager.kt'
$viewModel = Read-Source 'app\src\main\java\com\mangi\taotaosign\ui\viewmodel\MainViewModel.kt'
$hook = Read-Source 'app\src\main\java\com\mangi\taotaosign\hook\ApplicationHook.kt'

$failures = New-Object System.Collections.Generic.List[string]

function Assert-Contains($source, $fragment, $why) {
    if (-not $source.Contains($fragment)) {
        $script:failures.Add("[$why] missing: $fragment")
    }
}

function Assert-NotContains($source, $fragment, $why) {
    if ($source.Contains($fragment)) {
        $script:failures.Add("[$why] must not exist: $fragment")
    }
}

# ---- 1. config save must collect live UI values first ----
Assert-Contains $config 'public void collectFromModels()' 'collect method exists'
Assert-Contains $config 'INSTANCE.collectFromModels();' 'collect called before save/isModify'

$saveIdx = $config.IndexOf('public static synchronized Boolean save(')
$collectIdx = $config.IndexOf('INSTANCE.collectFromModels();', $saveIdx)
$modifyIdx = $config.IndexOf('if (!force && !isModify(userId))', $saveIdx)
if ($saveIdx -lt 0) { $failures.Add('[save] save method not found') }
elseif ($collectIdx -lt 0) { $failures.Add('[save] no collectFromModels inside save') }
elseif ($modifyIdx -lt 0) { $failures.Add('[save] no isModify check inside save') }
elseif ($collectIdx -gt $modifyIdx) { $failures.Add('[save] collectFromModels must run before isModify') }

# ---- 2. settings screen must persist on leave ----
Assert-Contains $setting 'protected void onPause()' 'settings onPause autosave'
Assert-Contains $setting 'Config.save(this.userId, true)' 'settings force save'

# ---- 3. activation status needs real evidence ----
Assert-Contains $statusMgr 'fun readValidStatus(' 'strict validation entry'
Assert-Contains $statusMgr 'fun isHostProcessAlive(' 'host process liveness check'
Assert-Contains $statusMgr 'val pid: Int' 'status records pid'
Assert-Contains $statusMgr 'moduleVersionCode' 'status records module version'

Assert-NotContains $viewModel 'System.currentTimeMillis() - fileStatus.timestamp < 15 * 60 * 1000L' 'time window alone must not prove activation'
Assert-Contains $viewModel 'StatusManager.readValidStatus(BuildConfig.VERSION_CODE)' 'UI uses strict validation'
Assert-Contains $viewModel 'data object Unknown' 'unknown state exists'
Assert-Contains $viewModel 'ModuleStatus.Unknown' 'unknown state used'

Assert-Contains $hook 'pid = android.os.Process.myPid()' 'hook writes real pid'
Assert-Contains $hook 'moduleVersionCode = BuildConfig.VERSION_CODE' 'hook writes module version'

if ($failures.Count -gt 0) {
    Write-Host 'FAIL: config/activation regression checks failed'
    $failures | ForEach-Object { Write-Host "  - $_" }
    exit 1
}

Write-Host 'PASS: config save chain and activation truthfulness checks passed.'
