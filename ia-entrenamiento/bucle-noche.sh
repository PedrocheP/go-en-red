#!/usr/bin/env bash
# Bucle de mejora para dejarlo trabajando por la noche: encadena vueltas (como bucle.sh) hasta una
# hora límite y se para solo. Se puede cortar en cualquier momento: la noche siguiente sigue donde
# lo dejó (cada fase de cada vuelta deja su fichero y no se repite).
#
#   ./bucle-noche.sh [hora-límite=08:00] [lotes=50] [visitas=200]
#
# Lanzarlo para que siga aunque se cierre la terminal (desde ia-entrenamiento/, con go-core compilado):
#   nohup ./bucle-noche.sh 08:00 > /dev/null 2>&1 &
#
# Qué hace en cada vuelta N (cada fase se salta si ya está hecha):
#   1. autojuego: la red actual (modelos/actual.bin) contra sí misma → datos/vueltaN
#      (al llegar la hora se corta; solo se pierden los lotes que estaban a medias)
#   2. reentreno con todos los datos → modelos/vueltaN.pt y .bin
#   3. torneo nueva contra actual (100 partidas, 500 ms) → modelos/torneo-vueltaN.md
#   4. si la nueva gana más del 55 %, pasa a ser la actual y se mide contra Difícil
#      (40 partidas, 1 s) → modelos/progreso-vueltaN.md
# Resumen de cada vuelta en modelos/registro.md; detalle en modelos/noche-AAAA-MM-DD.log.
# Para pararlo: crear el fichero modelos/PARAR (acaba la fase en curso) o «pkill -f bucle-noche».
#
# No toca el juego ni el repositorio: la red nueva se pasa a mano a go-core (ver README.md).
set -euo pipefail
cd "$(dirname "$0")"

LIMITE=${1:-08:00}; LOTES=${2:-50}; VISITAS=${3:-200}
UMBRAL=55
mkdir -p modelos datos

# Impedir que el portátil se suspenda (también con la tapa cerrada) mientras trabaja
if [ -z "${BUCLE_INHIBIDO:-}" ] && command -v systemd-inhibit > /dev/null; then
    exec env BUCLE_INHIBIDO=1 systemd-inhibit --what=sleep:idle:handle-lid-switch --mode=block \
        --who="Go en red" --why="Bucle de mejora de la IA (noche)" "$0" "$@"
fi

FIN=$(date -d "$LIMITE" +%s)
[ "$FIN" -gt "$(date +%s)" ] || FIN=$(date -d "tomorrow $LIMITE" +%s)
LOG="modelos/noche-$(date +%F).log"
exec >> "$LOG" 2>&1
rm -f modelos/PARAR

# Copia propia del programa: así se puede recompilar el proyecto mientras esto sigue
JAVA=$(cd .. && mise which java)
rm -rf programa && mkdir -p programa && cp -r ../go-core/target/classes programa/classes
CP=programa/classes

decir() { echo "[$(date '+%F %H:%M')] $*"; }
hay_tiempo() { [ "$(date +%s)" -lt "$FIN" ] && [ ! -e modelos/PARAR ]; }
victorias() { grep "^| $2 " "$1" | head -1 | awk -F'|' '{print $5}' | awk '{print $1}'; }
lotes_hechos() { find "datos/vuelta$1" -name 'lote-*.bin' 2> /dev/null | wc -l || true; }

if [ ! -f modelos/actual.pt ] || [ ! -f modelos/actual.bin ]; then
    decir "Falta modelos/actual.pt o actual.bin (ver README.md, apartado 4)"; exit 1
fi
[ -f modelos/registro.md ] || printf '%s\n\n%s\n%s\n' "# Registro del bucle de mejora" \
    "| Vuelta | Terminada | Nueva contra actual | ¿Se queda? | Contra Difícil (40 partidas, 1 s) |" \
    "|---|---|---|---|---|" > modelos/registro.md

decir "Empieza la noche: hasta $(date -d "@$FIN" '+%F %H:%M'), $LOTES lotes y $VISITAS visitas por vuelta"

# Vuelta por la que seguir: la última empezada, o la siguiente si ya acabó
VUELTA=1
for d in datos/vuelta*; do
    [ -d "$d" ] || continue
    n=${d#datos/vuelta}; [ "$n" -ge "$VUELTA" ] && VUELTA=$n
done
[ -f "modelos/decision-vuelta$VUELTA.txt" ] && VUELTA=$((VUELTA + 1))

while hay_tiempo; do
    decir "== Vuelta $VUELTA =="
    # 1. Autojuego, cortándolo al llegar la hora
    hechos=$(lotes_hechos "$VUELTA")
    if [ "$hechos" -lt "$LOTES" ]; then
        decir "Autojuego ($hechos de $LOTES lotes hechos)"
        "$JAVA" -cp "$CP" es.uclm.go.common.ia.GeneradorPartidas "datos/vuelta$VUELTA" "$LOTES" 20 \
            "$VISITAS" 11 modelos/actual.bin &
        GEN=$!
        while kill -0 "$GEN" 2> /dev/null; do
            if ! hay_tiempo; then decir "Es la hora: corto el autojuego"; kill "$GEN" 2> /dev/null || true; fi
            sleep 30
        done
        wait "$GEN" || true
        hechos=$(lotes_hechos "$VUELTA")
        [ "$hechos" -ge "$LOTES" ] || break
    fi
    hay_tiempo || break

    # 2. Reentreno
    if [ ! -f "modelos/vuelta$VUELTA.bin" ]; then
        decir "Reentreno"
        uv run python entrenar.py --datos datos/dificil datos/vuelta* --desde modelos/actual.pt \
            --salida "modelos/vuelta$VUELTA.pt" --epocas 3 --lr 5e-4
        uv run python exportar.py "modelos/vuelta$VUELTA.pt" "modelos/vuelta$VUELTA.tmp.bin"
        mv "modelos/vuelta$VUELTA.tmp.bin" "modelos/vuelta$VUELTA.bin"
    fi
    hay_tiempo || break

    # 3. Torneo contra la actual
    TORNEO="modelos/torneo-vuelta$VUELTA.md"
    if [ ! -f "$TORNEO" ]; then
        decir "Torneo contra la actual"
        "$JAVA" -cp "$CP" es.uclm.go.common.ia.Torneo 100 500 11 "$TORNEO.tmp" \
            red:modelos/actual.bin "red:modelos/vuelta$VUELTA.bin"
        mv "$TORNEO.tmp" "$TORNEO"
    fi

    # 4. Decidir y medir contra Difícil
    GANADAS=$(victorias "$TORNEO" "vuelta$VUELTA.bin" || true)
    [[ "$GANADAS" =~ ^[0-9]+$ ]] || GANADAS=0
    PROGRESO="—"
    if [ "$GANADAS" -gt "$UMBRAL" ]; then
        cp "modelos/vuelta$VUELTA.pt" modelos/actual.pt
        cp "modelos/vuelta$VUELTA.bin" modelos/actual.bin
        QUEDA="sí"
        decir "La vuelta $VUELTA gana $GANADAS de 100: pasa a ser la actual. Medición contra Difícil"
        "$JAVA" -cp "$CP" es.uclm.go.common.ia.Torneo 40 1000 11 "modelos/progreso-vuelta$VUELTA.md" \
            dificil "red:modelos/vuelta$VUELTA.bin"
        PROGRESO="$(victorias "modelos/progreso-vuelta$VUELTA.md" "vuelta$VUELTA.bin") de 40"
    else
        QUEDA="no"
        decir "La vuelta $VUELTA gana solo $GANADAS de 100: se queda la actual"
    fi
    echo "$QUEDA $GANADAS" > "modelos/decision-vuelta$VUELTA.txt"
    echo "| $VUELTA | $(date '+%F %H:%M') | $GANADAS de 100 | $QUEDA | $PROGRESO |" >> modelos/registro.md
    VUELTA=$((VUELTA + 1))
done

decir "Fin de la noche (vuelta $VUELTA pendiente). Resumen en modelos/registro.md"
