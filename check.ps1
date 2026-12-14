param([string]$JavaHome = $env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$javaCommand = if ($JavaHome) { Join-Path $JavaHome 'bin/java.exe' } else { 'java' }
$compiler = if ($JavaHome) { Join-Path $JavaHome 'bin/javac.exe' } else { 'javac' }
New-Item -ItemType Directory -Force backend/test-out | Out-Null
$sources = Get-ChildItem backend/src/machine/*.java,backend/test/machine/*.java | ForEach-Object { $_.FullName }
& $compiler -encoding UTF-8 -d backend/test-out $sources
if ($LASTEXITCODE -ne 0) { throw 'Compilation failed.' }
& $javaCommand -cp backend/test-out machine.MachineTest
if ($LASTEXITCODE -ne 0) { throw 'Tests failed.' }
