param([string]$JavaHome = $env:JAVA_HOME, [int]$Port = 8080)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$javaCommand = if ($JavaHome) { Join-Path $JavaHome 'bin/java.exe' } else { 'java' }
$compiler = if ($JavaHome) { Join-Path $JavaHome 'bin/javac.exe' } else { 'javac' }
Push-Location statemachine
try {
    & node build.mjs
    if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed. Node.js 24+ is required.' }
} finally { Pop-Location }
New-Item -ItemType Directory -Force backend/out | Out-Null
$sources = Get-ChildItem backend/src/machine/*.java | ForEach-Object { $_.FullName }
& $compiler -encoding UTF-8 -d backend/out $sources
if ($LASTEXITCODE -ne 0) { throw 'Java compilation failed. JDK 17+ is required.' }
& $javaCommand -cp backend/out machine.Main . $Port
