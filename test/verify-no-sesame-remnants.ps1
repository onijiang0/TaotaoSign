$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$sourceRoots = @(
    (Join-Path $root 'app/src/main/java'),
    (Join-Path $root 'app/src/main/res'),
    (Join-Path $root 'app/src/main/resources')
)
$legacyPatterns = @(
    'OpenForestLog',
    'getForestLogFile',
    'forest.log',
    'antForest',
    'antFarm',
    'ANTFARM',
    'FOREST_LOGGER',
    'forest_configuration',
    'receive_forest_task_award',
    'forest.svg',
    'Alipay',
    'alipay.xxx.xxx',
    'com.eg.android.AlipayGphone'
)

$hits = @()
foreach ($pattern in $legacyPatterns) {
    $match = & rg -n -F --glob '!build/**' -- $pattern $sourceRoots 2>$null
    if ($LASTEXITCODE -eq 0) {
        $hits += "$pattern => $($match -join ' | ')"
    } elseif ($LASTEXITCODE -gt 1) {
        throw "rg failed while checking '$pattern'"
    }
}

if ($hits.Count -gt 0) {
    throw "Legacy sesame/Alipay remnants remain: $($hits -join '; ')"
}

$scopeFile = Join-Path $root 'app/src/main/resources/META-INF/xposed/scope.list'
$scope = Get-Content -Raw -Encoding UTF8 $scopeFile
if ($scope.Trim() -ne 'com.taobao.taobao') {
    throw "Xposed scope must target com.taobao.taobao, found '$($scope.Trim())'"
}

$manifest = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'app/src/main/AndroidManifest.xml')
if ($manifest -notmatch '(?s)android:name="\.ui\.ManualTaskActivity"\s+android:exported="false"') {
    throw 'ManualTaskActivity must not be externally exported.'
}

Write-Host 'PASS: no obsolete sesame-project identifiers remain in packaged sources.'
