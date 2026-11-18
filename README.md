# Go en red

Juego del Go cliente-servidor en Java 25 (Swing + sockets + MySQL), hecho para las Prácticas 3-4-5
de Programación (UCLM) y ampliado después.

- **Rama `version-3`**: la versión ampliada (en desarrollo); `master` tiene la última versión terminada.
- **Tag `v1.0-entrega`**: la versión entregada de la práctica, tal cual se defiende.

> ¿Retomas el trabajo? Lee primero **[CLAUDE.md](CLAUDE.md)**: estado, reglas y siguientes pasos.

<p align="center">
  <img src="docs/img/partida.gif" width="300" alt="Una partida de 9x9 de la IA contra sí misma, jugada a jugada">
  <img src="docs/img/partida.png" width="520" alt="Ventana de una partida en red con relojes y chat">
</p>

## Qué tiene

- **Partidas en red** de 9x9, 13x13 y 19x19 con espectadores, chat, **relojes** (tiempo principal
  y byo-yomi japonés), **reconexión automática** (60 s de margen), revancha, deshacer, hándicap,
  retos directos y **partida rápida** emparejada por Elo.
- **IA Monte Carlo** (MCTS con RAVE y patrones aprendidos, multihilo): modo automático, pista,
  barra de quién va ganando, territorio estimado y **revisión de partidas** con los errores graves
  marcados. También habla GTP, el protocolo de los programas de Go.
- **Red neuronal propia** (nivel Experta, 9x9): estilo AlphaGo Zero en pequeño, con búsqueda PUCT.
  Se entrena en Python con PyTorch a partir de partidas de la IA contra sí misma
  ([`ia-entrenamiento/`](ia-entrenamiento/README.md)) y se calcula en Java puro, sin librerías.
  Su fuerza frente a los otros niveles está medida con un torneo y el Elo ([`docs/torneo-ia.md`](docs/torneo-ia.md)).
- **Bots residentes** en el servidor (IA·Fácil, IA·Normal, IA·Difícil, IA·Experta), siempre disponibles.
- Estadísticas, ranking por % de victorias y por Elo, historial y repeticiones; exportar y abrir SGF.
- **Servidor** con ventana (partidas en directo, actividad, pool de MySQL), sin ventana o en Docker.
- **Conexión cifrada** opcional (TLS 1.3) con certificado autofirmado que se crea solo; el cliente
  recuerda la huella del servidor y avisa si cambia.
- Aspecto propio (tablero de madera, animaciones, sonidos) y preferencias que se recuerdan.
- Unos 560 tests JUnit y **integración continua** en GitHub Actions (con MySQL y ventanas), con
  **calidad medida**: cobertura mínima con JaCoCo (≈78 % de líneas), SpotBugs y Checkstyle sin avisos.

| Sala | Servidor |
|---|---|
| ![Sala: estadísticas, conectados, partidas abiertas, chat y nueva partida](docs/img/sala.png) | ![Ventana del servidor con las partidas en directo](docs/img/servidor.png) |
| **Repetición analizada por la IA** | **Entrar** |
| ![Repetición de una partida con la gráfica de quién iba ganando](docs/img/repeticion.png) | <img src="docs/img/login.png" width="260" alt="Ventana para entrar, con la casilla de conexión cifrada"> |

## Arquitectura

![Arquitectura: cliente, servidor, código común y MySQL](docs/img/arquitectura.svg)

- **Protocolo de texto** por TCP, una línea UTF-8 por mensaje (`MOVE|3|4`), con versión y
  capacidades negociadas al saludar. Se puede probar a mano con `nc`. Ver [docs/protocolo.md](docs/protocolo.md).
- **Un solo cerrojo**, la `Sala`, y nada lento dentro: cada cliente tiene una cola de salida que
  vacía su propio hilo virtual, y las partidas se guardan en MySQL en segundo plano. Un cliente
  con la red lenta o una base de datos caída no paran a nadie más.
- El **servidor decide** (reglas, ko, relojes, recuento); el cliente lleva una copia para dibujar.
- **Módulos Maven**: `go-core` (reglas, protocolo e IA, sin dependencias), `go-ui` (lo común de las
  ventanas), `go-servidor` y `go-cliente`. Maven garantiza que el cliente no dependa del servidor
  ni de MySQL; `go-informes` junta la cobertura de todos.

## Descargas

En [Releases](../../releases) están los **instaladores del cliente, con Java incluido** (no hace falta
instalar Java): `.msi` para Windows (sin permisos de administrador), `.dmg` para Mac con Apple Silicon
(no está firmado: la primera vez, clic derecho → Abrir) y `.deb` o `.tar.gz` para Linux. También los
dos `.jar` (necesitan Java 25) y las sumas SHA-256. Los cambios de cada versión, en [CHANGELOG.md](CHANGELOG.md).

Se crean solos al subir un tag de versión (`.github/workflows/release.yml`). Para crear un instalador
en el propio equipo: `./mvnw package -DskipTests && instaladores/crear-instalador.sh` (ver el script).

## Cómo se ejecuta

Requisitos: Java 25 y MySQL 8 con la base de datos creada por `sql/juego_go.sql`
(si ya existía de la versión 1, ejecutar además `sql/actualizar_v2.sql`).

```sh
./mvnw package -DskipTests      # crea target/go-servidor.jar y target/go-cliente.jar
./servidor.sh                   # servidor con ventana (servidor.bat en Windows)
./servidor.sh --sin-ventana     # sin ventana
./servidor.sh --tls             # admite también conexiones cifradas
./cliente.sh                    # cliente (cliente.bat en Windows)
```

Versión: `--version` en los dos programas, o «Acerca de» en la ventana de entrada.
Configuración del servidor: `java -jar target/go-servidor.jar --ayuda`, o copiar
`servidor.properties.ejemplo` como `servidor.properties`.

Con Docker (servidor + MySQL): `docker compose --profile servidor up -d`.

Conexión cifrada: arrancar el servidor con `--tls` (o `--tls=obligatorio`) y marcar «Conexión
cifrada» al entrar. La primera vez se crea `go-servidor.p12`; su huella sale en la ventana del
servidor (y en el registro) para compararla con la que recuerda el cliente.

## Más documentación

- [Instrucciones_Go_en_red.pdf](Instrucciones_Go_en_red.pdf): instrucciones de ejecución paso a
  paso (en uno o dos ordenadores, IntelliJ o JAR). Se genera desde
  [docs/instrucciones.html](docs/instrucciones.html) con `docs/pdf.sh`.
- [docs/protocolo.md](docs/protocolo.md): el protocolo de red, versión 2.
- `sql/consultas_demo.sql`: consultas para enseñar la base de datos en MySQL Workbench.
- Tests: `./mvnw test` (los de ventanas necesitan escritorio o `xvfb-run`).
- Calidad: `./mvnw verify` pasa los tests y además comprueba la cobertura mínima, SpotBugs y
  Checkstyle; falla si algo empeora. Informe de cobertura de todo el
  proyecto en `go-informes/target/site/jacoco-aggregate/index.html`.
  Las reglas y las excepciones justificadas están en [calidad/](calidad/).
- Capturas: `docs/capturas.sh` las vuelve a generar (la partida la juega la IA con semilla fija).
