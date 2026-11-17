#!/usr/bin/env bash
# Una vuelta del bucle de mejora (como AlphaGo Zero):
#   1. la red actual juega contra sí misma con PUCT (GeneradorPartidas con red)
#   2. se reentrena con esas partidas y las anteriores
#   3. torneo: la red nueva contra la actual; solo se queda si gana más del 55 %
#
#   ./bucle.sh vuelta lotes visitas      (desde ia-entrenamiento/, con go-core compilado)
# Ejemplo: ./bucle.sh 1 100 200
set -euo pipefail
cd "$(dirname "$0")"
VUELTA=$1; LOTES=${2:-100}; VISITAS=${3:-200}
JAVA=$(cd .. && mise which java)
CP=../go-core/target/classes
ACTUAL=modelos/actual.bin
mkdir -p modelos datos

echo "== Vuelta $VUELTA: partidas de la red actual contra sí misma =="
"$JAVA" -cp "$CP" es.uclm.go.common.ia.GeneradorPartidas "datos/vuelta$VUELTA" "$LOTES" 20 "$VISITAS" 11 "$ACTUAL"

echo "== Reentrenar con los datos de Difícil y de todas las vueltas =="
uv run python entrenar.py --datos datos/dificil datos/vuelta* --desde modelos/actual.pt \
    --salida "modelos/vuelta$VUELTA.pt" --epocas 3 --lr 5e-4
uv run python exportar.py "modelos/vuelta$VUELTA.pt" "modelos/vuelta$VUELTA.bin"

echo "== Torneo: nueva contra actual =="
"$JAVA" -cp "$CP" es.uclm.go.common.ia.Torneo 100 500 11 "modelos/torneo-vuelta$VUELTA.md" \
    "red:$ACTUAL" "red:modelos/vuelta$VUELTA.bin"
