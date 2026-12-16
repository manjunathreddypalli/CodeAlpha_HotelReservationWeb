$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

if (-not $env:JAVA_HOME -or -not (Test-Path "$env:JAVA_HOME\bin\java.exe")) {
    $jdkCandidate = Get-ChildItem "C:\Program Files\Java" -Directory -ErrorAction SilentlyContinue |
        Where-Object { Test-Path "$($_.FullName)\bin\javac.exe" } |
        Sort-Object Name -Descending |
        Select-Object -First 1
    if ($jdkCandidate) {
        $env:JAVA_HOME = $jdkCandidate.FullName
        Write-Host "Auto-detected JAVA_HOME=$($env:JAVA_HOME)"
    }
}

Write-Host "Starting HotelReservationWeb at http://localhost:8081 ..."
.\mvnw.cmd spring-boot:run
