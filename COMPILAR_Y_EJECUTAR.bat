@echo off
title Compilar CastilloVentas v2.1
cd /d "%~dp0"
javac -encoding UTF-8 CastilloVentas.java
if errorlevel 1 (
    echo.
    echo No se pudo compilar. Revisa que Java JDK este instalado y los mensajes de arriba.
    pause
    exit /b 1
)
start javaw CastilloVentas
exit
