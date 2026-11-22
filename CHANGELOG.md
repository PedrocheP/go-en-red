# Cambios

Lo importante de cada versión de Go en red. El formato sigue [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/)
y las versiones, [Versionado Semántico](https://semver.org/lang/es/).
Las notas de cada release de GitHub salen de la sección de su versión (ver `.github/workflows/release.yml`).

## [Sin publicar]

## [3.2.0] - 2026-11-22

Cierre y pulido (Fase 13).

### Añadido
- **Cliente web: historial y repetición.** Botón «Historial» en la sala (últimas 50 partidas) y pantalla de repetición
  jugada a jugada (inicio, atrás, reproducir, adelante, final, barra, velocidad y teclado), con las mismas reglas que
  `ReproductorPartida` y cruce con Java (`repeticiones-cruce.json`).
- **Casilla «Sonido»** en la partida en red del cliente de escritorio (también para espectadores); se recuerda.
- **PROXY protocol** (v1 y v2) en el puerto del juego, apagado por defecto (`--proxy-protocol`, `GO_PROXY_PROTOCOL`,
  `proxy.protocol`): detrás de `tailscale funnel --tcp ... --proxy-protocol 2`, el servidor sabe la IP de cada jugador
  de escritorio y el límite de contraseñas incorrectas deja de ser común a todos. La cabecera solo se acepta si
  llega del propio equipo o de una red privada y, con la opción activa, es obligatoria.
  En el compose de producción, `GO_JUEGO_ESCUCHA=127.0.0.1:` cierra el puerto del juego a la red de casa.

### Corregido
- Servidor lleno: el WebSocket se cierra con la trama de cierre **1013** («reintentar más tarde») en vez de cortarse sin
  más; era la causa real de un test intermitente.
- `ServidorWebTest` (405 con cuerpo) y `AnalisisTest` dejan de ser intermitentes.

## [3.1.0] - 2026-11-21

Jugar desde el navegador y desde el móvil, sin instalar nada (Fase 12).

### Añadido
- **Cliente web** que sirve el propio servidor en `/` (`--web=N`): entrada, sala (jugadores, partidas, retos,
  partida rápida, mirar y «Jugar contra la IA») y partida completa (tablero en canvas, relojes con byo-yomi,
  pasar, rendirse, deshacer, recuento con piedras muertas, revancha, chat y modo espectador). Se maneja con
  ratón, teclado o dedo (un toque señala, «Jugar en…» confirma) y se adapta al ancho del móvil.
- **App instalable (PWA)**: manifiesto, iconos y service worker; se añade a la pantalla de inicio y la pantalla
  de entrada abre sin red. Reconecta sola tras un corte o con el móvil bloqueado y vuelve a la misma partida.
- **WebSocket** en `/ws` del puerto web, con el mismo protocolo de texto (versión 2) que el escritorio: un
  jugador web juega contra los de escritorio y los bots. HTTP/1.1 y WebSocket (RFC 6455) hechos a mano, sin
  bibliotecas; comprobación de `Origin`, límites de tamaño y de tiempo, y `X-Forwarded-For` solo desde el proxy.
- La página de descarga pasa a `/descargas/`; la raíz es el cliente web.
- Pruebas del cliente web: 124 tests de Node (`node --test`) lanzados desde `./mvnw test`, y un cruce con las
  reglas, el reloj y el protocolo de Java para que las dos versiones no se separen.

### Cambiado
- En producción el puerto web solo se abre al propio equipo (`127.0.0.1:8080`): se entra por Tailscale Funnel,
  que pone el HTTPS. Así no se puede jugar por `ws://` sin cifrar ni falsear `X-Forwarded-For` desde la red de casa.
- `ClientHandler` trabaja sobre una interfaz `CanalLineas` (TCP o WebSocket); la `Sala` no cambia.
- Las líneas con saltos de línea dentro se rechazan con `ERROR` también por TCP.

### Corregido
- Revisión de la fase (código y seguridad): desbordamiento con fragmentos enormes en el WebSocket, `Origin` con
  otro puerto del mismo host, retos de jugadores que ya se habían ido y salto a la sala al reconectar con la
  partida abierta. Dos tests intermitentes (`AnalisisTest`, `JugadorWebTest`).

## [3.0.1] - 2026-11-21

Listo para jugar por internet desde un servidor en casa (Fase 11).

### Añadido
- **Servidor de producción** (`docker-compose.produccion.yml`): servidor + MySQL con contraseñas propias
  en `.env`, TLS obligatorio, reinicio automático y copia de seguridad diaria de la base de datos.
- **Página de descarga** que sirve el propio servidor (`--web=N`, `GO_WEB_PUERTO`): lista los instaladores
  con su suma SHA-256 y explica cómo conectarse (`puerto.publico` para el puerto que ven los jugadores).
- Guía para montar todo en un homelab con Tailscale y Funnel (`docs/homelab.md`).

### Cambiado
- El cliente propone por defecto el servidor del homelab (`homelab.tail1dedbc.ts.net`, puerto 10000,
  conexión cifrada) en vez de `localhost`; sigue recordando el último servidor usado.

## [3.0.0] - 2026-11-18

Más IA y aspecto de proyecto profesional (fases 6 a 10 del plan).

### Añadido
- **Instaladores con Java incluido** (jpackage): `.msi` para Windows (sin permisos de administrador),
  `.dmg` para Mac (Apple Silicon), `.deb` y `.tar.gz` para Linux. Quien los instala no necesita Java.
- **Releases automáticas**: al subir un tag `vX.Y.Z`, GitHub Actions construye los instaladores en
  Windows, Mac y Linux y los publica junto con los JAR y sus sumas SHA-256.
- **Icono propio** en las ventanas y los instaladores, dibujado con código (`IconoPrograma`).
- Versión del programa visible: «Acerca de» en la ventana de entrada, `--version` en el cliente y en
  el servidor, en el título de la ventana del servidor y en la orden `version` de GTP.
- **Nivel Experta**: red neuronal propia de 9x9 (6 bloques de 64 filtros, estilo AlphaGo Zero) entrenada
  en Python con PyTorch y calculada en Java puro, con búsqueda PUCT. Gana 25 de 30 partidas a Difícil
  (Elo medido con un torneo: `docs/torneo-ia.md`). Bot residente `IA·Experta`.
- Calidad medida en cada `verify` y en la CI: cobertura mínima con JaCoCo, SpotBugs y Checkstyle.
- **Licencia doble MIT o Apache-2.0**, aviso del software de terceros (`TERCEROS.md`, también dentro de
  los JAR y de los instaladores), guía para contribuir, código de conducta, política de seguridad y
  plantillas de issues y pull requests.
- Web del proyecto lista para GitHub Pages (`web/`), con descargas según el sistema del visitante.
- El servidor avisa al arrancar si usa la contraseña de MySQL de desarrollo con la base de datos en
  otra máquina.

### Cambiado
- El proyecto pasa a ser Maven multimódulo: `go-core`, `go-ui`, `go-servidor`, `go-cliente` y `go-informes`.

## [2.0] - 2026-11-17

La práctica, ampliada (fases 1 a 5 del plan).

### Añadido
- Juego online: relojes (tiempo principal y byo-yomi), reconexión automática sin perder la partida,
  revancha, deshacer, hándicap, retos directos, partida rápida emparejada por Elo y ranking por Elo.
- IA: varios hilos, barra de quién va ganando, territorio estimado, pista, revisión de partidas,
  bots residentes en el servidor y GTP (Go Text Protocol).
- Aspecto del tablero, animaciones, sonidos y preferencias que se recuerdan.
- Ventana del servidor con las partidas en directo, la actividad y el pool de MySQL.
- JAR ejecutables, configuración externa (`servidor.properties`, variables `GO_*`), servidor sin
  ventana, Docker, SGF y conexión cifrada opcional (TLS 1.3) por el mismo puerto.
- Integración continua en GitHub Actions con MySQL y ventanas; README con capturas y diagrama.

### Cambiado
- Servidor: pool de conexiones (HikariCP), registro con Logback, cola de salida por cliente con hilos
  virtuales, la base de datos fuera del cerrojo de la sala y límites contra abusos.
- Protocolo versionado: saludo `HELLO` con la versión.

## [1.0] - 2026-11-05

La versión entregada de la práctica (tag `v1.0-entrega`): Go cliente-servidor en Java con Swing,
sockets y MySQL; sala con chat, partidas en red con espectadores, IA Monte Carlo y estadísticas.

[Sin publicar]: https://github.com/PedrocheP/go-en-red/compare/v3.0.0...HEAD
[3.0.0]: https://github.com/PedrocheP/go-en-red/compare/v2.0-fase5...v3.0.0
[2.0]: https://github.com/PedrocheP/go-en-red/compare/v1.0-entrega...v2.0-fase5
[1.0]: https://github.com/PedrocheP/go-en-red/releases/tag/v1.0-entrega
