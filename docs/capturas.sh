#!/bin/sh
# Vuelve a generar las capturas de la documentación (docs/img/*.png y docs/img/partida.gif).
# Necesita escritorio (o Xvfb: xvfb-run -a docs/capturas.sh), pero no enseña ninguna ventana.
set -e
cd "$(dirname "$0")/.."
./mvnw -q -B test-compile dependency:build-classpath -Dmdep.outputFile=target/classpath.txt
java -cp "target/test-classes:target/classes:$(cat target/classpath.txt)" \
    es.uclm.go.docs.CapturasDocumentacion docs/img
