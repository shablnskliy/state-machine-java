$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot 'frontend')
try {
    & npm.cmd ci --no-audit --no-fund
    if ($LASTEXITCODE -ne 0) { throw 'Frontend dependency installation failed.' }
    & npm.cmd run build
    if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed.' }
} finally { Pop-Location }
$staticPath = Join-Path $PSScriptRoot 'src\main\resources\static'
New-Item -ItemType Directory -Force -Path $staticPath | Out-Null
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'frontend\index.html'), (Join-Path $PSScriptRoot 'frontend\styles.css') -Destination $staticPath -Force
foreach ($folder in @('src', 'examples', 'docs')) {
    $target = Join-Path $staticPath $folder
    New-Item -ItemType Directory -Force -Path $target | Out-Null
    $source = if ($folder -eq 'src') { 'frontend\dist\src\*.js' } else { "frontend\$folder\*" }
    Copy-Item -Path (Join-Path $PSScriptRoot $source) -Destination $target -Force
}
Write-Host 'Frontend copied to Java application resources.'
