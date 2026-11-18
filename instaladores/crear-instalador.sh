#!/usr/bin/env bash
# Crea el instalador del cliente de Go en red con jpackage (viene con el JDK), con Java incluido:
# quien lo instala no necesita tener Java.
#
#   ./mvnw package -DskipTests            (antes: deja target/go-cliente.jar)
#   instaladores/crear-instalador.sh [tipo]
#
# tipo: deb (Linux, por defecto), rpm, msi (Windows, por defecto; necesita WiX), exe, dmg (Mac, por
# defecto), pkg o app-image (la carpeta del programa sin instalar; en Linux y Mac se empaqueta en .tar.gz).
# Deja el resultado en target/instaladores/go-en-red-<versión>-<sistema>-<arquitectura>.<extensión>.
# La versión sale de la que pone Maven (go-core/.../version.properties); VERSION_NOMBRE la cambia solo
# en el nombre del fichero (la usa la CI para las versiones de prueba, como 3.0.0-rc.1).
#
# Solo el cliente: el servidor necesita MySQL y escribe logs/, el certificado y su configuración en la
# carpeta desde la que se arranca, así que se publica como go-servidor.jar (o con Docker).
set -euo pipefail
cd "$(dirname "$0")/.."

# Constantes
readonly NOMBRE="Go en red"
readonly PAQUETE="go-en-red"
readonly CLASE_PRINCIPAL="es.uclm.go.client.gui.LoginFrame"
readonly DESCRIPCION="Juego del Go en red, con IA (Monte Carlo y red neuronal propia)"
# Fijo para siempre: así Windows sabe que una versión nueva sustituye a la anterior
readonly UUID_WINDOWS="6f0c3c2e-5a0b-4f1e-9a57-2b7d8e3c9a41"
readonly SALIDA="target/instaladores"

# Herramientas del JDK: las de JAVA_HOME, las del PATH o las de mise (en este proyecto)
if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/jpackage" ]]; then
    bin="$JAVA_HOME/bin"
elif command -v jpackage >/dev/null; then
    bin="$(dirname "$(command -v jpackage)")"
else
    bin="$(dirname "$(mise which java)")"
fi

[[ -f target/go-cliente.jar ]] || { echo "Falta target/go-cliente.jar: ejecuta antes ./mvnw package -DskipTests" >&2; exit 1; }
version=$(sed -n 's/^version=//p' go-core/target/classes/es/uclm/go/version.properties | tr -d '\r')
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+ ]] || { echo "Versión desconocida: '$version'" >&2; exit 1; }
version_numerica="${version%%-*}"          # jpackage solo admite números (3.0.0)
version_nombre="${VERSION_NOMBRE:-$version}"

# Sistema, arquitectura y tipo por defecto
case "$(uname -s)" in
    Linux*)  sistema=linux;   tipo_defecto=deb; icono=instaladores/iconos/go.png ;;
    Darwin*) sistema=macos;   tipo_defecto=dmg; icono=instaladores/iconos/go.icns ;;
    MINGW*|MSYS*|CYGWIN*) sistema=windows; tipo_defecto=msi; icono=instaladores/iconos/go.ico ;;
    *) echo "Sistema no reconocido: $(uname -s)" >&2; exit 1 ;;
esac
case "$(uname -m)" in
    x86_64|amd64) arquitectura=x64 ;;
    arm64|aarch64) arquitectura=arm64 ;;
    *) arquitectura="$(uname -m)" ;;
esac
tipo="${1:-$tipo_defecto}"

# Solo los módulos de Java que usa el programa (los calcula jdeps) y los textos en español e inglés:
# el Java incluido ocupa unos 50 MB en vez de más de 100
modulos=$("$bin/jdeps" --print-module-deps --ignore-missing-deps --multi-release 25 target/go-cliente.jar | tr -d '\r')
modulos="$modulos,jdk.localedata"

trabajo="target/jpackage"
rm -rf "$trabajo" && mkdir -p "$trabajo/entrada" "$SALIDA"
cp target/go-cliente.jar LICENSE-MIT LICENSE-APACHE TERCEROS.md "$trabajo/entrada/"
# El texto que enseña el instalador (Windows y Mac) antes de instalar: las dos licencias seguidas
licencia="$trabajo/LICENCIA.txt"
{
    echo "$NOMBRE se distribuye con licencia MIT o Apache-2.0, a elegir."
    echo "El software de terceros que lleva dentro está en TERCEROS.md (en la carpeta del programa)."
    echo
    echo "======================================================================"
    cat LICENSE-MIT
    echo
    echo "======================================================================"
    cat LICENSE-APACHE
} > "$licencia"

argumentos=(
    --type "$tipo"
    --name "$NOMBRE"
    --app-version "$version_numerica"
    --vendor "$NOMBRE (UCLM)"
    --description "$DESCRIPCION"
    --copyright "© 2026 Pablo Pedroche Berlanga. Licencia MIT o Apache-2.0"
    --license-file "$licencia"
    --icon "$icono"
    --input "$trabajo/entrada"
    --main-jar go-cliente.jar
    --main-class "$CLASE_PRINCIPAL"
    --add-modules "$modulos"
    --jlink-options "--strip-debug --no-man-pages --no-header-files --strip-native-commands --include-locales=en,es"
    --dest "$trabajo/salida"
)
case "$sistema" in
    linux) argumentos+=(--linux-package-name "$PAQUETE" --linux-app-category Game --linux-menu-group Game
                        --linux-shortcut) ;;
    # Instalación por usuario: no pide permisos de administrador (va a %LOCALAPPDATA%)
    windows) argumentos+=(--win-menu --win-menu-group "$NOMBRE" --win-shortcut --win-dir-chooser
                          --win-per-user-install --win-upgrade-uuid "$UUID_WINDOWS") ;;
    macos) argumentos+=(--mac-package-identifier es.uclm.go.cliente --mac-package-name "$NOMBRE") ;;
esac
# Las opciones de instalación no valen para app-image
if [[ "$tipo" == app-image ]]; then
    filtrados=()
    saltar=0
    for a in "${argumentos[@]}"; do
        if (( saltar )); then saltar=0; continue; fi
        case "$a" in
            --linux-shortcut|--win-menu|--win-shortcut|--win-dir-chooser|--win-per-user-install) continue ;;
            --license-file|--linux-package-name|--linux-app-category|--linux-menu-group|--win-menu-group|--win-upgrade-uuid|--mac-package-name)
                saltar=1; continue ;;
        esac
        filtrados+=("$a")
    done
    argumentos=("${filtrados[@]}")
fi

echo "jpackage $tipo de $NOMBRE $version ($sistema $arquitectura) con $modulos"
"$bin/jpackage" "${argumentos[@]}"

base="$SALIDA/$PAQUETE-$version_nombre-$sistema-$arquitectura"
if [[ "$tipo" == app-image ]]; then
    if [[ "$sistema" == windows ]]; then
        (cd "$trabajo/salida" && powershell -NoProfile -Command "Compress-Archive -Path '$NOMBRE' -DestinationPath 'app.zip' -Force")
        mv "$trabajo/salida/app.zip" "$base.zip"
        echo "Creado $base.zip"
    else
        tar -czf "$base.tar.gz" -C "$trabajo/salida" .
        echo "Creado $base.tar.gz"
    fi
else
    creado=$(find "$trabajo/salida" -maxdepth 1 -type f -name "*.$tipo" | head -n 1)
    [[ -n "$creado" ]] || { echo "jpackage no ha dejado ningún .$tipo" >&2; exit 1; }
    mv "$creado" "$base.$tipo"
    echo "Creado $base.$tipo"
fi
