# Go en red — instrucciones para Claude (léelo antes de nada)

Proyecto de Prácticas 3-4-5 (Programación, UCLM): Go cliente-servidor en Java 25 + Swing + MySQL.
La práctica ya llega al 10 (tag `v1.0-entrega`); ahora se está llevando "al siguiente nivel"
siguiendo el plan de `/home/apolo/.claude/plans/actualmente-este-es-mi-happy-pine.md`.

## Reglas que no se negocian

- **`v1.0-entrega` no se toca nunca** (es lo que se defiende ante el profesor). El trabajo va en la
  rama **`version-3`** (antes `siguiente-nivel`); `master` solo avanza fusionando la rama de trabajo
  cuando el usuario lo aprueba (se fusionó la versión 2 el 17/11/2026, tag `v2.0-fase5`). Push a `origin` (GitHub, privado)
  tras cada commit.
- **Coste cero**: nada de pago ni que pida tarjeta (ni VPS, ni dominios, ni facturación en GitHub).
- **Estilo**: todo en español (código, Javadoc, commits); secciones `// Constantes / Atributos /
  Constructores / Metodos / Getters`; un test por clase; Swing (no JavaFX); protocolo de texto por líneas;
  un solo cerrojo (la `Sala`) y **nada lento dentro** (ni red ni MySQL).
- Commits con mensaje en español y la línea `Co-Authored-By` que indique el sistema.
- La demo final: dos ordenadores + la BBDD en MySQL Workbench (`sql/consultas_demo.sql`).

## Estado (22/11/2026)

| Fase | Estado | Tag |
|---|---|---|
| 0 Copia, GitHub, entorno | hecha | — |
| 1 Cimientos del servidor | hecha | `v2.0-fase1` |
| 2 Juego online (relojes, reconexión, revancha, deshacer, hándicap, retos, partida rápida, ranking Elo) | hecha | `v2.0-fase2` |
| 3 Aspecto y sonido | hecha | `v2.0-fase3` |
| 4 IA y análisis (multihilo, pista, revisión, bots, GTP) | hecha (sin reutilizar el árbol) | `v2.0-fase4` |
| 5 Producto y despliegue (sin el multimódulo, descartado) | hecha | `v2.0-fase5` |
| 6 Calidad medible (JaCoCo, SpotBugs, Checkstyle) | hecha | `v3.0-fase6` |
| 7 Maven multimódulo | hecha | `v3.0-fase7` |
| 8 Red neuronal propia (nivel Experta) | hecha | `v3.0-fase8` |
| 9 Instaladores y releases | hecha | `v3.0-fase9` |
| 10 Repositorio presentable (licencias, plantillas, web) | hecha (release `v3.0.0`) | `v3.0` |
| 11 Listo para el homelab | hecha (`v3.0.1`) | — |
| 12 Cliente web y móvil (WebSocket, PWA) | hecha, en `master` (release `v3.1.0`) | `v3.1-fase12` |
| 13 Cierre y pulido (PROXY protocol, sonido, historial web) | hecha, en `master` (release `v3.2.0`) | `v3.2-fase13` |

Fase 5 hecha: JAR ejecutables (`./mvnw package` → `target/go-servidor.jar`, `target/go-cliente.jar`),
configuración (`ConfiguracionServidor`: argumentos, variables `GO_*`, `servidor.properties`),
`--sin-ventana`, `Dockerfile` + servicio `servidor` en `docker-compose.yml` (perfil `servidor`),
lanzadores `.sh`/`.bat`, SGF (`common/protocol/Sgf`), `PruebaDeCarga` (en tests) y `TCP_NODELAY`.
**CI** (`.github/workflows/ci.yml`): `mvnw verify` con Xvfb y MySQL 8.0 como servicio, en Ubuntu 24.04;
solo en push a `master`, PR a `master` y a mano (el botón manual solo aparece cuando el fichero esté en
`master`). Probada en verde el 17/11/2026 (539 tests, ninguno saltado, ~2 min). Para volver a probarla
desde `siguiente-nivel`, añadir esa rama temporalmente a `on.push.branches` y quitarla después.
**TLS opcional**: `--tls` / `--tls=obligatorio` / `tls=` / `GO_TLS`. Mismo puerto: `GoServer.distinguirTls()`
mira el primer byte (0x16 = saludo TLS). `CertificadoServidor` crea `go-servidor.p12` con `keytool`
(permisos 600, ignorado en git) y la ventana del servidor enseña la huella. En el cliente, casilla
«Conexión cifrada» en el login; `VerificadorHuella` confía la primera vez y luego exige la misma huella
(guardada en `Preferencias`); si cambia, `HuellaCambiadaException` → diálogo para aceptar la nueva.
Probado con `openssl s_client` (TLS 1.3, huella igual a la del registro). TLS 1.3 únicamente.
**Documentación**: README con capturas, GIF y diagrama (`docs/img/arquitectura.svg`, SVG hecho a mano).
Las capturas las genera `docs/capturas.sh` (`src/test/java/es/uclm/go/docs/CapturasDocumentacion`: pinta
las ventanas sin mostrarlas, con mensajes del protocolo inventados y una partida de la IA con semilla fija;
`... docs/img gif` solo rehace el GIF). El PDF sale de `docs/instrucciones.html` con `docs/pdf.sh` (Chromium).
Si cambia la interfaz o lo que hace el programa: actualizar el HTML y volver a ejecutar los dos scripts.

**Siguiente, por este orden** (Fase 5 que falta):
1. ~~CI~~ hecha. Nunca activar facturación en GitHub.
2. ~~TLS opcional~~ hecho.
3. ~~Documentación~~ hecha.
4. ~~Multimódulo Maven~~: descartado (no se ve en la demo y tiene riesgo; los JAR ya salen separados).
5. ~~Tag `v2.0-fase5` y fusión en `master`~~ hechos. **El plan de 6 fases está terminado.**

## Versión 3 (aprobada el 17/11/2026, se empieza en un chat nuevo)

Plan completo: **`/home/apolo/.claude/plans/version-3-ia-y-profesional.md`** (léelo antes de empezar).
Resumen: Fase 6 calidad medible (JaCoCo, SpotBugs, Checkstyle en la CI) → 7 Maven multimódulo →
8 red neuronal propia estilo AlphaGo Zero en 9x9 (entrenar en Python/PyTorch en CPU, inferencia en
Java puro, búsqueda PUCT, nivel «Experta», torneo para medir el Elo) → 9 instaladores con jpackage y
GitHub Releases → 10 licencia, plantillas y web (GitHub Pages cuando el repo sea público).

Se trabaja en la rama **`version-3`** (creada el 17/11/2026 desde `siguiente-nivel`). El repo sigue
privado; se hará público más adelante, cuando decida el usuario.

**Fase 6 (calidad medible): hecha.** `./mvnw verify` pasa los tests y además falla si:
la cobertura de JaCoCo baja del 75 % de líneas o del 70 % de ramas (medido: 78,3 % y 72,9 %),
SpotBugs (esfuerzo máximo, prioridad media) encuentra algo, o Checkstyle avisa. Reglas y excepciones
justificadas en `calidad/` (`checkstyle.xml`: líneas de 120, llaves siempre, nombres de sección
fijos, Javadoc en clases públicas...; `spotbugs-exclusiones.xml`: cada exclusión con su motivo).
`-Dcalidad.estricta=false` para mirar los informes sin que falle. La CI sube el informe de cobertura
como artefacto y pone el porcentaje en el resumen de la ejecución.
Ojo: `./mvnw -q` oculta los avisos de Checkstyle; mirar `target/checkstyle-result.xml`.

**Fase 7 (multimódulo): hecha.** Ver «Dónde está cada cosa». Cobertura mínima por módulo con sus
propios tests (en cada `pom.xml`); la conjunta (≈78 %) sale en `go-informes` y en el resumen de la CI.
Docker compila solo `-pl go-servidor -am`.

**Fase 8 (red neuronal): hecha** (tag `v3.0-fase8`). Red de 6x64 entrenada con 6000 partidas de
Difícil (44,6 % de acierto en validación) y luego dos vueltas del bucle de mejora
(`ia-entrenamiento/bucle.sh`, unas 4 h cada una): la vuelta 1 gana 91 de 100 a la inicial y la
vuelta 2 gana 85 de 100 a la vuelta 1; `red9.bin` es la de la vuelta 2. Torneo (`docs/torneo-ia.md`,
30 partidas por pareja, 1 s por jugada, un hilo): Experta 942 de Elo, Difícil 692, Normal 632,
Fácil 0; Experta gana a Difícil 25 de 30.
Ver `ia-entrenamiento/README.md` (cómo se generan los datos,
se entrena, se exporta y se mide). En Java (`go-core`, `common.ia`): `EntradaRed` (10 planos),
`RedNeuronal` (cálculo en Java puro; el bucle de la convolución está escrito para que la JVM lo
vectorice: con índices desplazados no lo hace y va el doble de lento), `IAPuct` (búsqueda PUCT,
nivel «Experta», solo 9x9: en otros tamaños juega como Difícil), `GeneradorPartidas` (autojuego por
lotes reanudables), `Torneo` (Elo con intervalos) e `IAConVisitas`. Nivel `EXPERTA` en `NivelIA`,
bot `IA·Experta` y `Gtp ... experta`. La red va en `go-core/src/main/resources/ia/red9.bin`
(la exporta `exportar.py`); `RedNeuronalTest` comprueba con una red diminuta que Java calcula lo
mismo que PyTorch. Los datos y modelos (`ia-entrenamiento/datos`, `modelos`) no se suben.
PyTorch CPU con `uv` (`cd ia-entrenamiento && uv sync`).

**Bucle de noche (acordado con el usuario el 18/11/2026):** de día se avanza en el proyecto y,
**solo cuando el usuario lo pida**, por la noche se lanza, desde `Go/`, `./mvnw -o -q -pl go-core compile` (copia
`go-core/target/classes`) y luego `cd ia-entrenamiento && nohup ./bucle-noche.sh 08:00 > /dev/null 2>&1 &` (no lanzarlo a la vez que otro trabajo pesado: usa toda
la CPU). Retoma solo por la vuelta pendiente (las vueltas 1 y 2 ya están registradas; la siguiente
es la 3). Por la mañana, cuando lo pida: leer `ia-entrenamiento/modelos/registro.md` y el
`noche-*.log`; si `modelos/actual.bin` difiere de `red9.bin`, copiarla al juego, `./mvnw verify`,
rehacer `docs/torneo-ia.md` (`Torneo 30 1000 10 docs/torneo-ia.md facil normal dificil experta`),
actualizar la tabla de vueltas de `ia-entrenamiento/README.md` y hacer commit.

**Fase 9 (instaladores y releases): hecha** (18/11/2026, tag `v3.0-fase9`). Versión del proyecto **3.0.1** (antes 3.0.0) en todos
los `pom.xml`; Maven la escribe en `go-core/src/main/resources-filtrados/es/uclm/go/version.properties`
y la lee `common.protocol.VersionPrograma` (`--version` en cliente y servidor, «Acerca de» en el login
con `common.gui.AcercaDe`, título del servidor, orden `version` de GTP). Icono dibujado con código
(`common.gui.IconoPrograma`, puesto en todas las ventanas); `ExportadorIconos` escribe
`instaladores/iconos/go.png|ico|icns` (rehacerlos si cambia el dibujo). `instaladores/crear-instalador.sh
[tipo]` hace el instalador **solo del cliente** con jpackage (Java recortado con jdeps + `jdk.localedata`
en/es; Windows por usuario, sin administrador). El servidor no tiene instalador: escribe `logs/`, el
certificado y su configuración en la carpeta de arranque (en `Program Files` fallaría) y usa `keytool`;
se publica como JAR. `.github/workflows/release.yml`: con un tag `vX.Y.Z` (o `vX.Y.Z-rc.N`, pre-release)
construye en ubuntu-24.04 (deb + tar.gz), windows-2022 (msi, WiX 3) y macos-15 (dmg arm64) y publica con
los JAR, `SHA256SUMS.txt` y las notas de `CHANGELOG.md`. Los tags de fase (`v3.0-fase9`) no lo lanzan.
Comprueba que el tag coincide con la versión del pom. `.gitattributes` fuerza LF en `*.sh` y `mvnw`.
Para cambiar de versión: `<version>` del pom raíz y del `<parent>` de cada módulo, y el CHANGELOG.

Probada con la pre-release `v3.0.0-rc.2` (los tres sistemas en verde, ~5 min; msi 29 MB, dmg 30 MB,
deb 24 MB, tar.gz 32 MB; suma del .deb comprobada y su contenido revisado). Ojo: el `.deb` hecho en
Ubuntu 24.04 depende de `libasound2t64`, así que no instala en Debian 12 / Ubuntu 22.04 (para esos, el
`.tar.gz`). El `.dmg` no está firmado ni es para Mac Intel. La release `v3.0.0` de verdad se hace al
final de la Fase 10 (antes, poner la fecha en el CHANGELOG).

**Fase 10 (repositorio presentable, sin hacerlo público): hecha** (18/11/2026, tag `v3.0`, release
`v3.0.0`). Licencia **doble MIT o Apache-2.0** (`LICENSE-MIT`, `LICENSE-APACHE` oficial; titular: Pablo
Pedroche Berlanga, decidido por el usuario), `TERCEROS.md` (dependencias y sus licencias; va también en
`META-INF/` de los dos JAR y en los instaladores, que además enseñan la licencia al instalar),
`CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `SECURITY.md`, plantillas en `.github/ISSUE_TEMPLATE/` y
`PULL_REQUEST_TEMPLATE.md`, badges en el README (solo se ven cuando el repo sea público). Web en
`web/index.html` (`web/construir.sh` → `target/web`; `pages.yml` se salta mientras el repo sea privado).
`ConfiguracionServidor.avisoContrasenaDesarrollo()`: aviso al arrancar si se usa `GoUclm_2026` con MySQL
fuera de este equipo.

**Para hacerlo público (cuando decida el usuario, no antes de la defensa)**: Settings → General →
visibilidad; Settings → Pages → Source «GitHub Actions» y lanzar `pages.yml`; activar *Private
vulnerability reporting* (Settings → Security). Los commits llevan su correo personal: decidir antes
si se activa el correo `noreply` de GitHub (y si se reescribe el historial, que es delicado).
La pre-release de prueba `v3.0.0-rc.2` ya se borró. **Siguiente (hablado el 18/11/2026, sin empezar): Fases 11 y 12**, plan en
`/home/apolo/.claude/plans/fases-11-12-juego-de-verdad.md`. El usuario quiere «un juego de verdad»: que
su amigo lo instale y juegue por internet, o entre por una web (también móvil). Fase 11: listo para el
homelab (compose de producción con copias de MySQL, servidor por defecto en el cliente, página de
descarga servida por el servidor, Tailscale Funnel). Fase 12: WebSocket + cliente web PWA. El homelab
es un ordenador antiguo montado y conectado el 21/11/2026 (ver sección abajo). **Siguiente: Fase 11**.

**Fase 11 en curso (21/11/2026)**: hecho el punto 1 (`docker-compose.produccion.yml` + `.env.ejemplo` +
`docker/produccion/`: MySQL sin puerto publicado, contraseñas de `.env`, TLS obligatorio, copia diaria
comprimida en `copias/` con borrado a los 14 días; probado en el portátil). Hecho el 2: `client.ServidorPorDefecto` lee
`go-cliente/src/main/resources/es/uclm/go/client/servidor-por-defecto.properties` (hoy localhost:5000 sin
cifrar; cambiarlo cuando se sepa la dirección del homelab); lo que el jugador use después se recuerda.
Hecho el 3: `server.ServidorWeb` (HTTP en puerto aparte, `--web=N` /
`GO_WEB_PUERTO` / `web.puerto`; desde la Fase 12 también con ventana; carpeta `descargas/`, que se llena con
`docker/produccion/descargas.sh` desde las releases; en el compose, puerto 8080). Hecho el 5: `docs/homelab.md`.
**Desplegado en el homelab el 21/11/2026** (`~/go`, subido con `git archive` por SSH; contraseñas generadas allí
en `~/go/.env`): juego en `homelab:5000` (TLS 1.3 obligatorio, huella 77:10:5A:94...) y página de descarga en
`http://homelab:8080/` (vacía: faltan los instaladores en `~/go/descargas`). Para actualizar, repetir el paso 2 de la guía.
**Funnel activado por el usuario (21/11/2026)**: `https://homelab.tail1dedbc.ts.net` → web, `homelab.tail1dedbc.ts.net:10000` → juego (TCP). Instaladores de `v3.0.0` ya en la página. `servidor-por-defecto.properties` apunta ahí (solo lo llevarán los instaladores de la próxima release; `v3.0.0` sigue con localhost). `puerto.publico`/`GO_PUERTO_PUBLICO` = el puerto que la página enseña a los jugadores. Antes hubo que activar HTTPS y Funnel en el panel de Tailscale; luego, en el homelab,
`tailscale funnel --bg 8080` (web) y `tailscale funnel --bg --tcp 10000 tcp://localhost:5000` (juego, TCP crudo;
Funnel solo admite 443/8443/10000). Después: poner la dirección `*.ts.net`:10000 en `servidor-por-defecto.properties`.
**Fase 11 terminada** (versión 3.0.1, en `master`; ahora 3.1.0 en `version-3`).

**Fase 12 (web y móvil): diseño aprobado el 21/11/2026, hecha (versión 3.1.0, tag `v3.1-fase12`, release `v3.1.0`).** Diseño, estado y un prompt por
chat en **`/home/apolo/.claude/plans/fase-12-web-movil.md`**: el usuario quiere el trabajo **repartido en
10 chats** (uno por bloque; cada uno lee este fichero y el plan, hace solo su bloque, `./mvnw verify`,
commit + push y apunta su estado en la tabla del plan). Resumen: WebSocket en `/ws` del **puerto web**
(8080 → Funnel 443, que da el certificado válido que exige el navegador), no en el 5000; HTTP y WebSocket
hechos a mano; `ClientHandler` sobre una interfaz `CanalLineas` para que la `Sala` no cambie; cliente web
en `/` (HTML + módulos ES, canvas, PWA) y la página de descarga en `/descargas/`.
Chat 1 hecho (21/11/2026): `server.CanalLineas` (interfaz) + `CanalSocket`; `ClientHandler` y
`GoServer.atender(CanalLineas)` ya no dependen del socket; encargos del canal (pong/cierre) por la
cola del escritor con la marca `ENCARGO_DEL_CANAL`.
Chat 2 hecho (21/11/2026): `ServidorWeb` con HTTP/1.1 propio (`PeticionHttp`; solo GET/HEAD, 8 KiB, 10 s,
256 a la vez, CSP estricta + `nosniff`): `/` → `web/index.html` del classpath (el cliente web), `/<nombre>` →
`web/<nombre>` (`NOMBRE_RECURSO`), `/descargas/` → página de descarga (estilos en `web/pagina.css`),
`/ws` → 404 por ahora. `--web` funciona también con la ventana.
Chat 3 hecho (21/11/2026): WebSocket (RFC 6455, a mano) en `/ws` del puerto web: `SaludoWebSocket` (saludo,
Origin con el mismo host, `X-Forwarded-For` solo desde bucle/red privada), `CanalWebSocket` (tramas, 16 KiB,
pong y cierre por la cola del escritor; `CanalLineas.despedirse()` → cierre 1000) y entrega a
`GoServer.atender(CanalLineas)`; `ServidorWeb` recibe el `GoServer`. `ClientHandler` rechaza con `ERROR` las
líneas con `\r`/`\n` dentro. 
Ver `docs/protocolo.md` (sección 0 bis). 
Chat 4 hecho (21/11/2026): desplegado en el homelab y comprobado por Funnel público (WebSocket, HELLO, Origin,
`X-Forwarded-For` = IP pública y no falseable; `funnel --tcp` tiene `--proxy-protocol` pero el servidor no lo
lee: propuesta abierta). Ver `docs/homelab.md`. **Siguiente: chat 5** (núcleo JS).
Chat 5 hecho (21/11/2026): núcleo JS en `go-servidor/src/main/resources/web/` (`protocolo.js`, `reglas.js` con
`Partida` = `GameState`+`GoRules` y deshacer, `reloj.js`), 45 tests de Node en `go-servidor/src/test/js/*.test.mjs`
que `ModulosJsTest` lanza desde `./mvnw test` (Node ≥ 22; sin Node se salta, en la CI falla; `ci.yml` instala Node 24)
y cruce con Java: `GeneradorCruce` escribe `*-cruce.json` y `GeneradorCruceTest` comprueba que no han cambiado
(si cambian reglas, reloj o protocolo: regenerarlos con `-Dcruce.regenerar=true`, ver el plan).
Chat 6 hecho (21/11/2026): cliente web con entrada, sala y jugar contra la IA (`web/index.html`, `app.css`, `app.js`,
`conexion.js` con reconexión como `ClienteGo`, `sala.js`; tests de Node `conexion`/`sala`); la partida es un registro
de texto provisional en `app.js`. Ver el plan.
Chat 7 hecho (21/11/2026): pantalla de partida web (`partida.js` = lógica de `PartidaRedFrame` sin DOM, `tablero.js` canvas con
ratón/dedo «Jugar aquí»/teclado, `recuento.js` = `ScoreCalculator` con cruce `recuentos-cruce.json`); relojes, deshacer, recuento,
revancha, chat, espectador. `ModulosJsTest` también pasa `node --check` a todos los `.js` de `web/`. Ver el plan.
Chat 8 hecho (21/11/2026): PWA (`manifest.webmanifest`, `sw.js`, iconos con `ExportadorIconos <carpeta> <web>`), instalable
(comprobado en localhost y por Funnel) y desplegada en el homelab. Falta que el usuario la pruebe con el móvil (lista en el plan).
Chat 9 hecho (21/11/2026): revisión (`/code-review high` + `/security-review`, sin fallos graves) y arreglos con tests; el más
importante, el puerto web del compose de producción solo en `127.0.0.1` (abierto a la red de casa se podía jugar por `ws://` sin
cifrar y falsear `X-Forwarded-For`): **falta desplegarlo en el homelab**. También Origin con puerto, retos caducados, la vuelta a la
partida al reconectar y los dos tests intermitentes (`AnalisisTest`: la posición es dudosa entre 10 000 y 40 000 simulaciones,
no un fallo de la IA; `JugadorWebTest`: esperaba poco). Detalle en el plan. El usuario aún no ha hecho las pruebas con el móvil.
Chat 10 hecho (21/11/2026): documentación (README con captura del cliente web `docs/img/web-partida.png`, `docs/instrucciones.html` sección
7 bis + PDF, `protocolo.md`, `homelab.md`, `arquitectura.svg` con el navegador y `ServidorWeb`), CHANGELOG y versión **3.1.0** en todos los
`pom.xml`. CI en verde, tags `v3.1-fase12` y `v3.1.0` (release con msi, dmg, deb, tar.gz y JAR), desplegado en el homelab con las descargas 3.1.0 y el puerto web ya solo en `127.0.0.1` (comprobado por Funnel). El usuario probó móvil y ordenador (todo bien) y dio el visto bueno: **`version-3` fusionada en `master` el 21/11/2026** (CI de `master` en verde).
**Fase 13, bloque 1 hecho (21/11/2026)**: el intermitente `JugadorWebTest.losJugadoresWebCuentanParaElMaximoDeConexiones` era un fallo
real: `GoServer.rechazar()` cortaba el WebSocket sin trama de cierre. Ahora manda cierre **1013** (`CanalLineas.despedirse(int)`,
`CanalWebSocket.CIERRE_REINTENTAR`) y el test lo comprueba. `AnalisisTest` ya era estable (no mira la jugada en el caso dudoso).
Los dos, repetidos 20 veces seguidas sin fallos. Plan en `/home/apolo/.claude/plans/haz-el-plan-de-luminous-simon-of-80175cf6-0e50-44b2-8386-806f9a247633.md`
(bloques 2-5: Proxy Protocol, silenciar sonido, historial web, cierre; todos hechos).
Arreglado el `ServidorWebTest` del 405 con cuerpo de 4 MiB (el servidor solo descarta 64 KiB; ahora el test usa 32 KiB).
**Fase 13, bloque 2 hecho (21/11/2026)**: PROXY protocol v1/v2 en el puerto del juego (`server.CabeceraProxy`, leída en
`GoServer.prepararConexion()` antes de `distinguirTls()`, plazo total con `EntradaConPlazo`). Apagado por defecto (`--proxy-protocol`,
`GO_PROXY_PROTOCOL`, `proxy.protocol`); activo, la cabecera es obligatoria y solo se acepta de bucle/red privada. En el compose de
producción va con `GO_JUEGO_ESCUCHA=127.0.0.1:` (si no, cualquiera de la red de casa podría inventarse la cabecera). **Activado en el
homelab el 21/11/2026** (el usuario hizo `docs/homelab.md` §8 paso 6: `.env` con `GO_PROXY_PROTOCOL=si` y `GO_JUEGO_ESCUCHA=127.0.0.1:`,
y `tailscale funnel --bg --tcp 10000 --proxy-protocol 2 tcp://localhost:5000`). Comprobado: el 5000 ya no responde desde fuera, TLS + HELLO por
`:10000` van bien y el registro enseña la IP real (`desde 100.88.198.73`, el portátil por la tailnet, en vez de `172.18.0.1`). Los de la
tailnet juegan también por el 10000. Falta solo ver una IP pública de internet en el registro cuando entre alguien de fuera.
**Fase 13, bloque 3 hecho (22/11/2026)**: casilla «Sonido» en `PartidaRedFrame` (la idea de silenciar ya está resuelta; las otras ventanas ya la tenían). **Fase 13, bloque 4 hecho (22/11/2026)**: historial y repetición en el cliente web. `protocolo.js` (`leerHistorial`, `leerRepeticion`),
`repeticion.js` nuevo (`Repeticion` = `ReproductorPartida`: `partidaEn(n)`, `describir(n)`, reanuda el recuento si sigue la partida),
`Sala` guarda `HISTORY`/`REPLAY` (`historial`, `repeticion`), botón «Historial» en la sala (diálogo con las últimas 50 y «Ver») y pantalla
`pantalla-repeticion` (tablero de solo lectura, inicio/atrás/reproducir/adelante/final, barra, velocidad, teclas ← → Inicio Fin Espacio; «← Historial»
vuelve a la lista). Cruce con Java nuevo: `repeticiones-cruce.json` (regenerar con `-Dcruce.regenerar=true` si cambian las reglas) y muestras
HISTORY/REPLAY en `protocolo-cruce.json`. `sw.js` en `go-web-3`. Probado en el navegador con un servidor en memoria. **Sin desplegar aún en el homelab**
(va con el bloque 5).
**Fase 13, bloque 5 hecho (22/11/2026)**: `/code-review high` y `/security-review` sobre todo lo de la Fase 13 (seguridad: sin hallazgos). Arreglado
en el cliente web (con test donde se puede): el diálogo del historial ya no tapa el tablero al empezar una partida, la repetición de una partida
sin jugadas no se puede reproducir y un REPLAY dañado se avisa dentro del diálogo (`Sala.errorRepeticion`, test de Node). Sin arreglar a propósito:
la espera del saludo puede sumar dos plazos con PROXY + TLS (solo desde el proxy, 10 s + 10 s) y las IPv6 ULA no cuentan como red privada del
proxy. Documentación (README, `instrucciones.html` + PDF, `protocolo.md`, `homelab.md`, CHANGELOG), capturas rehechas (`CapturasDocumentacion`
ya no manda un `RANKING` que abría un diálogo modal y colgaba el script; los scripts de `docs/` se lanzan con `sh`, no tienen permiso de
ejecución) y versión **3.2.0**. `verify` en verde (734 tests, 142 de Node), CI en verde, tags `v3.2-fase13` y `v3.2.0` (release con msi, dmg,
deb, tar.gz y JAR), desplegado en el homelab con las descargas 3.2.0: puerto web y del juego solo en `127.0.0.1`, huella del certificado
igual, TLS 1.3 y WebSocket por Funnel comprobados. **El usuario dio el visto bueno y `version-3` se fusionó en `master` el 22/11/2026** (commit `0314cdc`, CI de `master` en verde).
Lo único que queda abierto: ver en el registro una IP pública de internet cuando entre alguien de fuera (con el PROXY protocol activo)
y los dos avisos menores de arriba, que se arreglarían en una 3.2.1 si molestan.

## Homelab (conectado 21/11/2026)

- **SO del homelab**: Debian x86_64 (VM en Proxmox VE sobre Intel Core i3-3240, 8 GB RAM).
- **Nombre Tailscale**: `homelab` (`100.110.120.21`). Portátil: `omarchyppb` (`100.88.198.73`).
- **Alias SSH**: `ssh homelab` (en `~/.ssh/config`, clave `id_ed25519` sin contraseña).
- **Docker**: Docker Engine 29+ y Compose v5+ instalados; usuario `apolo` en grupo `docker` (sin sudo).
- **IP local**: `192.168.1.34` (host Proxmox en `https://192.168.1.42:8006`).

**La versión 3 se fusionó en `master` el 18/11/2026** con el visto bueno del usuario. Se sigue
trabajando en `version-3` (o en una rama nueva) y `master` solo avanza fusionando con su visto bueno.

Pendiente del usuario (no lo hagas tú; se fusionó sin hacerlo, por decisión suya): jugar a mano una partida en red (relojes, reconexión, sonidos,
y ahora también con «Conexión cifrada» y el aviso de certificado cambiado)
y ejecutar `sql/actualizar_v2.sql` en el MySQL de la demo si no es el contenedor `mysql8`.

## Homelab (preparado el 21/11/2026, para la Fase 11)

- **Qué es**: una VM dentro de un Proxmox VE (ordenador antiguo, i3-3240, 8 GB), IP LAN `192.168.1.34`.
  SO **Debian 13 (trixie)**, 2 cores, ~3 GB de RAM, disco de 30 GB (≈23 libres). Docker 29 y
  Compose v5 ya instalados; el usuario `apolo` está en el grupo `docker`.
- **Acceso desde este portátil**: alias SSH **`homelab`** (`~/.ssh/config`, clave `~/.ssh/id_ed25519`,
  sin contraseña) → `ssh homelab '<comando>'`. Va por Tailscale: nombre **`homelab`**, IP `100.110.120.21`
  (el portátil es `omarchyppb`, `100.88.198.73`). Plan gratis de Tailscale, sin tarjeta.
- **CGNAT**: la IP pública (`80.x`) no está en el rango CGNAT `100.64.0.0/10`, pero no se ha comparado
  con la IP WAN del router: **sin confirmar**. Mientras tanto, usar Tailscale (Funnel para el público).
- **Falta** (Fase 11): activar HTTPS y Funnel en el panel de Tailscale; el disco de 30 GB puede
  quedarse justo con las copias de MySQL (se amplía desde Proxmox).
- En el host Proxmox (`192.168.1.50`) no se instala nada del juego.

## Ideas pendientes (anotadas por el usuario, sin implementar)

- (Hecha el 22/11/2026: «Poder quitar el sonido durante la partida», ver Fase 13 bloque 3.)

## Entorno de este equipo

- Java y Maven los da **mise** solo dentro de esta carpeta (`mise.toml`). Fuera de ella `java` no
  existe: usa `$(mise which java)`.
- Tests: `./mvnw test` (unos 680; menos de 2 min; los de ventanas necesitan la sesión gráfica). Deben
  quedar todos en verde, incluidos los de MySQL. Un solo módulo: `./mvnw test -pl go-servidor -am`.
- **MySQL de desarrollo**: el contenedor Docker **`mysql8`** del usuario (MySQL 8.4, 127.0.0.1:3306),
  **con datos reales** (cuentas de jugadores, sus partidas y las de los bots): no
  borrar ni recrear sin preguntar. Ya tiene `actualizar_v2.sql` y la hora de Madrid.
- La sesión no tiene el grupo `docker` cargado: los comandos van dentro de
  `newgrp docker <<'EOF' ... EOF`. Root sin saber la contraseña:
  `docker exec -i mysql8 sh -c 'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" --default-character-set=utf8mb4 juego_go'`.
- `docker-compose.yml` publica también el 3306: no se puede levantar mientras `mysql8` esté encendido.
- Cuidado con `pkill -f`/`pgrep -f`: el texto buscado también aparece en el propio comando de la shell.

## Dónde está cada cosa

Maven multimódulo (Fase 7): `go-core` (`common.model`, `common.protocol`, `common.ia` + `ia/patrones.txt`),
`go-ui` (`common.gui`), `go-servidor` (`server.*` + `db.properties`, `logback.xml`), `go-cliente`
(`client.*`; sus tests y `docs/CapturasDocumentacion` usan el servidor con scope test), `go-informes`
(sin código: cobertura conjunta). Los paquetes no cambiaron. Los JAR siguen saliendo en `target/` de la
raíz (`directorio.programas`). Los SQL están en `sql/` (raíz). Rutas abajo relativas a `src/main/java/es/uclm/go/`
de cada módulo.

- `server/`: `Sala` (cerrojo único, toda la lógica de sala), `GameSession` (una partida), `ClientHandler`
  (cola de salida + hilos virtuales, sobre un `CanalLineas`: `CanalSocket` para TCP, `CanalWebSocket` para el
  navegador), `GoServer`, `ServidorWeb` (HTTP propio: cliente web, descargas y `/ws`, con `PeticionHttp` y
  `SaludoWebSocket`), `Planificador` (tareas con el cerrojo), `GuardadorPartidas`
  (BBDD en segundo plano), `BotResidente`, `ColaEmparejamiento`, `ConfiguracionServidor`, `ServidorSinVentana`.
- `server/datos/`: `ConexionBD` (pool HikariCP), `RepositorioMySQL`, `RepositorioMemoria` (tests).
- `client/`: `Conexion` (+ `ClienteGo` en `client/gui`, que reconecta solo), ventanas `LoginFrame`,
  `SalaFrame`, `PartidaRedFrame`, `PartidaLocalFrame`.
- `common/model/`: reglas (`GoRules`, `GameState`, `Reloj`, `ControlTiempo`, `Handicap`).
- `common/ia/`: `IAMonteCarlo` (MCTS con RAVE, árbol compartido), `Analisis`, `Gtp`, `EstimadorMuertas`.
- `common/gui/`: `BoardPanel` + `AspectoTablero` (dibujo y caché), `Sonidos`, `Preferencias`,
  `RepeticionDialog` (con revisión por IA), `BarraProbabilidad`, `GraficaProbabilidad`.
- `common/protocol/`: `Protocol` (comandos y capacidades), `Mensaje`, `Sgf`.
- `sql/` (raíz): `juego_go.sql` (crea todo), `actualizar_v2.sql` (migración idempotente), `consultas_demo.sql`.
