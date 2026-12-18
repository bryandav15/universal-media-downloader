@echo off
title NexusDL - Universal Video Downloader
echo ========================================================
echo   NexusDL - Spring Boot + yt-dlp Video Downloader
echo ========================================================
echo.
echo Iniciando el servidor Spring Boot en el puerto 8080...
echo Abriendo tu navegador en http://localhost:8080 ...
echo.

start "" "http://localhost:8080"
java -jar "%~dp0target\universal-media-downloader-1.0.0.jar"
pause
