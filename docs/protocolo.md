# Protocolo de Go en red — versión 2

Cliente y servidor hablan por TCP (puerto 5000 por defecto) con **una línea de texto UTF-8 por
mensaje**, terminada en `\n`. Se puede probar a mano con `nc localhost 5000`. El navegador usa el
mismo protocolo por un **WebSocket** en el puerto de la página web (ver la sección 0 bis).

```
COMANDO|campo1|campo2|...
```

- Los campos van separados por `|`. Solo el **último** campo puede contener `|` (el texto de un
  `CHAT`, por ejemplo): el receptor lo vuelve a unir.
- Las **listas** van en un solo campo: elementos separados por `;` y los datos de cada elemento
  por `,`. Ejemplo: `PLAYERS|ana,SALA;luis,JUGANDO`.
- Los decimales se escriben siempre con punto y un decimal (`7.5`).
- Las coordenadas son `x|y` desde 0, con (0,0) en la esquina de arriba a la izquierda.
- Colores: `NEGRA`, `BLANCA` (y `VACIA` para "nadie", por ejemplo en un empate).
- Una línea de más de 4096 caracteres cierra la conexión.

La implementación está en `common/protocol/Protocol.java` (comandos y constantes) y
`Mensaje.java` (lectura y escritura de líneas).

## 0. Conexión cifrada (opcional)

Si el servidor tiene TLS activado (`--tls`, `tls=si` o `tls=obligatorio`), el cliente puede
cifrar la conexión con **TLS 1.3** por el **mismo puerto**: el servidor mira el primer byte que
llega. Un saludo TLS empieza siempre por `0x16`; un cliente en claro, por la `H` de `HELLO`.
Una vez cifrada, por dentro va exactamente el mismo protocolo de texto.

- El certificado del servidor es **autofirmado** (`go-servidor.p12`, se crea con `keytool` si no
  existe). El cliente no comprueba quién lo firma sino su **huella SHA-256**: la recuerda la
  primera vez y, si otro día es distinta, no se conecta sin preguntar (como SSH).
- Con `tls=obligatorio`, a un cliente en claro se le contesta
  `ERROR|Este servidor solo admite conexiones cifradas…` y se cierra la conexión.
- El primer byte (y el saludo TLS) tiene que llegar en 10 s; si no, se cierra.

Implementación: `common/protocol/Tls.java`, `server/CertificadoServidor.java`,
`GoServer.distinguirTls()`, `client/Conexion.java` y `client/VerificadorHuella.java`.

### Detrás de un reenvío TCP: PROXY protocol (opcional, apagado por defecto)

Un reenvío TCP como `tailscale funnel --tcp 10000 tcp://localhost:5000` entrega las conexiones
tal cual, pero todas llegan desde el propio equipo (`127.0.0.1`, o `172.18.0.1` dentro de Docker):
el servidor no sabe la IP del jugador y el límite de contraseñas incorrectas «por dirección» sería
uno solo para todos. Con `--proxy-protocol` (o `proxy.protocol=si`, o `GO_PROXY_PROTOCOL=si`) el
reenvío (`tailscale funnel ... --proxy-protocol 2`) pone delante de cada conexión la cabecera del
[PROXY protocol de HAProxy](https://www.haproxy.org/download/2.9/doc/proxy-protocol.txt) con la IP
de origen, y el servidor la usa como dirección del jugador:

```
Proxy → S   PROXY TCP4 203.0.113.7 172.18.0.2 51234 5000\r\n      (versión 1, texto)
Proxy → S   0D 0A 0D 0A 00 0D 0A 51 55 49 54 0A 21 11 00 0C …     (versión 2, binaria)
C → S       luego, lo de siempre: el saludo TLS (0x16) o HELLO en claro
```

- La cabecera va **antes del primer byte** que decide si la conexión es TLS, y se lee exacta (ni un
  byte más), así que TLS y en claro funcionan igual que sin proxy.
- Se admiten la **versión 1** (`TCP4`, `TCP6`, `UNKNOWN`; 107 bytes como mucho) y la **versión 2**
  (`PROXY` con TCP sobre IPv4 o IPv6, y `LOCAL`; 512 bytes como mucho detrás de los 16 fijos, los
  TLV se saltan). Con `UNKNOWN` o `LOCAL` vale la dirección de la conexión. Las IP tienen que venir
  escritas con números (nunca se pregunta al DNS); cualquier otra cosa (UDP, sockets de UNIX, campos
  de más o de menos, puertos fuera de rango) se rechaza.
- Toda la cabecera tiene que llegar en **10 s** (plazo total: mandarla byte a byte no lo alarga).
- **Seguridad**: con la opción activa, la cabecera es **obligatoria** y solo se acepta si la
  conexión viene de este equipo o de una red privada (el reenvío o Docker), como el
  `X-Forwarded-For` del WebSocket. Una conexión de fuera, una sin cabecera o con una cabecera mal
  formada, cortada o demasiado grande se cierra sin contestar: nadie puede inventarse su IP. Quien
  quiera jugar tiene que entrar por el reenvío (en el homelab, el puerto 10000). Sin la opción, una
  línea `PROXY …` es un mensaje desconocido más y no cambia la dirección.
- Como la red privada cuenta como el proxy, el puerto del juego no debe estar abierto a la red de
  casa con la opción activa: en el compose de producción, `GO_JUEGO_ESCUCHA=127.0.0.1:`.

Implementación: `server/CabeceraProxy.java` (lectura), `GoServer.prepararConexion()` (cuándo se le
hace caso) y `server/EntradaConPlazo.java` (plazo total).

## 0 bis. Desde el navegador: WebSocket

El cliente web se conecta por WebSocket (RFC 6455) a **`/ws` del puerto de la página web**
(`--web=8080`), no al del juego: un navegador solo abre `wss://` con un certificado de confianza, y
el autofirmado del juego no lo es. Detrás de Tailscale Funnel la dirección es
`wss://homelab.tail1dedbc.ts.net/ws` (Funnel pone el certificado y pasa el WebSocket en claro al
8080); en el propio equipo, `ws://localhost:8080/ws`.

- **Un mensaje de texto = una línea**, sin el `\n` final. Por dentro va exactamente el mismo
  protocolo: lo primero, `HELLO|2`; luego `LOGIN`, el latido `PING`/`PONG` cada 10 s, etc. Para
  el servidor, un jugador web es un cliente más (juega con los de escritorio y con los bots, vuelve
  a su partida si se le corta y cuenta para el máximo de 500 conexiones).
- **Saludo**: `GET /ws` en HTTP/1.1 con `Upgrade: websocket`, `Connection: Upgrade`,
  `Sec-WebSocket-Version: 13` y una `Sec-WebSocket-Key` (16 bytes en Base64). El servidor contesta
  `101 Switching Protocols` con `Sec-WebSocket-Accept`. Si falta algo: `426` (sin `Upgrade`, o con
  otra versión, y entonces lleva `Sec-WebSocket-Version: 13`), `400` (clave mala, HTTP/1.0) o `405`
  (otro método). Las cabeceras tienen que llegar en 10 s.
- **Origin**: si viene (los navegadores lo ponen siempre), su host y su puerto tienen que ser los de
  `Host` (sin puerto escrito, el de siempre del esquema: 80 o 443); si no, `403`. Así una página de
  otro sitio, o de otro puerto del mismo, no puede abrir el WebSocket desde el navegador de un
  jugador. Sin `Origin` (un programa, los tests) se admite.
- **Tramas**: solo de texto, en UTF-8 válido; las del cliente, siempre con máscara. Se admiten
  mensajes en varios fragmentos. Hasta **16 KiB** por mensaje y, en texto, 4096 caracteres.
  Un mensaje con `\r` o `\n` dentro recibe `ERROR` (como una línea mala por TCP) y la conexión
  sigue.
- **Cierres** que envía el servidor: `1000` cuando termina él (tras `BYE`, una versión antigua, el
  tiempo sin noticias) o en respuesta al cierre del cliente, que contesta con el mismo código;
  `1002` trama mal hecha (sin máscara, bits reservados, control partido...), `1003` mensaje binario,
  `1007` texto que no es UTF-8, `1009` mensaje demasiado grande. Si el servidor está lleno, envía
  `ERROR|El servidor está lleno…` y corta la conexión.
- **Ping y pong**: a un ping del WebSocket se contesta con un pong (si llegan varios seguidos, solo
  al último). El servidor no envía pings propios: el latido es el `PING` del protocolo.
- Cerrar el WebSocket (o que se corte) es como cortarse por TCP: si estaba jugando, se le espera
  60 s. Para irse a propósito, `BYE` antes de cerrar.
- **Dirección del jugador** (la sala limita las contraseñas incorrectas por IP): si la conexión
  llega desde este equipo o una red privada (el proxy de Funnel, Docker), vale el último valor de
  `X-Forwarded-For`; si llega de fuera, la cabecera no se mira (la podría inventar cualquiera). Por
  eso, en producción el puerto web solo se abre al propio equipo (`127.0.0.1:8080`, ver
  `docs/homelab.md`): si se abriera a la red de casa, cualquiera de ella podría inventársela.

Prueba rápida: abrir `http://localhost:8080/` (el cliente web) o, con
[websocat](https://github.com/vi/websocat), `websocat ws://localhost:8080/ws` y escribir `HELLO|2`.

El cliente web (`web/conexion.js`) hace lo mismo que el de escritorio: `HELLO|2` y `LOGIN` nada más abrirse el
socket, `PING` cada 10 s y, si no llega nada en 30 s o el socket se cierra sin que él haya enviado `BYE`, vuelve a
conectar y a entrar con el mismo nombre y contraseña (esperas de 0,5 s que se duplican hasta 8 s, durante
30 s + 60 s). Al volver a la pestaña o recuperar la red comprueba la conexión con un `PING`.

El cliente web lleva su propia copia del protocolo y de las reglas en JavaScript (`web/protocolo.js`,
`reglas.js`, `reloj.js`, `recuento.js`). Para que no se separen de Java, `go-servidor/src/test/js/*-cruce.json`
(los escribe `es.uclm.go.web.GeneradorCruce` con semillas fijas) fijan lo que dan `Protocol`, `GoRules`, `Reloj` y
`ScoreCalculator`, y los tests de Node comprueban que el JavaScript da lo mismo.

Implementación: `server/ServidorWeb.java` (la ruta y la entrega a `GoServer.atender`),
`server/SaludoWebSocket.java` (saludo, Origin, `X-Forwarded-For`) y `server/CanalWebSocket.java`
(tramas).

## 1. Saludo y versiones

Lo **primero** que envía el cliente es su versión del protocolo:

```
C → S   HELLO|2
S → C   HELLO|2|RELOJ,RECONEXION,REVANCHA,HANDICAP,RETO,RAPIDA,DESHACER
```

La respuesta lleva la versión del servidor y sus **capacidades** (lo opcional que admite), para
que un cliente pueda saber qué puede usar sin subir la versión.

| Caso | Respuesta del servidor |
|---|---|
| Cliente de la versión 1 (empieza por `LOGIN`, sin saludar) | `LOGIN_ERROR|Tu programa es de una versión anterior…` y cierra |
| Otra versión (`HELLO|1`, `HELLO|3`…) | `ERROR|El servidor usa la versión 2…` y cierra |
| `PING` antes del saludo | `PONG` (el latido no espera al saludo) |
| Segundo `HELLO` | `ERROR|Ya has enviado el saludo.` |

## 2. Entrar

```
C → S   LOGIN|nombre|contraseña
S → C   LOGIN_OK|nombre
S → C   LOGIN_ERROR|motivo
```

Si el nombre no existe, se registra con esa contraseña (y llega además un `INFO` de bienvenida).
Nombres: de 1 a 20 letras, números o `_`. Tras 5 contraseñas incorrectas en un minuto desde una
misma dirección, se bloquea un minuto.

Al entrar, y cada vez que cambia algo, todos reciben las listas:

```
PLAYERS|nombre,estado;...                 estado: SALA, JUGANDO o MIRANDO
GAMES|id,negras,blancas,tamaño,estado,principal,byoyomi,periodos,handicap;...
                                          estado: ESPERANDO, JUGANDO o RECUENTO
```

## 3. Crear una partida, unirse y mirar

```
C → S   CREATE|tamaño|komi|color[|principal|byoyomi|periodos[|handicap]]
C → S   JOIN|id
C → S   WATCH|id
C → S   LEAVE
```

- `tamaño`: 9, 13 o 19. `komi`: de 0 a 50 en múltiplos de 0.5.
- `color`: `NEGRA`, `BLANCA` o `AZAR`.
- Tiempo (opcional, los tres a la vez): segundos de tiempo principal (máx. 3 h), segundos de cada
  periodo de byo-yomi (máx. 300) y número de periodos (máx. 20). Sin ellos, o con `0|0|0`: sin
  límite.
- `handicap` (opcional): piedras de ventaja de las negras, 0 o de 2 a 9. Con hándicap empiezan
  las blancas.

Cuando llega el rival, los dos reciben:

```
START|id|tamaño|komi|negras|blancas|papel|principal|byoyomi|periodos|handicap
```

`papel` es `NEGRA`, `BLANCA` o `ESPECTADOR`. Quien llega a mirar (o un jugador que vuelve tras un
corte) recibe `START` y a continuación **todas las jugadas hechas** (`MOVED`, `PASSED`,
`SCORING`, `RESUMED`), y si está en recuento, `DEAD` y los `ACCEPTED`; con tiempo, un `CLOCK`.

## 4. Jugar

```
C → S   MOVE|x|y              S → todos   MOVED|color|x|y
C → S   PASS                  S → todos   PASSED|color
C → S   RESIGN                            (termina: GAME_OVER)
                              S → él      INVALID|motivo
```

`INVALID` solo lo recibe quien intentó la jugada. Motivos: `CASILLA_OCUPADA`, `SUICIDIO`, `KO`,
`NO_ES_TU_TURNO`, `FUERA_DEL_TABLERO`, `PARTIDA_NO_EN_JUEGO`.

### Relojes (capacidad `RELOJ`)

Tras `START` y tras cada jugada o pase, si la partida tiene límite de tiempo:

```
CLOCK|enMarcha|principalN|periodosN|relojN|principalB|periodosB|relojB
```

- `enMarcha`: de quién corre el tiempo (`VACIA` = de nadie: recuento o terminada).
- Por cada color (negras y luego blancas), en milisegundos: tiempo principal que le queda,
  periodos de byo-yomi que le quedan y lo que marca su reloj (el tiempo principal o, en
  byo-yomi, lo que queda del periodo actual).

El cliente pone en hora su copia con cada `CLOCK` y entre medias cuenta él solo. El servidor es
quien decide: si a alguien se le acaba el tiempo, la partida termina por `TIEMPO` aunque no
envíe nada. En byo-yomi, jugar antes de que acabe el periodo lo conserva entero.

### Deshacer (capacidad `DESHACER`)

```
C → S   UNDO              pide deshacer su última jugada o pase (antes de que juegue el rival)
S → rival   UNDO|color
C → S   UNDO              (el rival) lo concede
C → S   UNDO_DECLINE      (el rival) lo rechaza; jugar también es rechazarlo
S → todos   UNDONE|color  se vuelve a la posición anterior; le toca otra vez a color
S → él      UNDO_DECLINE
```

La jugada deshecha no se guarda en la base de datos ni la ve quien llegue después.

## 5. Recuento

Tras dos pases seguidos:

```
S → todos   SCORING
C → S   MARK|x|y      marca o desmarca como muerto el grupo de esa casilla
S → todos   DEAD|x,y;x,y;...     la lista completa (anula las aceptaciones)
C → S   ACCEPT        S → todos   ACCEPTED|color
C → S   RESUME        S → todos   RESUMED       se sigue jugando
```

Cuando aceptan los dos, termina por `PUNTOS`.

## 6. Fin de la partida

```
GAME_OVER|ganador|motivo|puntosNegras|puntosBlancas
```

- `ganador`: `NEGRA`, `BLANCA` o `VACIA` (empate, solo por puntos).
- `motivo`: `PUNTOS`, `ABANDONO`, `TIEMPO` o `DESCONEXION`. Sin puntos, van `0.0|0.0`.

La partida se guarda en segundo plano; al guardarse, los dos jugadores reciben sus `STATS`
nuevas.

### Revancha (capacidad `REVANCHA`)

```
C → S   REMATCH                     cualquiera de los dos jugadores
S → rival   REMATCH|nombre          quien la pide
```

Cuando la piden los dos, empieza otra partida igual (tablero, komi, tiempo y hándicap) con los
colores cambiados; con hándicap, los colores no cambian.

## 7. Reconexión (capacidad `RECONEXION`)

Si a un jugador se le **corta** la conexión (no si envía `BYE`) en mitad de una partida:

```
S → los demás   AWAY|color|segundos      se le esperan 60 s; su reloj sigue corriendo
```

Si vuelve a hacer `LOGIN` a tiempo, recibe `LOGIN_OK`, la partida entera (como un espectador,
pero con su color) y las listas, y los demás reciben `BACK|color`. Si no vuelve, pierde por
`DESCONEXION`. El cliente reintenta solo, con esperas crecientes.

## 8. Retos y partida rápida

```
C → S   CHALLENGE|rival|tamaño|komi|color[|principal|byoyomi|periodos[|handicap]]
S → rival   CHALLENGE|retador|tamaño|komi|colorDelRetador|principal|byoyomi|periodos|handicap
C → S   CHALLENGE_ACCEPT|retador         empieza la partida (START a los dos)
C → S   CHALLENGE_DECLINE|retador
S → retador   CHALLENGE_DECLINE|retado
```

Cada jugador tiene como mucho un reto pendiente; si el retado se pone a jugar o se va, el
retador recibe `CHALLENGE_DECLINE`.

```
C → S   QUICK|tamaño[|principal|byoyomi|periodos]
C → S   QUICK_CANCEL
```

El servidor empareja a quien busca el mismo tablero y tiempo con Elo parecido: al principio
±100, y el margen crece 50 cada 5 s de espera. Komi 7.5, colores al azar, sin hándicap.

## 9. Consultas

```
C → S   STATS        S → C   STATS|partidas|ganadas|perdidas|empatadas|elo
C → S   RANKING      S → C   RANKING|nombre,partidas,ganadas,elo;...      (mínimo 5 partidas)
C → S   HISTORY      S → C   HISTORY|id,fecha,tamaño,miColor,rival,ganador,motivo,ptsN,ptsB,movs,elo,cambio;...
C → S   REPLAY|id    S → C   REPLAY|id|fecha|tamaño|komi|negras|blancas|ganador|motivo|ptsN|ptsB|movimientos|handicap
```

En `REPLAY`, cada movimiento es `color,tipo,x,y,capturas,tiempoMs` (`tipo`: `JUGADA`, `PASE` o
`ABANDONO`; `x` e `y` vacíos si no es una jugada). Un `REPLAY` sin el último campo es una
partida sin hándicap. El cliente web usa las dos consultas para su botón «Historial» (las últimas 50
partidas) y para la repetición jugada a jugada (`repeticion.js`, con las mismas reglas que
`ReproductorPartida`; el cruce `repeticiones-cruce.json` comprueba que no se separan).

## 10. Otros

```
CHAT|texto            C → S: a la sala o a la partida en la que esté (máx. 500 caracteres, 5 cada 3 s)
CHAT|autor|texto      S → C
INFO|texto            avisos para mostrar
ERROR|texto           la petición no se ha podido hacer (la conexión sigue)
PING / PONG           latido cada 10 s; sin noticias en 30 s, la conexión se da por perdida
BYE                   C → S: me voy (si estaba jugando, pierde al instante)
```

## Límites del servidor

| Límite | Valor |
|---|---|
| Clientes a la vez | 500, también los del WebSocket (`ERROR|El servidor está lleno…` y cierra) |
| Longitud de línea | 4096 caracteres (por WebSocket, además, 16 KiB por mensaje) |
| Mensajes pendientes por cliente | 4096 (si no lee, se le desconecta) |
| Contraseñas incorrectas | 5 por minuto y dirección (detrás de un proxy: la de `X-Forwarded-For` o la cabecera PROXY) |
| Chat | 500 caracteres, 5 mensajes cada 3 s |
| Plazo de reconexión | 60 s |
