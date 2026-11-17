#!/bin/sh
# Vuelve a generar Instrucciones_Go_en_red.pdf desde docs/instrucciones.html con Chromium (o
# Google Chrome) sin ventana. Las imágenes salen de docs/img (docs/capturas.sh las regenera).
set -e
cd "$(dirname "$0")/.."
navegador=$(command -v chromium || command -v chromium-browser || command -v google-chrome || true)
if [ -z "$navegador" ]; then
    echo "Hace falta Chromium o Google Chrome" >&2
    exit 1
fi
"$navegador" --headless --disable-gpu --no-pdf-header-footer \
    --print-to-pdf="$PWD/Instrucciones_Go_en_red.pdf" "file://$PWD/docs/instrucciones.html" 2>/dev/null
echo "Instrucciones_Go_en_red.pdf"
