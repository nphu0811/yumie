# Static production package. Internal tests, docs, SQL and tool files are excluded.
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$stagingPath = Join-Path ([IO.Path]::GetTempPath()) ('yumie-production-' + [guid]::NewGuid().ToString())
$outputPath = Join-Path $projectRoot 'dist'
New-Item -ItemType Directory -Path $stagingPath, $outputPath -Force | Out-Null

$files = @('index.html', 'login.html')
$directories = @('pages', 'css', 'js', 'assets')
foreach ($file in $files) {
  Copy-Item -LiteralPath (Join-Path $projectRoot $file) -Destination $stagingPath
}
foreach ($directory in $directories) {
  Copy-Item -LiteralPath (Join-Path $projectRoot $directory) -Destination $stagingPath -Recurse
}

$forbiddenFiles = Get-ChildItem -LiteralPath $stagingPath -Recurse -File | Where-Object {
  $_.Name -match '^phase[45]-|\.test\.|\.sql$|^AGENTS\.md$|^CODING_STYLE\.md$|^\.env'
}
if ($forbiddenFiles) { throw 'Production package contains internal files. Package was not written.' }

$archivePath = Join-Path $outputPath 'yumie-admin.zip'
Compress-Archive -Path (Join-Path $stagingPath '*') -DestinationPath $archivePath -Force
Write-Output ('Production archive: ' + $archivePath)
Write-Output ('Review staging directory: ' + $stagingPath)
# No recursive delete: retain this isolated staging directory for review.
