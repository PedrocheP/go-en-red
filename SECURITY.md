# Seguridad

## Versiones con soporte

Solo se corrigen fallos de seguridad en la **última versión publicada** (ver [Releases](../../releases)).

## Cómo avisar de un fallo de seguridad

**No abras un issue público.** Usa el aviso privado de GitHub: pestaña *Security* →
*Report a vulnerability* ([enlace directo](../../security/advisories/new)). Cuenta qué has encontrado,
cómo reproducirlo y en qué versión. Recibirás respuesta en unos días; cuando esté corregido, se
publicará una versión nueva y se reconocerá tu aviso, si quieres.

## Qué protege el juego y qué no

- **Contraseñas**: el servidor nunca las guarda; guarda un hash PBKDF2 con sal por jugador.
- **Cifrado**: la conexión puede ir cifrada con TLS 1.3 (`--tls` o `--tls=obligatorio`). El
  certificado es autofirmado, así que el cliente se fía de la huella que ve la primera vez y avisa si
  cambia (como SSH). **Sin TLS, la contraseña viaja sin cifrar**: en un servidor accesible desde
  internet, usa `--tls=obligatorio`.
- **Abusos**: hay límites de conexiones, de longitud de línea y de mensajes (ver `ConfiguracionServidor`).

## Si montas tu propio servidor

- **Cambia la contraseña de MySQL.** La de desarrollo (`go_app` / `GoUclm_2026`, en
  `sql/juego_go.sql` y `db.properties`) es pública porque está en este repositorio. Cámbiala en
  MySQL y en `servidor.properties` (`db.contrasena`) o en `GO_DB_CONTRASENA`. El servidor avisa al
  arrancar si la usa con MySQL en otra máquina.
- No expongas el puerto de MySQL (3306) a internet: solo el del juego (5000 por defecto).
- Activa el TLS y guarda bien `go-servidor.p12`, que lleva la clave privada del certificado.
