@echo off
setlocal
cd /d "%~dp0"
set "OUT=%~dpn0.exe"
set "P=KTV13parts\KTV13.part"
for %%i in (00 01 02 03 04 05 06 07 08 09 10 11 12 13) do if not exist "%P%%%i" goto bad
echo Please wait...
copy /b /y "%P%00"+"%P%01"+"%P%02"+"%P%03"+"%P%04"+"%P%05"+"%P%06"+"%P%07"+"%P%08"+"%P%09"+"%P%10"+"%P%11"+"%P%12"+"%P%13" "%OUT%.tmp" >nul || goto bad
certutil -hashfile "%OUT%.tmp" SHA256 | findstr /i "2ab26d9a1f651ad4d7639f56fc51bef8a68dd76f9fde29e25ef43664bf5fd5db" >nul || goto bad
move /y "%OUT%.tmp" "%OUT%" >nul || goto bad
rd /s /q "KTV13parts"
start "" "%OUT%"
(goto) 2>nul & del "%~f0"
exit /b 0
:bad
if exist "%OUT%.tmp" del "%OUT%.tmp"
echo FAILED. Please tell Claude.
pause
exit /b 1
