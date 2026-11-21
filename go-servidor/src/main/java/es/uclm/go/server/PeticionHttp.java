package es.uclm.go.server;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Una petición HTTP/1.x ya leída: la línea de petición (método, ruta y versión) y las cabeceras.
 * Solo lo que necesita {@link ServidorWeb}: no se lee el cuerpo (solo se atienden GET y HEAD) y la
 * conexión se cierra tras cada respuesta. Es estricta con lo que no entiende: cualquier cosa rara
 * es una {@link Incorrecta} (el servidor contesta 400) en vez de intentar adivinar.
 * <p>
 * La línea de petición y las cabeceras juntas no pueden pasar de {@link #MAXIMO_BYTES}. El nombre de
 * las cabeceras no distingue mayúsculas; si una se repite, sus valores se juntan con «, » (así se
 * puede tomar el último valor de {@code X-Forwarded-For}). La ruta llega ya sin la consulta
 * ({@code ?...}) y con los {@code %XX} traducidos (en UTF-8).
 */
final class PeticionHttp {

    // Constantes
    /** Lo más que pueden ocupar la línea de petición y las cabeceras juntas. */
    static final int MAXIMO_BYTES = 8 * 1024;
    /** Líneas vacías que se toleran antes de la petición (RFC 9112, 2.2). */
    private static final int LINEAS_VACIAS_PREVIAS = 2;
    private static final Pattern METODO = Pattern.compile("[A-Z]{1,16}");
    private static final Pattern VERSION = Pattern.compile("HTTP/1\\.[01]");
    /** Caracteres que puede llevar el nombre de una cabecera (un «token» de HTTP). */
    private static final Pattern NOMBRE_CABECERA = Pattern.compile("[!#$%&'*+.^_`|~0-9A-Za-z-]+");
    private static final int BASE_HEX = 16;
    private static final int ANCHO_ESCAPE = 3;   // «%XX»

    /** La petición no se entiende o se pasa de los límites: se contesta con el código que lleva. */
    static final class Incorrecta extends Exception {

        // Constantes
        private static final long serialVersionUID = 1L;

        // Atributos
        private final int codigo;

        // Constructores
        Incorrecta(int codigo, String motivo) {
            super(motivo);
            this.codigo = codigo;
        }

        // Getters
        /** @return el código HTTP de la respuesta (400 casi siempre) */
        int getCodigo() {
            return codigo;
        }
    }

    // Atributos
    private final String metodo;
    private final String ruta;
    private final String version;
    private final Map<String, String> cabeceras;

    // Constructores
    private PeticionHttp(String metodo, String ruta, String version, Map<String, String> cabeceras) {
        this.metodo = metodo;
        this.ruta = ruta;
        this.version = version;
        this.cabeceras = Collections.unmodifiableMap(cabeceras);
    }

    // Metodos
    /**
     * Lee una petición. Se queda esperando hasta que llegan todas las cabeceras (el tiempo máximo lo
     * pone quien da el flujo). No lee nada más allá de la línea vacía que las termina.
     *
     * @param in de dónde se lee (mejor con búfer: se lee byte a byte)
     * @return la petición, o null si la conexión se cierra antes de que llegue nada
     * @throws Incorrecta  si no es una petición HTTP/1.x válida o es demasiado grande
     * @throws IOException si falla la lectura (también si se acaba el tiempo) o se corta a medias
     */
    static PeticionHttp leer(InputStream in) throws IOException, Incorrecta {
        int[] leidos = {0};
        String primera = leerLinea(in, leidos);
        for (int i = 0; primera != null && primera.isEmpty() && i < LINEAS_VACIAS_PREVIAS; i++) {
            primera = leerLinea(in, leidos);
        }
        if (primera == null) {
            if (leidos[0] == 0) {
                return null;   // se ha conectado y se ha ido sin decir nada
            }
            throw new EOFException("La conexión se ha cerrado a mitad de la petición.");
        }
        String[] partes = primera.split(" ", -1);
        if (partes.length != 3 || !METODO.matcher(partes[0]).matches() || !VERSION.matcher(partes[2]).matches()) {
            throw new Incorrecta(400, "Línea de petición incorrecta.");
        }
        String ruta = ruta(partes[1]);
        Map<String, String> cabeceras = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        while (true) {
            String linea = leerLinea(in, leidos);
            if (linea == null) {
                throw new EOFException("La conexión se ha cerrado a mitad de las cabeceras.");
            }
            if (linea.isEmpty()) {
                break;
            }
            anadirCabecera(cabeceras, linea);
        }
        if (partes[2].equals("HTTP/1.1") && !cabeceras.containsKey("Host")) {
            throw new Incorrecta(400, "Falta la cabecera Host.");
        }
        return new PeticionHttp(partes[0], ruta, partes[2], cabeceras);
    }

    /**
     * Lee una línea terminada en «\r\n» (o solo «\n») como ISO-8859-1, que es lo que son las cabeceras.
     *
     * @param leidos lleva la cuenta de los bytes leídos en toda la petición (posición 0)
     * @return la línea sin el salto, o null si se acaba el flujo antes del salto
     */
    private static String leerLinea(InputStream in, int[] leidos) throws IOException, Incorrecta {
        StringBuilder linea = new StringBuilder();
        boolean retorno = false;
        int c;
        while ((c = in.read()) != -1) {
            leidos[0]++;
            if (leidos[0] > MAXIMO_BYTES) {
                throw new Incorrecta(400, "Cabeceras de más de " + MAXIMO_BYTES + " bytes.");
            }
            if (c == '\n') {
                return linea.toString();
            }
            if (retorno || c == 0) {
                throw new Incorrecta(400, "Carácter no permitido en las cabeceras.");
            }
            if (c == '\r') {
                retorno = true;   // solo vale justo antes del «\n»
            } else {
                linea.append((char) c);
            }
        }
        return null;
    }

    /** Añade «Nombre: valor»; si ya estaba, junta los valores con «, ». */
    private static void anadirCabecera(Map<String, String> cabeceras, String linea) throws Incorrecta {
        int dos = linea.indexOf(':');
        if (dos <= 0) {
            throw new Incorrecta(400, "Cabecera sin nombre o sin «:».");
        }
        // Un nombre con espacios (o una línea que empieza por espacio, el antiguo «plegado») no vale
        String nombre = linea.substring(0, dos);
        if (!NOMBRE_CABECERA.matcher(nombre).matches()) {
            throw new Incorrecta(400, "Nombre de cabecera incorrecto.");
        }
        String valor = linea.substring(dos + 1).strip();
        cabeceras.merge(nombre, valor, (antes, nuevo) -> antes + ", " + nuevo);
    }

    /**
     * Saca la ruta del destino de la petición: tiene que empezar por «/»; se quita la consulta y se
     * traducen los {@code %XX}. No se interpreta nada más: «//x» o «/a/../b» se quedan tal cual
     * (el servidor solo atiende rutas exactas, así que no le sirven a nadie para salirse).
     */
    static String ruta(String destino) throws Incorrecta {
        if (!destino.startsWith("/")) {
            throw new Incorrecta(400, "La ruta tiene que empezar por «/».");
        }
        int consulta = destino.indexOf('?');
        String camino = consulta >= 0 ? destino.substring(0, consulta) : destino;
        return decodificar(camino);
    }

    /** Traduce los {@code %XX} (bytes de UTF-8). Un «%» mal escrito o un UTF-8 roto es un error. */
    private static String decodificar(String camino) throws Incorrecta {
        if (camino.indexOf('%') < 0) {
            return camino;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(camino.length());
        for (int i = 0; i < camino.length(); i++) {
            char c = camino.charAt(i);
            if (c != '%') {
                bytes.write(c);   // la línea se ha leído como ISO-8859-1: cada carácter es un byte
                continue;
            }
            if (i + ANCHO_ESCAPE > camino.length()) {
                throw new Incorrecta(400, "«%» incompleto en la ruta.");
            }
            int alto = Character.digit(camino.charAt(i + 1), BASE_HEX);
            int bajo = Character.digit(camino.charAt(i + 2), BASE_HEX);
            if (alto < 0 || bajo < 0) {
                throw new Incorrecta(400, "«%» incorrecto en la ruta.");
            }
            bytes.write(alto * BASE_HEX + bajo);
            i += 2;
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
        } catch (CharacterCodingException e) {
            throw new Incorrecta(400, "La ruta no es UTF-8 válido.");
        }
    }

    /**
     * @param nombre el nombre de la cabecera (da igual en mayúsculas o minúsculas)
     * @return su valor (los repetidos, juntos con «, »), o null si no ha venido
     */
    String getCabecera(String nombre) {
        return cabeceras.get(nombre);
    }

    // Getters
    /** @return el método (GET, HEAD...) */
    String getMetodo() {
        return metodo;
    }

    /** @return la ruta, sin la consulta y con los {@code %XX} traducidos */
    String getRuta() {
        return ruta;
    }

    /** @return «HTTP/1.0» o «HTTP/1.1» */
    String getVersion() {
        return version;
    }

    /** @return todas las cabeceras (sin distinguir mayúsculas en el nombre); no se puede modificar */
    Map<String, String> getCabeceras() {
        return cabeceras;
    }
}
