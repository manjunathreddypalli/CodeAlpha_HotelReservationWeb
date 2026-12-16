@echo off
setlocal
cd /d "%~dp0"

if not defined JAVA_HOME (
    for /d %%D in ("C:\Program Files\Java\jdk*") do (
        if exist "%%D\bin\javac.exe" set "JAVA_HOME=%%D"
    )
)

if defined JAVA_HOME (
    echo Using JAVA_HOME=%JAVA_HOME%
)

echo Starting HotelReservationWeb at http://localhost:8081 ...
call mvnw.cmd spring-boot:run
endlocal
