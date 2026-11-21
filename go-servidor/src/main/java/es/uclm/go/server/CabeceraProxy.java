package es.uclm.go.server;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.ProtocolException;
import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * La cabecera del <b>PROXY protocol</b> (versiones 1 y 2, la especificación de HAProxy): la que un
 * reenvío TCP como {@code tailscale funnel --tcp ... --proxy-protocol 2} pone delante de la conexión
 * para decir de qué IP viene de verdad el jugador. Va antes de todo lo demás (antes del saludo TLS
 * o del {@code HELLO}).
 * <p>
 * Se lee lo justo, ni un byte más: lo que viene detrás se queda en el flujo para el motor TLS o el
 * lector de líneas. Es estricta: si algo no cuadra, se lanza {@link ProtocolException} y la conexión
 * se cierra. Las direcciones tienen que venir escritas con números; nunca se pregunta al DNS.
 * <p>
 * Esta clase solo sabe leer: decidir si se le hace caso (la conexión viene del proxy) es cosa de
 * {@link GoServer}.
 */
final class CabeceraProxy {

    // Constantes
    /** La versión 1 empieza por este texto. */
    private static final String PREFIJO_V1 = "PROXY ";
    /** La versión 1 ocupa como mucho 107 bytes, con el "\r\n" final (lo dice la especificación). */
    static final int LONGITUD_MAXIMA_V1 = 107;
    /** Los 12 bytes con los que empieza la versión 2. */
    private static final byte[] FIRMA_V2 = {
        0x0D, 0x0A, 0x0D, 0x0A, 0x00, 0x0D, 0x0A, 0x51, 0x55, 0x49, 0x54, 0x0A
    };
    /** Firma, versión y orden, familia y longitud: lo fijo de la versión 2. */
    private static final int LONGITUD_FIJA_V2 = 16;
    /**
     * Lo que se admite detrás de lo fijo en la versión 2: las direcciones (36 bytes con IPv6) y algún
     * TLV opcional. Tailscale no pone ninguno; más que esto se considera un abuso y se rechaza sin leerlo.
     */
    static final int LONGITUD_MAXIMA_V2 = 512;
    private static final int VERSION_2 = 0x2;
    private static final int ORDEN_LOCAL = 0x0;
    private static final int ORDEN_PROXY = 0x1;
    private static final int FAMILIA_SIN_ESPECIFICAR = 0x00;
    private static final int FAMILIA_TCP4 = 0x11;
    private static final int FAMILIA_TCP6 = 0x21;
    private static final int BYTES_IPV4 = 4;
    private static final int BYTES_IPV6 = 16;
    private static final int BYTES_PUERTOS = 4;
    private static final int PUERTO_MAXIMO = 65_535;
    private static final int MASCARA_BYTE = 0xFF;
    private static final int MASCARA_NIBBLE = 0x0F;
    private static final int ASCII_IMPRIMIBLE_DESDE = 0x20;
    private static final int ASCII_IMPRIMIBLE_HASTA = 0x7E;

    private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");
    /** Solo dígitos hexadecimales, ":" y "." (IPv4 al final): sin corchetes ni zona ("%eth0"). */
    private static final Pattern IPV6 = Pattern.compile("[0-9A-Fa-f:.]{2,45}");
    private static final Pattern PUERTO = Pattern.compile("\\d{1,5}");

    // Constructores
    /** Clase de utilidades: no se crean objetos de ella. */
    private CabeceraProxy() {
    }

    // Metodos
    /**
     * Lee la cabecera del principio de la conexión.
     *
     * @param entrada lo que llega por la conexión (sin búfer, para no leer de más; con plazo, ver
     *                {@link EntradaConPlazo})
     * @return la IP de origen del jugador, o vacío si la cabecera dice que no la hay (versión 1
     *         {@code UNKNOWN}, versión 2 {@code LOCAL} o sin familia): entonces vale la de la conexión
     * @throws ProtocolException si no empieza por una cabecera, está mal formada o es demasiado grande
     * @throws EOFException      si la conexión se cierra a media cabecera
     * @throws IOException       si falla la lectura o se acaba el plazo
     */
    static Optional<InetAddress> leer(InputStream entrada) throws IOException {
        int primero = leerByte(entrada);
        if (primero == PREFIJO_V1.charAt(0)) {
            return leerV1(entrada);
        }
        if (primero == FIRMA_V2[0]) {
            return leerV2(entrada);
        }
        throw new ProtocolException("La conexión no empieza por una cabecera PROXY.");
    }

    /** Versión 1, de texto: "PROXY TCP4 origen destino puertoOrigen puertoDestino\r\n". */
    private static Optional<InetAddress> leerV1(InputStream entrada) throws IOException {
        StringBuilder linea = new StringBuilder(LONGITUD_MAXIMA_V1);
        linea.append(PREFIJO_V1.charAt(0));
        while (true) {
            int c = leerByte(entrada);
            if (c == '\r') {
                break;
            }
            if (c < ASCII_IMPRIMIBLE_DESDE || c > ASCII_IMPRIMIBLE_HASTA) {
                throw new ProtocolException("Cabecera PROXY v1 con caracteres no válidos.");
            }
            linea.append((char) c);
            if (linea.length() > LONGITUD_MAXIMA_V1 - 2) {
                throw new ProtocolException("Cabecera PROXY v1 demasiado larga.");
            }
        }
        if (leerByte(entrada) != '\n') {
            throw new ProtocolException("La cabecera PROXY v1 no termina en \\r\\n.");
        }
        String texto = linea.toString();
        if (!texto.startsWith(PREFIJO_V1)) {
            throw new ProtocolException("La conexión no empieza por una cabecera PROXY.");
        }
        String[] partes = texto.split(" ", -1);
        if (partes.length >= 2 && partes[1].equals("UNKNOWN")) {
            return Optional.empty();   // el proxy no sabe de dónde viene: lo que haya detrás se ignora
        }
        if (partes.length != 6) {
            throw new ProtocolException("Cabecera PROXY v1 mal formada.");
        }
        boolean v4 = switch (partes[1]) {
            case "TCP4" -> true;
            case "TCP6" -> false;
            default -> throw new ProtocolException("Cabecera PROXY v1 con un protocolo desconocido.");
        };
        InetAddress origen = direccionV1(partes[2], v4);
        direccionV1(partes[3], v4);   // el destino no se usa, pero también tiene que estar bien
        puertoV1(partes[4]);
        puertoV1(partes[5]);
        return Optional.of(origen);
    }

    private static InetAddress direccionV1(String texto, boolean v4) throws ProtocolException {
        try {
            if (v4 && IPV4.matcher(texto).matches()) {
                return Inet4Address.ofLiteral(texto);
            }
            if (!v4 && texto.indexOf(':') >= 0 && IPV6.matcher(texto).matches()) {
                return Inet6Address.ofLiteral(texto);
            }
        } catch (IllegalArgumentException e) {
            // no es una IP: como si no cuadrara el patrón
        }
        throw new ProtocolException("Cabecera PROXY v1 con una dirección no válida.");
    }

    private static void puertoV1(String texto) throws ProtocolException {
        if (!PUERTO.matcher(texto).matches() || Integer.parseInt(texto) > PUERTO_MAXIMO) {
            throw new ProtocolException("Cabecera PROXY v1 con un puerto no válido.");
        }
    }

    /** Versión 2, binaria: firma, versión y orden, familia, longitud y las direcciones. */
    private static Optional<InetAddress> leerV2(InputStream entrada) throws IOException {
        byte[] fija = new byte[LONGITUD_FIJA_V2];
        fija[0] = FIRMA_V2[0];
        leerTodo(entrada, fija, 1, LONGITUD_FIJA_V2 - 1);
        if (!Arrays.equals(fija, 0, FIRMA_V2.length, FIRMA_V2, 0, FIRMA_V2.length)) {
            throw new ProtocolException("La conexión no empieza por una cabecera PROXY.");
        }
        int versionYOrden = fija[12] & MASCARA_BYTE;
        int familia = fija[13] & MASCARA_BYTE;
        int longitud = ((fija[14] & MASCARA_BYTE) << 8) | (fija[15] & MASCARA_BYTE);
        int orden = versionYOrden & MASCARA_NIBBLE;
        if (versionYOrden >> 4 != VERSION_2 || (orden != ORDEN_LOCAL && orden != ORDEN_PROXY)) {
            throw new ProtocolException("Cabecera PROXY v2 con una versión u orden desconocidos.");
        }
        if (longitud > LONGITUD_MAXIMA_V2) {
            throw new ProtocolException("Cabecera PROXY v2 demasiado grande (" + longitud + " bytes).");
        }
        byte[] resto = new byte[longitud];
        leerTodo(entrada, resto, 0, longitud);
        if (orden == ORDEN_LOCAL || familia == FAMILIA_SIN_ESPECIFICAR) {
            return Optional.empty();   // conexión del propio proxy (una comprobación de salud, por ejemplo)
        }
        int bytesIp = switch (familia) {
            case FAMILIA_TCP4 -> BYTES_IPV4;
            case FAMILIA_TCP6 -> BYTES_IPV6;
            default -> throw new ProtocolException("Cabecera PROXY v2 con una familia no admitida: " + familia);
        };
        if (longitud < 2 * bytesIp + BYTES_PUERTOS) {
            throw new ProtocolException("Cabecera PROXY v2 demasiado corta para sus direcciones.");
        }
        return Optional.of(InetAddress.getByAddress(Arrays.copyOf(resto, bytesIp)));   // sin DNS
    }

    private static int leerByte(InputStream entrada) throws IOException {
        int c = entrada.read();
        if (c < 0) {
            throw new EOFException("La conexión se ha cerrado a media cabecera PROXY.");
        }
        return c;
    }

    private static void leerTodo(InputStream entrada, byte[] destino, int desde, int cuantos) throws IOException {
        if (entrada.readNBytes(destino, desde, cuantos) < cuantos) {
            throw new EOFException("La conexión se ha cerrado a media cabecera PROXY.");
        }
    }
}
