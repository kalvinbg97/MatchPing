@echo off
setlocal
cd /d "%~dp0"
chcp 65001 >nul
title Construyendo el instalador de MatchPing

echo.
echo  ==============================================
echo    MatchPing - construir el instalador
echo  ==============================================
echo.

rem ---------- 1. Python (solo para construir; el instalador final no lo necesita) ----------
set "PY=python"
where python >nul 2>nul || set "PY=py"
%PY% --version >nul 2>nul
if errorlevel 1 (
    echo  [X] No encuentro Python. Instalalo desde https://www.python.org/downloads/
    echo      y marca la casilla "Add python.exe to PATH".
    goto fallo
)

echo  [1/4] Preparando un entorno limpio (solo la primera vez tarda unos minutos)...
if not exist ".venv_build\Scripts\python.exe" (
    %PY% -m venv .venv_build
    if errorlevel 1 goto fallo
)
set "VPY=.venv_build\Scripts\python.exe"
set "PIPOPT=--quiet --timeout 60 --retries 10"
"%VPY%" -m pip install %PIPOPT% --upgrade pip
"%VPY%" -m pip install %PIPOPT% -r requirements.txt pyinstaller
if errorlevel 1 (
    echo        La conexion fallo. Reintentando la descarga...
    "%VPY%" -m pip install %PIPOPT% -r requirements.txt pyinstaller
    if errorlevel 1 goto fallo
)

rem ---------- 2. MatchPing.exe ----------
echo  [2/4] Creando MatchPing.exe...
"%VPY%" -m PyInstaller --noconfirm --clean --log-level WARN --windowed --name MatchPing ^
    --icon icono.ico --version-file version_info.txt --hidden-import pystray._win32 ^
    --add-data "icono.ico;." --add-data "recursos;recursos" matchping.py
if errorlevel 1 goto fallo
if not exist "dist\MatchPing\MatchPing.exe" goto fallo

rem ---------- 3. Inno Setup ----------
echo  [3/4] Buscando Inno Setup...
call :buscar_iscc
if not defined ISCC (
    echo        No esta instalado. Lo instalo con winget...
    winget install --id JRSoftware.InnoSetup -e --silent --accept-source-agreements --accept-package-agreements
    call :buscar_iscc
)
if not defined ISCC (
    echo  [X] No pude instalar Inno Setup automaticamente.
    echo      Descargalo de https://jrsoftware.org/isdl.php , instalalo y vuelve a abrir este archivo.
    goto fallo
)

rem ---------- 4. Instalador ----------
echo  [4/4] Creando el instalador...
"%ISCC%" /Q instalador.iss
if errorlevel 1 (
    echo        Reintentando sin modo oscuro...
    "%ISCC%" /Q /DSIN_OSCURO instalador.iss
    if errorlevel 1 goto fallo
)

echo.
echo  [OK] Listo: salida\MatchPing-Setup-1.2.0.exe
echo.
start "" explorer "salida"
pause
exit /b 0

:buscar_iscc
set "ISCC="
for %%P in ("%ProgramFiles(x86)%\Inno Setup 6\ISCC.exe" "%ProgramFiles%\Inno Setup 6\ISCC.exe" "%LOCALAPPDATA%\Programs\Inno Setup 6\ISCC.exe") do (
    if exist %%P set "ISCC=%%~P"
)
exit /b 0

:fallo
echo.
echo  [X] Algo fallo. Copia el texto de esta ventana y pegalo en el chat.
pause
exit /b 1
