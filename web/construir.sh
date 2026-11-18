#!/usr/bin/env bash
# Monta la web estática en target/web (lo que se publica en GitHub Pages): la página de web/,
# las capturas de docs/img, el icono y el PDF de instrucciones.
#   web/construir.sh && xdg-open target/web/index.html
set -euo pipefail
cd "$(dirname "$0")/.."
destino=target/web
rm -rf "$destino"
mkdir -p "$destino/img"
cp web/index.html "$destino/"
cp docs/img/*.png docs/img/*.gif docs/img/*.svg "$destino/img/"
cp instaladores/iconos/go.png "$destino/img/go.png"
cp Instrucciones_Go_en_red.pdf "$destino/instrucciones.pdf"
touch "$destino/.nojekyll"          # se sirve tal cual, sin Jekyll
echo "Web en $destino"
