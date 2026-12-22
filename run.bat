@echo off
rem ------------------------------------------------------------------
rem  US-03 CRUD API - compile and start
rem  1. Start MySQL (XAMPP) and apply database\01_schema.sql + 02_seed.sql
rem  2. Put mysql-connector-j.jar in the lib\ folder
rem  3. Optional: adjust config\db.properties if your credentials differ
rem ------------------------------------------------------------------
if not exist lib\mysql-connector-j.jar (
    echo ERROR: lib\mysql-connector-j.jar not found.
    echo Download mysql-connector-j.jar from https://repo1.maven.org/maven2/com/mysql/mysql-connector-j/
    echo and place it in the lib\ folder, then run this script again.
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
java -cp "out;lib\mysql-connector-j.jar" CrudApiServer %*
pause
