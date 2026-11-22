# Montar el servidor de Go en un homelab

Guía para dejar el juego funcionando 24 horas en un ordenador de casa (una VM con Debian o Ubuntu Server
basta: 2 cores, 3 GB de RAM y 30 GB de disco). Todo es gratis.

## 1. Preparar la máquina (una vez)

1. **Docker**: instala Docker Engine y el plugin Compose (<https://docs.docker.com/engine/install/>) y
   añade tu usuario al grupo `docker` (`sudo usermod -aG docker $USER`, y vuelve a entrar).
2. **Tailscale** (gratis, sin tarjeta): `curl -fsSL https://tailscale.com/install.sh | sh` y
   `sudo tailscale up`. Así el equipo tiene un nombre fijo (por ejemplo `homelab`) y una IP `100.x`,
   y no hace falta abrir puertos en el router.
3. **SSH desde tu portátil** (opcional, cómodo): una entrada `Host homelab` en `~/.ssh/config`.

## 2. Subir el juego

Desde la carpeta `Go/` del portátil (el homelab no necesita `git` ni acceso al repositorio privado):

```sh
git archive HEAD --prefix=./ pom.xml mvnw Dockerfile docker-compose.produccion.yml .env.ejemplo \
    calidad docker go-core go-ui go-servidor go-cliente go-informes sql .mvn \
    | ssh homelab 'mkdir -p ~/go && cd ~/go && tar x'
```

## 3. Contraseñas

En el homelab, en `~/go`:

```sh
cp .env.ejemplo .env
nano .env     # cambia GO_MYSQL_ROOT_CONTRASENA y GO_DB_CONTRASENA (openssl rand -base64 18)
```

El `.env` nunca se sube a git. Sin él (o con alguna contraseña vacía) Compose se niega a arrancar.

## 4. Arrancar

```sh
mkdir -p descargas
docker compose -f docker-compose.produccion.yml up -d --build
docker compose -f docker-compose.produccion.yml logs -f servidor
```

La primera vez compila el servidor dentro de Docker (varios minutos en una máquina modesta). Arranca
solo cuando MySQL está listo y se reinicia solo si el ordenador se reinicia.

En los registros sale la **huella SHA-256 del certificado**: es la que verá el cliente la primera vez que
se conecte. El certificado se guarda en `certificado/` y se conserva aunque se recree el contenedor; no lo
borres o todos los jugadores recibirán el aviso de «certificado cambiado».

Qué se publica: el juego en el puerto **5000** (solo cifrado, TLS obligatorio), la página web en el
**8080** (`/`: el cliente web; `/descargas/`: los instaladores) **solo para el propio homelab**
(`127.0.0.1:8080`: desde fuera se entra por Funnel, sección 8, que le pone el HTTPS) y nada más; MySQL no
sale del contenedor. El 8080 no se abre a la red de casa porque por ahí se podría jugar por `ws://` sin
cifrar (la contraseña viajaría en claro) y, como el servidor se fía del `X-Forwarded-For` que llega desde
una red privada (así ve la IP de verdad detrás del proxy), cualquiera de la red podría inventarse la suya
y saltarse el límite de contraseñas incorrectas. Para mirar la página desde el propio homelab:
`curl http://localhost:8080/`.

## 5. Ofrecer los instaladores

Con `gh auth login` hecho (en el portátil, porque el repositorio es privado):

```sh
docker/produccion/descargas.sh v3.2.0        # baja los instaladores de la release a ./descargas
scp descargas/* homelab:go/descargas/        # y los sube al homelab
```

La página `https://homelab.<tu-red>.ts.net/descargas/` (sección 8) los muestra con su suma SHA-256. No hace
falta reiniciar nada.

## 6. Copias de seguridad

El contenedor `go-copias` hace una copia comprimida de la base de datos cada día en `~/go/copias`
(se conservan 14 días; `GO_COPIAS_DIAS` en `.env` lo cambia). Para restaurar una:

```sh
gunzip -c copias/juego_go-AAAA-MM-DD_HHMM.sql.gz \
  | docker exec -i go-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" juego_go'
```

Las copias están en el mismo disco que los datos: de vez en cuando cópialas a otro sitio
(`scp -r homelab:go/copias .`). Vigila el espacio con `df -h /` (el disco de 30 GB se amplía desde Proxmox).

## 7. Jugar

- **Con Tailscale** (amigos de confianza): cada uno instala Tailscale con su cuenta y tú le compartes la
  máquina (panel de Tailscale → *Share*). En el cliente: servidor `homelab`, puerto `5000`, «Conexión cifrada».
  Con el PROXY protocol activado (sección 8, paso 6) el 5000 ya no se abre: puerto `10000` (también por la tailnet).
- **Desde el navegador o el móvil** (lo más cómodo, sin instalar nada): abrir
  `https://homelab.<tu-red>.ts.net/` (Funnel, sección siguiente). Es el cliente web, una app instalable (PWA):
  «Instalar aplicación» o «Añadir a pantalla de inicio». Juega con los de escritorio y con los bots en la misma sala.
  Solo funciona por HTTPS (el navegador no abre `wss://` con certificados autofirmados), por eso va por Funnel y
  no por `http://homelab:8080/`, que está cerrado a la red.
- **Cualquiera, sin Tailscale**: Tailscale Funnel (sección siguiente): se baja el instalador de la página
  pública (`https://homelab.<tu-red>.ts.net/descargas/`) y juega en `homelab.<tu-red>.ts.net`, puerto `10000`, con «Conexión cifrada».

## 8. Tailscale Funnel: la página web en internet

Funnel da una URL pública con HTTPS (`https://homelab.<tu-red>.ts.net`) sin abrir puertos. Gratis.

1. En el panel de Tailscale (<https://login.tailscale.com/admin>): **DNS → HTTPS Certificates → Enable**.
2. En **Access controls**, el atributo `funnel` debe estar permitido para tu equipo
   (en la política por defecto, para los miembros de la red: `"nodeAttrs": [{"target": ["autogroup:member"], "attr": ["funnel"]}]`).
3. En el homelab, la página web: `sudo tailscale funnel --bg 8080`
   (queda en `https://homelab.<tu-red>.ts.net`; las descargas, en `/descargas/`).
4. En el homelab, el juego: `sudo tailscale funnel --bg --tcp 10000 tcp://localhost:5000`
   (queda en `homelab.<tu-red>.ts.net` puerto **10000**, reenviado tal cual; el cifrado TLS del juego va
   por dentro, así que sigue siendo «Conexión cifrada» con la huella del servidor).
5. Ver el estado: `tailscale funnel status`. Quitarlo todo: `sudo tailscale funnel reset`.
6. **La IP de cada jugador de escritorio (PROXY protocol, recomendado)**. Sin esto, todos los que entran
   por el 10000 llegan desde `172.18.0.1` y comparten el límite de 5 contraseñas incorrectas por minuto:
   un gracioso que falle 5 veces deja a todos sin poder entrar durante un minuto. En el homelab, en `~/go`:

   ```sh
   printf 'GO_PROXY_PROTOCOL=si\nGO_JUEGO_ESCUCHA=127.0.0.1:\n' >> .env     # las dos líneas, a la vez
   sudo tailscale funnel --bg --tcp 10000 --proxy-protocol 2 tcp://localhost:5000
   docker compose -f docker-compose.produccion.yml up -d                       # recrea el servidor
   ```

   `GO_PROXY_PROTOCOL=si` hace que el servidor exija la cabecera PROXY (con la IP de verdad) delante de
   cada conexión al juego; `GO_JUEGO_ESCUCHA=127.0.0.1:` (con los dos puntos) cierra el 5000 a la red de
   casa, porque el servidor se fía de la cabecera que llega de una red privada y cualquiera de la red de
   casa podría inventarse una. Desde entonces se juega solo por el 10000 (internet y tailnet). Entre el
   segundo y el tercer comando los de escritorio no pueden entrar (unos segundos); la web no se entera.
   Si Funnel se queja de que el 10000 ya está configurado: `sudo tailscale funnel --tcp 10000 off` y repetir.
   En los registros (`logs -f servidor`) sale `PROXY protocol activado` y, al entrar alguien, su IP pública.
   Para volver atrás: quitar las dos líneas de `.env`, `sudo tailscale funnel --bg --tcp 10000
   tcp://localhost:5000` y `up -d` otra vez.

Funnel solo permite los puertos 443, 8443 y 10000 desde fuera.

### Qué hace Funnel con las conexiones (comprobado el 21/11/2026, Tailscale 1.104.7)

- **Web (443 → 8080)**: Funnel quita el TLS y reenvía HTTP/1.1 desde `127.0.0.1` (dentro de Docker, el servidor
  ve `172.18.0.1`, red privada, que cuenta como proxy). Conserva `Host`, y añade `X-Forwarded-For` (**un solo
  valor: la IP pública del visitante**; si el visitante manda el suyo, Funnel lo **pisa**, así que no se puede
  falsear), `X-Forwarded-Host` y `X-Forwarded-Proto: https`. Desde la tailnet llega la IP `100.x` del equipo.
  El WebSocket (`wss://homelab.<red>.ts.net/ws`) pasa sin problemas: 101, HELLO, PING/PONG y cierre 1000, también
  desde Chromium (la política `connect-src 'self'` lo permite). `Origin` ajeno → 403.
- **Juego (10000 → 5000)**: reenvío TCP crudo (el TLS del juego llega intacto), pero **sin ninguna cabecera**: el
  servidor ve todo desde `127.0.0.1`/`172.18.0.1`, así que el límite de contraseñas incorrectas «por IP» es
  común a todos los jugadores de escritorio que entran por Funnel. Desde fuera de la tailnet hace falta
  mandar el nombre en el SNI del TLS (los relés de Funnel lo usan para encaminar): un cliente sin SNI es cortado.
- **PROXY protocol**: `tailscale funnel --tcp 10000 --proxy-protocol 2 tcp://localhost:5000` (también `1`)
  pone delante de cada conexión la IP del jugador. El servidor la entiende desde la versión 3.2
  (`--proxy-protocol` / `GO_PROXY_PROTOCOL`, apagado por defecto; ver el paso 6 y `docs/protocolo.md`). El
  reenvío del 10000 escucha también en las IP de la tailnet (`100.110.120.21:10000`), así que por ahí entra
  también quien use Tailscale. Activado en el homelab el 21/11/2026: el registro enseña `desde 100.88.198.73` (un equipo de la
  tailnet) donde antes salía `172.18.0.1`.
- Cambiar la configuración de Funnel pide `sudo` (o `sudo tailscale set --operator=$USER` una vez).

## 9. Actualizar

Repite el paso 2 (se sobrescribe el código, no el `.env` ni los datos) y
`docker compose -f docker-compose.produccion.yml up -d --build`. Si cambias el cliente web, sube `VERSION` en
`web/sw.js` para que los móviles renueven lo guardado. Con una release nueva, repite el paso 5 con su tag. Para fijar la dirección que propone el cliente
nuevo, cambia `servidor-por-defecto.properties` (`go-cliente`) antes de generar la release.

## Avisos para los jugadores

- El instalador de Windows no está firmado: «Windows protegió tu PC» → *Más información* → *Ejecutar de todas formas*.
- En macOS: clic derecho → *Abrir* la primera vez.
- Al conectarse por primera vez, el cliente recuerda la huella del servidor; si cambia, avisa.
