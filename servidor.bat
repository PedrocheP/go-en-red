@echo off
rem Arranca el servidor de Go. Con --sin-ventana, sin interfaz.
rem Necesita Java 25 o mas moderno. Antes: mvnw package
cd /d "%~dp0"
java -jar target\go-servidor.jar %*
