@echo off
rem US-03 CRUD API - run the service-layer test suite against a live database.
if not exist lib\mysql-connector-j.jar (
    echo ERROR: lib\mysql-connector-j.jar not found. See run.bat for the download link.
    pause
    exit /b 1
)
if not exist out mkdir out
javac -d out -cp "lib\mysql-connector-j.jar" src\main\java\*.java
if errorlevel 1 (
    echo Compilation failed.
    pause
    exit /b 1
)
java -cp "out;lib\mysql-connector-j.jar" RunCrudTests
pause
