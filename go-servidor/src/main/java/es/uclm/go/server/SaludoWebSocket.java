package es.uclm.go.server;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;

/**
 * El saludo con el que una petición HTTP se convierte en WebSocket (RFC 6455, sección 4): qué tiene
 * que traer la petición, la respuesta 101 y de quién es la conexión de verdad cuando llega a
 * través del proxy (Tailscale Funnel).
 * <p>
 * Para aceptarlo hace falta {@code GET} en HTTP/1.1, {@code Upgrade: websocket},
 * {@code Connection: upgrade}, la versión 13 y una {@code Sec-WebSocket-Key} de 16 bytes en Base64.
 * Si viene {@code Origin} (lo ponen siempre los navegadores), su host y su puerto tienen que ser
 * los de {@code Host}: así una página de otro sitio (o de otro puerto del mismo) no puede abrir el
 * WebSocket desde el navegador de un jugador. Si no viene, no es un navegador (un programa o los
 * tests) y se admite.
 */
final class SaludoWebSocket {

    // Constantes
    /** Lo que se añade a la clave del cliente para calcular la respuesta (lo fija el RFC). */
    static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    /** La única versión del protocolo WebSocket que hay. */
    static final String VERSION = "13";
    /** Bytes que tiene la clave del cliente, ya sin el Base64. */
    private static final int BYTES_CLAVE = 16;
    private static final int PUERTO_HTTP = 80;
    private static final int PUERTO_HTTPS = 443;
    private static final int SIN_PUERTO = -1;

    /**
     * Por qué no se acepta un saludo.
     *
     * @param codigo     el código HTTP de la respuesta
     * @param motivo     el texto que se envía
     * @param cabeceras  cabeceras que añadir a la respuesta (como {@code Sec-WebSocket-Version})
     */
    record Rechazo(int codigo, String motivo, Map<String, String> cabeceras) {
    }

    // Constructores
    private SaludoWebSocket() {
        // solo métodos estáticos
    }

    // Metodos
    /**
     * Comprueba que una petición a {@code /ws} es un saludo de WebSocket que se puede aceptar.
     *
     * @param p la petición
     * @return null si vale; si no, la respuesta que hay que darle
     */
    static Rechazo comprobar(PeticionHttp p) {
        if (!p.getMetodo().equals("GET")) {
            return new Rechazo(405, "Método no permitido.", Map.of("Allow", "GET"));
        }
        if (!p.getVersion().equals("HTTP/1.1")) {
            return new Rechazo(400, "El WebSocket necesita HTTP/1.1.", Map.of());
        }
        if (!contieneToken(p.getCabecera("Upgrade"), "websocket")
                || !contieneToken(p.getCabecera("Connection"), "upgrade")) {
            return new Rechazo(426, "Esta dirección es para conectarse por WebSocket.",
                    Map.of("Upgrade", "websocket"));
        }
        if (!VERSION.equals(p.getCabecera("Sec-WebSocket-Version"))) {
            return new Rechazo(426, "Solo se admite la versión " + VERSION + " de WebSocket.",
                    Map.of("Sec-WebSocket-Version", VERSION));
        }
        if (!claveValida(p.getCabecera("Sec-WebSocket-Key"))) {
            return new Rechazo(400, "Falta Sec-WebSocket-Key o no es válida.", Map.of());
        }
        if (!origenPermitido(p.getCabecera("Origin"), p.getCabecera("Host"))) {
            return new Rechazo(403, "El WebSocket solo se puede abrir desde la página de este servidor.", Map.of());
        }
        return null;
    }

    /**
     * @param clave la {@code Sec-WebSocket-Key} del cliente (ya comprobada)
     * @return la respuesta 101 que da paso al WebSocket, lista para enviar
     */
    static byte[] respuesta(String clave) {
        return ("HTTP/1.1 101 Switching Protocols\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Accept: " + aceptacion(clave) + "\r\n"
                + "\r\n").getBytes(StandardCharsets.ISO_8859_1);
    }

    /**
     * @param clave la {@code Sec-WebSocket-Key} del cliente
     * @return la {@code Sec-WebSocket-Accept}: Base64(SHA-1(clave + GUID))
     */
    static String aceptacion(String clave) {
        try {
            byte[] resumen = MessageDigest.getInstance("SHA-1")
                    .digest((clave + GUID).getBytes(StandardCharsets.ISO_8859_1));
            return Base64.getEncoder().encodeToString(resumen);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Este Java no tiene SHA-1.", e);
        }
    }

    /** @return si la clave es Base64 de 16 bytes exactos (si se repite la cabecera, no lo es) */
    static boolean claveValida(String clave) {
        if (clave == null) {
            return false;
        }
        try {
            return Base64.getDecoder().decode(clave).length == BYTES_CLAVE;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * @param valor el de una cabecera que es una lista separada por comas («keep-alive, Upgrade»)
     * @param token lo que se busca, sin distinguir mayúsculas
     * @return si está en la lista
     */
    static boolean contieneToken(String valor, String token) {
        if (valor == null) {
            return false;
        }
        for (String parte : valor.split(",")) {
            if (parte.strip().toLowerCase(Locale.ROOT).equals(token)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param origen el {@code Origin} de la petición (null si no ha venido)
     * @param host   el {@code Host} de la petición
     * @return si se puede abrir el WebSocket: sin Origin, o con uno http/https del mismo host y puerto.
     *         El navegador no escribe el puerto en ninguno de los dos cuando es el de siempre de su
     *         esquema (80 o 443): detrás de Funnel llegan «https://homelab...ts.net» y «homelab...ts.net»
     */
    static boolean origenPermitido(String origen, String host) {
        if (origen == null) {
            return true;
        }
        URI uri;
        try {
            uri = new URI(origen);
        } catch (URISyntaxException e) {
            return false;   // también si se repite la cabecera: «a, b» no es una dirección
        }
        String esquema = uri.getScheme();
        String suHost = uri.getHost();
        if (esquema == null || suHost == null
                || !(esquema.equalsIgnoreCase("http") || esquema.equalsIgnoreCase("https"))) {
            return false;   // «null» (un fichero local, un marco aislado), extensiones...
        }
        String nuestro = ServidorWeb.nombreDelHost(host);
        if (nuestro.isEmpty() || !suHost.equalsIgnoreCase(nuestro)) {
            return false;
        }
        int porDefecto = esquema.equalsIgnoreCase("https") ? PUERTO_HTTPS : PUERTO_HTTP;
        int suPuerto = uri.getPort() == SIN_PUERTO ? porDefecto : uri.getPort();
        int nuestroPuerto = puertoDelHost(host);
        return suPuerto == (nuestroPuerto == SIN_PUERTO ? porDefecto : nuestroPuerto);
    }

    /** @return el puerto escrito en la cabecera Host («localhost:8080» → 8080), o -1 si no lo lleva o no vale */
    static int puertoDelHost(String host) {
        String h = host.strip();
        int corchete = h.lastIndexOf(']');
        int dos = h.lastIndexOf(':');
        if (dos < 0 || dos < corchete || (corchete < 0 && dos != h.indexOf(':'))) {
            return SIN_PUERTO;   // sin puerto (o una IPv6 sin corchetes, que no es un Host válido)
        }
        try {
            int puerto = Integer.parseInt(h.substring(dos + 1));
            return puerto >= 0 && puerto <= 0xFFFF ? puerto : SIN_PUERTO;
        } catch (NumberFormatException e) {
            return SIN_PUERTO;
        }
    }

    /**
     * La dirección del jugador, que la Sala usa para limitar las contraseñas incorrectas. Detrás de
     * Funnel todos llegan desde el proxy, así que, si la conexión viene de una dirección local
     * (bucle, red privada: el proxy o Docker), vale el último valor de {@code X-Forwarded-For}, que
     * es el que ha puesto el proxy. A una conexión de fuera no se le hace caso: lo podría inventar.
     *
     * @param remota    de dónde viene la conexión
     * @param reenviada la cabecera {@code X-Forwarded-For} (null si no ha venido)
     * @return la IP del jugador, siempre una dirección escrita con números
     */
    static String direccionDelJugador(InetAddress remota, String reenviada) {
        String propia = remota.getHostAddress();
        if (reenviada == null || !esDelProxy(remota)) {
            return propia;
        }
        String ultima = reenviada.substring(reenviada.lastIndexOf(',') + 1).strip();
        InetAddress ip = literal(ultima);
        return ip == null ? propia : ip.getHostAddress();
    }

    /**
     * @return si la dirección es de este equipo o de una red privada (10/8, 172.16/12, 192.168/16: la
     *         de Docker, por ejemplo). Las de Tailscale (100.64/10 y fd7a:115c:a1e0::/48) no: son de
     *         otros equipos, que entran sin pasar por el proxy
     */
    static boolean esDelProxy(InetAddress a) {
        return a.isLoopbackAddress() || a.isSiteLocalAddress();
    }

    /**
     * Lee una IP escrita con números, sin preguntar nunca al DNS. Admite «1.2.3.4», «1.2.3.4:5678»,
     * «2001:db8::1», «[2001:db8::1]» y «[2001:db8::1]:5678».
     *
     * @return la dirección, o null si no es una IP
     */
    static InetAddress literal(String texto) {
        String t = texto;
        if (t.startsWith("[")) {
            int fin = t.indexOf(']');
            if (fin < 0) {
                return null;
            }
            t = t.substring(1, fin);
        } else if (t.indexOf(':') > 0 && t.indexOf(':') == t.lastIndexOf(':')) {
            t = t.substring(0, t.indexOf(':'));   // IPv4 con puerto
        }
        try {
            return InetAddress.ofLiteral(t);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
