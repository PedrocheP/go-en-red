#!/bin/sh
# Arranca el cliente de Go. Necesita Java 25 o más moderno.
# Antes: ./mvnw package (crea target/go-cliente.jar).
cd "$(dirname "$0")"
exec java -jar target/go-cliente.jar "$@"
