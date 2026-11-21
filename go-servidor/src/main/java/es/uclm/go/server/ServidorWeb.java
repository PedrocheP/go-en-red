package es.uclm.go.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import es.uclm.go.common.protocol.VersionPrograma;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * Página de descarga del juego: un servidor HTTP pequeño y opcional (puerto aparte del juego) que enseña
 * los instaladores que haya en una carpeta (por defecto {@code descargas/}), con su tamaño y su suma
 * SHA-256 si junto a ellos está {@code SHA256SUMS.txt}. Sirve para que un amigo se baje el programa
 * sin que el repositorio de GitHub sea público. No ofrece nada que no esté directamente en esa carpeta.
 */
public final class ServidorWeb {

    // Constantes
    private static final Logger LOG = LoggerFactory.getLogger(ServidorWeb.class);
    private static final String SUMAS = "SHA256SUMS.txt";
    private static final String RUTA_DESCARGAS = "/descargas/";
    private static final int PARADA_ESPERA_S = 1;
    private static final int KIB = 1024;

    /** Un fichero que se ofrece: nombre, tamaño en bytes y suma SHA-256 (vacía si no se conoce). */
    record Archivo(String nombre, long bytes, String sha256) {
    }

    // Atributos
    private final int puertoSolicitado;
    private final Path carpeta;
    private final int puertoJuego;
    private HttpServer http;

    // Constructores
    /**
     * @param puerto      puerto HTTP (0 = uno libre, para los tests)
     * @param carpeta     carpeta con los instaladores
     * @param puertoJuego puerto del juego, que se muestra en las instrucciones
     */
    public ServidorWeb(int puerto, Path carpeta, int puertoJuego) {
        this.puertoSolicitado = puerto;
        this.carpeta = carpeta;
        this.puertoJuego = puertoJuego;
    }

    // Metodos
    /** Abre el puerto y empieza a atender. */
    public void iniciar() throws IOException {
        http = HttpServer.create(new InetSocketAddress(puertoSolicitado), 0);
        http.createContext("/", this::atender);
        http.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        http.start();
        LOG.info("Página de descarga en el puerto {} (instaladores en {})", getPuerto(), carpeta.toAbsolutePath());
    }

    /** Cierra el puerto. */
    public void detener() {
        if (http != null) {
            http.stop(PARADA_ESPERA_S);
            http = null;
        }
    }

    private void atender(HttpExchange e) throws IOException {
        try (e) {
            if (!e.getRequestMethod().equals("GET") && !e.getRequestMethod().equals("HEAD")) {
                responder(e, 405, "text/plain; charset=utf-8", "Método no permitido".getBytes(StandardCharsets.UTF_8));
                return;
            }
            String ruta = e.getRequestURI().getPath();
            if (ruta.equals("/")) {
                String host = nombreDelHost(e.getRequestHeaders().getFirst("Host"));
                byte[] cuerpo = pagina(listar(), host, puertoJuego).getBytes(StandardCharsets.UTF_8);
                responder(e, 200, "text/html; charset=utf-8", cuerpo);
            } else if (ruta.startsWith(RUTA_DESCARGAS)) {
                enviarArchivo(e, ruta.substring(RUTA_DESCARGAS.length()));
            } else {
                responder(e, 404, "text/plain; charset=utf-8", "No encontrado".getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    /** Solo se sirve lo que aparece en la lista (ficheros sueltos de la carpeta): nada de rutas con «..». */
    private void enviarArchivo(HttpExchange e, String nombre) throws IOException {
        for (Archivo a : listar()) {
            if (a.nombre().equals(nombre)) {
                Path fichero = carpeta.resolve(nombre);
                e.getResponseHeaders().set("Content-Type", tipo(nombre));
                e.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + nombre + "\"");
                boolean cabecera = e.getRequestMethod().equals("HEAD");
                e.sendResponseHeaders(200, cabecera ? -1 : a.bytes());
                if (!cabecera) {
                    try (InputStream in = Files.newInputStream(fichero); OutputStream out = e.getResponseBody()) {
                        in.transferTo(out);
                    }
                }
                return;
            }
        }
        responder(e, 404, "text/plain; charset=utf-8", "No encontrado".getBytes(StandardCharsets.UTF_8));
    }

    private static void responder(HttpExchange e, int codigo, String tipo, byte[] cuerpo) throws IOException {
        e.getResponseHeaders().set("Content-Type", tipo);
        boolean cabecera = e.getRequestMethod().equals("HEAD");
        e.sendResponseHeaders(codigo, cabecera ? -1 : cuerpo.length);
        if (!cabecera) {
            try (OutputStream out = e.getResponseBody()) {
                out.write(cuerpo);
            }
        }
    }

    /** @return los ficheros de la carpeta (sin SHA256SUMS.txt ni los ocultos), por orden alfabético */
    List<Archivo> listar() {
        List<Archivo> lista = new ArrayList<>();
        if (!Files.isDirectory(carpeta)) {
            return lista;
        }
        Map<String, String> sumas = leerSumas(carpeta.resolve(SUMAS));
        try (Stream<Path> s = Files.list(carpeta)) {
            s.filter(Files::isRegularFile).sorted().forEach(p -> {
                Path hoja = p.getFileName();
                String nombre = hoja == null ? "" : hoja.toString();
                if (!nombre.isEmpty() && !nombre.startsWith(".") && !nombre.equals(SUMAS)) {
                    try {
                        lista.add(new Archivo(nombre, Files.size(p), sumas.getOrDefault(nombre, "")));
                    } catch (IOException ex) {
                        LOG.warn("No se puede leer {}: {}", p, ex.getMessage());
                    }
                }
            });
        } catch (IOException ex) {
            LOG.warn("No se puede listar {}: {}", carpeta, ex.getMessage());
        }
        return lista;
    }

    /** Lee un SHA256SUMS.txt (líneas «suma  nombre» o «suma *nombre»); si no existe, vacío. */
    static Map<String, String> leerSumas(Path fichero) {
        Map<String, String> sumas = new HashMap<>();
        if (!Files.isRegularFile(fichero)) {
            return sumas;
        }
        try {
            for (String linea : Files.readAllLines(fichero, StandardCharsets.UTF_8)) {
                String[] partes = linea.trim().split("\\s+", 2);
                if (partes.length == 2 && partes[0].matches("[0-9a-fA-F]{64}")) {
                    sumas.put(partes[1].replaceFirst("^\\*", ""), partes[0].toLowerCase(Locale.ROOT));
                }
            }
        } catch (IOException ex) {
            LOG.warn("No se puede leer {}: {}", fichero, ex.getMessage());
        }
        return sumas;
    }

    /** La dirección que ha escrito el visitante, sin el puerto: «homelab.ts.net:8080» → «homelab.ts.net». */
    static String nombreDelHost(String cabecera) {
        if (cabecera == null || cabecera.isBlank()) {
            return "";
        }
        String h = cabecera.trim();
        if (h.startsWith("[")) {
            int fin = h.indexOf(']');
            return fin > 0 ? h.substring(0, fin + 1) : "";
        }
        int dos = h.indexOf(':');
        return dos >= 0 ? h.substring(0, dos) : h;
    }

    /** @return el tipo MIME según la extensión */
    static String tipo(String nombre) {
        String n = nombre.toLowerCase(Locale.ROOT);
        if (n.endsWith(".txt")) {
            return "text/plain; charset=utf-8";
        }
        if (n.endsWith(".pdf")) {
            return "application/pdf";
        }
        return "application/octet-stream";
    }

    /** @return el nombre legible de lo que es cada instalador, o "" si no se reconoce */
    static String descripcion(String nombre) {
        String n = nombre.toLowerCase(Locale.ROOT);
        if (n.endsWith(".msi")) {
            return "Windows (instalador)";
        } else if (n.endsWith(".dmg")) {
            return "macOS con chip Apple (disco)";
        } else if (n.endsWith(".deb")) {
            return "Ubuntu 24.04 / Debian 13 (paquete)";
        } else if (n.endsWith(".tar.gz")) {
            return "Linux (comprimido, sirve en cualquier distribución)";
        } else if (n.endsWith("servidor.jar")) {
            return "Servidor (JAR, para quien monte el suyo)";
        } else if (n.endsWith("cliente.jar")) {
            return "Cliente (JAR, necesita Java 25)";
        }
        return "";
    }

    /** @return la página HTML */
    static String pagina(List<Archivo> archivos, String host, int puertoJuego) {
        StringBuilder sb = new StringBuilder(4 * KIB);
        sb.append("<!DOCTYPE html><html lang=\"es\"><head><meta charset=\"utf-8\">")
                .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
                .append("<title>Go en red: descargas</title><style>")
                .append("body{font-family:system-ui,sans-serif;max-width:46rem;margin:2rem auto;padding:0 1rem;")
                .append("line-height:1.5;color:#222}h1{margin-bottom:0}small,.suma{color:#666}")
                .append(".suma{font:0.75rem monospace;word-break:break-all}table{border-collapse:collapse;width:100%}")
                .append("td{padding:.5rem;border-bottom:1px solid #ddd;vertical-align:top}")
                .append("code{background:#eee;padding:0 .3rem}</style></head><body>")
                .append("<h1>Go en red</h1><small>Versión ").append(escapar(VersionPrograma.get()))
                .append("</small><h2>Descargar</h2>");
        if (archivos.isEmpty()) {
            sb.append("<p>Todavía no hay instaladores publicados en este servidor.</p>");
        } else {
            sb.append("<table>");
            for (Archivo a : archivos) {
                sb.append("<tr><td><a href=\"").append(RUTA_DESCARGAS).append(escapar(a.nombre())).append("\">")
                        .append(escapar(a.nombre())).append("</a><br><small>").append(escapar(descripcion(a.nombre())))
                        .append("</small>");
                if (!a.sha256().isEmpty()) {
                    sb.append("<br><span class=\"suma\">SHA-256: ").append(a.sha256()).append("</span>");
                }
                sb.append("</td><td>").append(a.bytes() / (KIB * KIB) + 1).append(" MB</td></tr>");
            }
            sb.append("</table>");
        }
        sb.append("<h2>Cómo jugar</h2><ol><li>Instala el programa y ábrelo.</li>")
                .append("<li>En la ventana de entrada escribe el servidor");
        if (!host.isEmpty()) {
            sb.append(" <code>").append(escapar(host)).append("</code>");
        }
        sb.append(", el puerto <code>").append(puertoJuego)
                .append("</code> y marca «Conexión cifrada».</li>")
                .append("<li>Elige un nombre y una contraseña: la cuenta se crea la primera vez.</li></ol>")
                .append("<h2>Avisos</h2><ul><li><b>Windows:</b> el instalador no está firmado y saldrá «Windows ")
                .append("protegió tu PC»: pulsa <i>Más información</i> y luego <i>Ejecutar de todas formas</i>.</li>")
                .append("<li><b>macOS:</b> si no se abre, clic derecho sobre el programa → <i>Abrir</i>.</li>")
                .append("<li>La primera vez que te conectes, el programa recuerda la huella del servidor; si ")
                .append("cambia, te avisará.</li></ul></body></html>");
        return sb.toString();
    }

    private static String escapar(String texto) {
        return texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    // Getters
    /** @return el puerto en el que escucha (el real, aunque se pidiera 0) */
    public int getPuerto() {
        return http == null ? puertoSolicitado : http.getAddress().getPort();
    }
}
