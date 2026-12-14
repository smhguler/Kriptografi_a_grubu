@echo off
rem calistir.ps1'i yalnizca bu calistirma icin izin vererek baslatir.
rem Sistemin PowerShell betik politikasini degistirmez.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0calistir.ps1"
