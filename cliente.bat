@echo off
rem Arranca el cliente de Go. Necesita Java 25 o mas moderno.
rem Antes: mvnw package
cd /d "%~dp0"
start "" javaw -jar target\go-cliente.jar %*
