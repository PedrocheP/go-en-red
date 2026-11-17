# Go en red

Juego del Go cliente-servidor en Java 25 (Swing + sockets + MySQL), hecho para las Prácticas 3-4-5
de Programación (UCLM) y ampliado después.

- **Rama `siguiente-nivel`**: la versión ampliada (en desarrollo).
- **Tag `v1.0-entrega`**: la versión entregada de la práctica, tal cual se defiende.

> ¿Retomas el trabajo? Lee primero **[CLAUDE.md](CLAUDE.md)**: estado, reglas y siguientes pasos.

## Qué tiene

- Partidas en red con espectadores, chat, reconexión automática (60 s de margen), revancha,
  deshacer, hándicap, retos directos y partida rápida por Elo.
- Relojes con tiempo principal y byo-yomi japonés.
- IA Monte Carlo (MCTS con RAVE y patrones, multihilo): modo automático, pista, barra de quién va
  ganando, territorio estimado y revisión de partidas con los errores graves marcados.
- Bots residentes en el servidor (IA·Fácil, IA·Normal, IA·Difícil) siempre disponibles.
- Estadísticas, ranking por % de victorias y por Elo, historial y repeticiones; exportar/abrir SGF.
- Servidor con ventana (partidas en directo, actividad, pool de MySQL) o sin ventana / en Docker.
- Conexión cifrada opcional (TLS 1.3) con certificado autofirmado que se crea solo; el cliente
  recuerda la huella del servidor y avisa si cambia.
- Integración continua en GitHub Actions (todos los tests, con MySQL y ventanas).

## Cómo se ejecuta

Requisitos: Java 25 y MySQL 8 con la base de datos creada por `src/main/resources/sql/juego_go.sql`
(si ya existía de la versión 1, ejecutar además `sql/actualizar_v2.sql`).

```sh
./mvnw package -DskipTests      # crea target/go-servidor.jar y target/go-cliente.jar
./servidor.sh                   # servidor con ventana (servidor.bat en Windows)
./servidor.sh --sin-ventana     # sin ventana
./cliente.sh                    # cliente (cliente.bat en Windows)
```

Configuración del servidor: `java -jar target/go-servidor.jar --ayuda`, o copiar
`servidor.properties.ejemplo` como `servidor.properties`.

Con Docker (servidor + MySQL): `docker compose --profile servidor up -d`.

Conexión cifrada: arrancar el servidor con `--tls` (o `--tls=obligatorio`) y marcar «Conexión
cifrada» al entrar. La primera vez se crea `go-servidor.p12`; su huella sale en la ventana del
servidor (y en el registro) para compararla con la que recuerda el cliente.

## Más documentación

- [docs/protocolo.md](docs/protocolo.md): el protocolo de red, versión 2.
- `Instrucciones_Go_en_red.pdf`: instrucciones de la entrega (versión 1).
- Tests: `./mvnw test`.
