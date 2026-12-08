$ErrorActionPreference = 'Stop'
$javaBin = $null
if ($env:JAVA_HOME) {
    $candidate = Join-Path $env:JAVA_HOME 'bin\java.exe'
    if (Test-Path -LiteralPath $candidate) { $javaBin = $candidate }
}
if (-not $javaBin) {
    foreach ($vendor in @('Java', 'Eclipse Adoptium', 'Microsoft')) {
        $location = Join-Path $env:ProgramFiles $vendor
        if (Test-Path -LiteralPath $location) {
            $candidate = Get-ChildItem -LiteralPath $location -Directory |
                Where-Object { $_.Name -match 'jdk[-_]?2[1-9]' } |
                Sort-Object Name -Descending |
                ForEach-Object { Join-Path $_.FullName 'bin\java.exe' } |
                Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
            if ($candidate) { $javaBin = $candidate; break }
        }
    }
}
if (-not $javaBin) { $javaBin = 'java' }
Write-Host 'State Machine: http://127.0.0.1:3000 (stop: Ctrl+C)'
& $javaBin -jar (Join-Path $PSScriptRoot 'state-machine.jar')
exit $LASTEXITCODE
