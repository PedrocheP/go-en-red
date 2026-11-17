#!/bin/sh
# Vuelve a generar las capturas de la documentación (docs/img/*.png y docs/img/partida.gif).
# Necesita escritorio (o Xvfb: xvfb-run -a docs/capturas.sh), pero no enseña ninguna ventana.
set -e
cd "$(dirname "$0")/.."
# Las capturas son tests del cliente (que puede usar el servidor en sus tests): su classpath de test
./mvnw -q -B test-compile dependency:build-classpath -pl go-cliente -am -Dmdep.outputFile=target/classpath.txt
java -cp "go-cliente/target/test-classes:go-cliente/target/classes:$(cat go-cliente/target/classpath.txt)" \
    es.uclm.go.docs.CapturasDocumentacion docs/img
