#!/bin/sh
# Baja a ./descargas los instaladores de una release de GitHub (el repo es privado: hace falta `gh auth login`).
#   docker/produccion/descargas.sh            la última release
#   docker/produccion/descargas.sh v3.0.0     una concreta
# La página de descarga del servidor enseña lo que haya en esa carpeta; no hace falta reiniciar nada.
set -e
cd "$(dirname "$0")/../.."
mkdir -p descargas
gh release download ${1:+"$1"} --dir descargas --clobber
ls -lh descargas
