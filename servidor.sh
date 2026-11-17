#!/bin/sh
# Arranca el servidor de Go. Con --sin-ventana, sin interfaz (para un servidor).
# Necesita Java 25 o más moderno. Antes: ./mvnw package (crea target/go-servidor.jar).
cd "$(dirname "$0")"
exec java -jar target/go-servidor.jar "$@"
