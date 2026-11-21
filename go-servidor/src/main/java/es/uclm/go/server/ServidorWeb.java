package es.uclm.go.server;

import es.uclm.go.common.protocol.VersionPrograma;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * La parte web del servidor, en un puerto aparte del juego: un HTTP/1.1 mínimo hecho a mano (el
 * {@code HttpServer} del JDK no deja pasar a WebSocket).
 * <ul>
 *   <li>{@code /}: el cliente web ({@code web/index.html} del classpath).</li>
 *   <li>{@code /ws}: el WebSocket por el que juega el navegador ({@link SaludoWebSocket}). Tras el
 *       saludo, la conexión pasa al {@link GoServer} como un {@link CanalWebSocket}: desde ahí es un
 *       cliente más (cuenta para su máximo de conexiones, no para el de esta página, y la cierra
 *       {@link GoServer#detener()}).</li>
 *   <li>{@code /<nombre>}: otro fichero de {@code web/} del classpath, solo si el nombre es de un único
 *       trozo en minúsculas con extensión ({@link #NOMBRE_RECURSO}): así no hay forma de salirse con
 *       «..» ni con «/».</li>
 *   <li>{@code /descargas/}: la página con los instaladores que haya en una carpeta (por defecto
 *       {@code descargas/}), con su tamaño y su suma SHA-256 si junto a ellos está
 *       {@code SHA256SUMS.txt}; {@code /descargas/<fichero>} baja uno de esa lista y nada más.
 *       {@code /descargas} redirige a {@code /descargas/}.</li>
 * </ul>
 * Solo GET y HEAD; una petición por conexión ({@code Connection: close}); las cabeceras tienen que
 * llegar en {@link #PLAZO_PETICION_MS} y ocupar como mucho {@link PeticionHttp#MAXIMO_BYTES}. Cada
 * conexión va en un hilo virtual y se atienden como mucho {@link #MAXIMO_SIMULTANEAS} a la vez (al
 * resto, 503). Todas las respuestas llevan {@code nosniff} y una política de contenido estricta.
 */
public final class ServidorWeb {

    // Constantes
    private static final Logger LOG = LoggerFactory.getLogger(ServidorWeb.class);
    private static final String SUMAS = "SHA256SUMS.txt";
    static final String RUTA_DESCARGAS = "/descargas/";
    static final String RUTA_WEBSOCKET = "/ws";
    private static final String CARPETA_RECURSOS = "web/";
    private static final String INICIO = "index.html";
    /** Nombres de los ficheros de {@code web/} que se sirven: «app.js», «icono-192.png»... */
    static final Pattern NOMBRE_RECURSO = Pattern.compile("[a-z0-9-]+(\\.[a-z0-9]+)+");
    /** Nombres de los instaladores que se ofrecen (sin espacios ni comillas: van en una cabecera). */
    private static final Pattern NOMBRE_DESCARGA = Pattern.compile("[A-Za-z0-9_+-][A-Za-z0-9._+-]*");
    /** Tiempo para que lleguen todas las cabeceras de la petición. */
    static final int PLAZO_PETICION_MS = 10_000;
    /** Conexiones que se atienden a la vez como mucho. */
    static final int MAXIMO_SIMULTANEAS = 256;
    /**
     * Política de contenido: solo lo del propio servidor, nada en línea (ni scripts ni estilos), sin
     * marcos. {@code connect-src 'self'} incluye el WebSocket del mismo origen en los navegadores
     * actuales (CSP 3).
     */
    static final String POLITICA_CONTENIDO = "default-src 'self'; connect-src 'self'; img-src 'self' data:; "
            + "object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'";
    private static final String SIN_CACHE = "no-cache";
    private static final String CACHE_IMAGENES = "public, max-age=86400";
    private static final String TEXTO = "text/plain; charset=utf-8";
    private static final String HTML = "text/html; charset=utf-8";
    private static final int KIB = 1024;
    /** Tras un error, cuánto se sigue leyendo (y tirando) lo que envíe el cliente antes de cerrar. */
    private static final int ESPERA_CIERRE_MS = 500;
    private static final int MAXIMO_DESCARTE = 64 * KIB;
    /** Pausa del aceptador tras un fallo que no es el cierre (sin descriptores libres, por ejemplo). */
    private static final long PAUSA_TRAS_FALLO_MS = 100;
    /** Lo más que se escribe en el registro de una cabecera que ha mandado el cliente. */
    private static final int MAXIMO_EN_REGISTRO = 200;

    /** Un fichero que se ofrece: nombre, tamaño en bytes y suma SHA-256 (vacía si no se conoce). */
    record Archivo(String nombre, long bytes, String sha256) {
    }

    // Atributos
    private final int puertoSolicitado;
    private final Path carpeta;
    private final int puertoJuego;
    private final GoServer juego;
    private final Set<Socket> abiertas = ConcurrentHashMap.newKeySet();
    private int plazoPeticionMs = PLAZO_PETICION_MS;
    private int maximoSimultaneas = MAXIMO_SIMULTANEAS;
    private volatile Semaphore permisos;   // se crea en iniciar()
    private volatile ServerSocket escucha;   // null si no está iniciado

    // Constructores
    /**
     * @param puerto      puerto HTTP (0 = uno libre, para los tests)
     * @param carpeta     carpeta con los instaladores
     * @param puertoJuego puerto del juego, que se muestra en las instrucciones de la página de descarga
     * @param juego       el servidor del juego, que atiende a los que entran por el WebSocket
     */
    public ServidorWeb(int puerto, Path carpeta, int puertoJuego, GoServer juego) {
        this.puertoSolicitado = puerto;
        this.carpeta = carpeta;
        this.puertoJuego = puertoJuego;
        this.juego = Objects.requireNonNull(juego, "juego");
    }

    // Metodos
    /**
     * Abre el puerto y empieza a atender (en un hilo propio: no se queda esperando).
     *
     * @throws IOException si no se puede abrir el puerto (por ejemplo, porque ya está en uso)
     * @throws IllegalStateException si ya estaba iniciado
     */
    public synchronized void iniciar() throws IOException {
        if (escucha != null) {
            throw new IllegalStateException("La página web ya está iniciada.");
        }
        ServerSocket ss = new ServerSocket();
        try {
            ss.setReuseAddress(true);
            ss.bind(new InetSocketAddress(puertoSolicitado));
        } catch (IOException e) {
            ss.close();
            throw e;
        }
        permisos = new Semaphore(maximoSimultaneas);
        escucha = ss;
        int plazo = plazoPeticionMs;
        Thread aceptador = new Thread(() -> aceptar(ss, plazo), "Aceptador de la página web");
        aceptador.setDaemon(true);
        aceptador.start();
        LOG.info("Página web en el puerto {} (instaladores en {})", getPuerto(), carpeta.toAbsolutePath());
    }

    /** Cierra el puerto y corta las conexiones que estén a medias. */
    public synchronized void detener() {
        ServerSocket ss = escucha;
        if (ss == null) {
            return;
        }
        escucha = null;
        try {
            ss.close();   // desbloquea el accept()
        } catch (IOException e) {
            // ya estaba cerrado
        }
        abiertas.forEach(ServidorWeb::cerrar);
    }

    /** Bucle del hilo aceptador: cada conexión, a un hilo virtual; si hay demasiadas, 503. */
    private void aceptar(ServerSocket ss, int plazoMs) {
        while (escucha == ss) {
            try {
                Socket socket = ss.accept();
                if (!permisos.tryAcquire()) {
                    // En un hilo aparte: el cierre con calma no debe parar al aceptador
                    Thread.ofVirtual().name("Web rechazo").start(() -> rechazarPorExceso(socket));
                    continue;
                }
                abiertas.add(socket);
                Thread.ofVirtual().name("Web " + socket.getRemoteSocketAddress()).start(() -> atender(socket, plazoMs));
            } catch (IOException e) {
                if (escucha == ss) {
                    LOG.warn("No se pudo atender una conexión web nueva: {}", e.toString());
                    descansar();   // si el fallo se repite (sin descriptores), sin dar vueltas a toda CPU
                }
            }
        }
    }

    private static void descansar() {
        try {
            Thread.sleep(PAUSA_TRAS_FALLO_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void rechazarPorExceso(Socket socket) {
        try (socket; OutputStream out = socket.getOutputStream()) {
            enviarTexto(out, false, 503, "Demasiadas conexiones; inténtalo dentro de un momento.");
            cerrarConCalma(socket);
        } catch (IOException e) {
            LOG.debug("No se pudo rechazar una conexión web: {}", e.toString());
        }
    }

    /**
     * Lee la petición de una conexión (con un plazo en milisegundos), contesta y la cierra; si es un
     * WebSocket, se la entrega al juego y no la cierra.
     */
    private void atender(Socket socket, int plazoMs) {
        boolean entregada = false;
        try {
            OutputStream salida = new BufferedOutputStream(socket.getOutputStream());
            EntradaConPlazo conPlazo = new EntradaConPlazo(socket, plazoMs);
            // El WebSocket sigue leyendo de aquí: puede haber ya en el búfer bytes de su primera trama
            InputStream entrada = new BufferedInputStream(conPlazo);
            PeticionHttp peticion;
            try {
                peticion = PeticionHttp.leer(entrada);
            } catch (SocketTimeoutException e) {
                enviarTexto(salida, false, 408, "Se ha acabado el tiempo para enviar la petición.");
                cerrarConCalma(socket);
                return;
            } catch (PeticionHttp.Incorrecta e) {
                enviarTexto(salida, false, e.getCodigo(), "Petición incorrecta: " + e.getMessage());
                cerrarConCalma(socket);
                return;
            }
            if (peticion != null && peticion.getRuta().equals(RUTA_WEBSOCKET)) {
                entregada = abrirWebSocket(peticion, socket, conPlazo, entrada, salida);
            } else if (peticion != null) {
                responder(peticion, salida);
            }
            if (peticion != null && !entregada && puedeTraerCuerpo(peticion)) {
                cerrarConCalma(socket);   // el cuerpo no se lee: que el RST no se coma la respuesta
            }
        } catch (IOException e) {
            LOG.debug("Conexión web cortada: {}", e.toString());
        } finally {
            abiertas.remove(socket);   // si se ha entregado, desde ahora la cierra el juego
            permisos.release();
            if (!entregada) {
                cerrar(socket);
            }
        }
    }

    /**
     * Contesta al saludo del WebSocket y, si vale, entrega la conexión al juego: sin el plazo de la
     * petición, con el tiempo sin noticias del juego y con la dirección de verdad del jugador.
     *
     * @return true si se ha entregado (entonces no hay que cerrarla)
     */
    private boolean abrirWebSocket(PeticionHttp p, Socket socket, EntradaConPlazo conPlazo, InputStream entrada,
                                   OutputStream salida) throws IOException {
        SaludoWebSocket.Rechazo rechazo = SaludoWebSocket.comprobar(p);
        String remota = String.valueOf(socket.getRemoteSocketAddress());
        if (rechazo != null) {
            if (rechazo.codigo() == 403) {
                LOG.info("WebSocket rechazado desde {}: Origin {} con Host {}", remota,
                        paraElRegistro(p.getCabecera("Origin")), paraElRegistro(p.getCabecera("Host")));
            }
            enviar(salida, p.getMetodo().equals("HEAD"), rechazo.codigo(), TEXTO, texto(rechazo.motivo()),
                    rechazo.cabeceras());
            return false;
        }
        conPlazo.quitarPlazo();
        socket.setSoTimeout(juego.getTiempoSinNoticiasMs());   // como en el puerto del juego
        socket.setTcpNoDelay(true);
        String direccion = SaludoWebSocket.direccionDelJugador(socket.getInetAddress(),
                p.getCabecera("X-Forwarded-For"));
        String origen = "WebSocket " + (direccion.equals(socket.getInetAddress().getHostAddress())
                ? remota : direccion + " (vía " + remota + ")");
        salida.write(SaludoWebSocket.respuesta(p.getCabecera("Sec-WebSocket-Key")));
        salida.flush();
        abiertas.remove(socket);
        juego.atender(new CanalWebSocket(entrada, salida, socket, direccion, origen,
                ClientHandler.LONGITUD_MAXIMA_LINEA));
        return true;
    }

    /** @return si la petición puede traer un cuerpo detrás de las cabeceras (que nadie va a leer) */
    private static boolean puedeTraerCuerpo(PeticionHttp p) {
        boolean sinCuerpo = p.getMetodo().equals("GET") || p.getMetodo().equals("HEAD");
        return !sinCuerpo || p.getCabecera("Content-Length") != null || p.getCabecera("Transfer-Encoding") != null;
    }

    /**
     * Una cabecera del cliente tal como se escribe en el registro: sin caracteres de control (que en
     * una terminal podrían mover el cursor o cambiar colores) y recortada.
     */
    static String paraElRegistro(String valor) {
        if (valor == null) {
            return null;
        }
        StringBuilder limpio = new StringBuilder();
        valor.codePoints().limit(MAXIMO_EN_REGISTRO).forEach(c -> limpio.appendCodePoint(
                Character.isISOControl(c) || Character.getType(c) == Character.FORMAT ? '?' : c));
        return valor.codePointCount(0, valor.length()) > MAXIMO_EN_REGISTRO ? limpio + "…" : limpio.toString();
    }

    private static void cerrar(Socket socket) {
        try {
            socket.close();
        } catch (IOException e) {
            // ya estaba cerrado
        }
    }

    /**
     * Cierra la salida y tira lo que siga enviando el cliente durante un momento antes de cerrar del
     * todo. Si se cerrara con datos sin leer, el sistema mandaría un RST y el cliente podría perder
     * la respuesta de error que acaba de recibir.
     */
    private static void cerrarConCalma(Socket socket) {
        try {
            socket.shutdownOutput();
            InputStream in = socket.getInputStream();
            byte[] tirar = new byte[KIB];
            long limite = System.nanoTime() + ESPERA_CIERRE_MS * 1_000_000L;
            int total = 0;
            while (total < MAXIMO_DESCARTE) {
                long quedaMs = (limite - System.nanoTime()) / 1_000_000L;
                if (quedaMs <= 0) {
                    break;
                }
                socket.setSoTimeout((int) quedaMs);
                int n = in.read(tirar);
                if (n < 0) {
                    break;
                }
                total += n;
            }
        } catch (IOException e) {
            // el cliente ya se ha ido o no dice nada: se cierra igual
        }
    }

    /** Decide qué contestar según la ruta. */
    void responder(PeticionHttp p, OutputStream out) throws IOException {
        boolean cabecera = p.getMetodo().equals("HEAD");
        if (!cabecera && !p.getMetodo().equals("GET")) {
            enviar(out, false, 405, TEXTO, texto("Método no permitido."), Map.of("Allow", "GET, HEAD"));
            return;
        }
        String ruta = p.getRuta();
        if (ruta.equals("/")) {
            enviarRecurso(out, cabecera, INICIO);
        } else if (ruta.equals("/descargas")) {
            enviar(out, cabecera, 301, TEXTO, texto("Está en " + RUTA_DESCARGAS),
                    Map.of("Location", RUTA_DESCARGAS));
        } else if (ruta.equals(RUTA_DESCARGAS)) {
            byte[] html = texto(pagina(listar(), nombreDelHost(p.getCabecera("Host")), puertoJuego));
            enviar(out, cabecera, 200, HTML, html, Map.of("Cache-Control", SIN_CACHE));
        } else if (ruta.startsWith(RUTA_DESCARGAS)) {
            enviarArchivo(out, cabecera, ruta.substring(RUTA_DESCARGAS.length()));
        } else if (NOMBRE_RECURSO.matcher(ruta.substring(1)).matches()) {
            enviarRecurso(out, cabecera, ruta.substring(1));
        } else {
            enviarTexto(out, cabecera, 404, "No encontrado.");
        }
    }

    /** Un fichero de {@code web/} del classpath (el nombre ya cumple {@link #NOMBRE_RECURSO}). */
    private static void enviarRecurso(OutputStream out, boolean cabecera, String nombre) throws IOException {
        byte[] datos;
        try (InputStream in = ServidorWeb.class.getClassLoader().getResourceAsStream(CARPETA_RECURSOS + nombre)) {
            if (in == null) {
                enviarTexto(out, cabecera, 404, "No encontrado.");
                return;
            }
            datos = in.readAllBytes();
        }
        String tipo = tipo(nombre);
        String cache = tipo.startsWith("image/") ? CACHE_IMAGENES : SIN_CACHE;
        enviar(out, cabecera, 200, tipo, datos, Map.of("Cache-Control", cache));
    }

    /** Solo se sirve lo que aparece en la lista (ficheros sueltos de la carpeta): nada de rutas con «..». */
    private void enviarArchivo(OutputStream out, boolean cabecera, String nombre) throws IOException {
        for (Archivo a : listar()) {
            if (a.nombre().equals(nombre)) {
                Map<String, String> extra = new LinkedHashMap<>();
                extra.put("Content-Disposition", "attachment; filename=\"" + nombre + "\"");
                extra.put("Cache-Control", SIN_CACHE);
                escribirCabeceras(out, 200, tipo(nombre), a.bytes(), extra);
                if (!cabecera) {
                    try (InputStream in = Files.newInputStream(carpeta.resolve(nombre))) {
                        in.transferTo(out);
                    }
                }
                out.flush();
                return;
            }
        }
        enviarTexto(out, cabecera, 404, "No encontrado.");
    }

    private static void enviarTexto(OutputStream out, boolean cabecera, int codigo, String mensaje)
            throws IOException {
        enviar(out, cabecera, codigo, TEXTO, texto(mensaje), Map.of());
    }

    /** Una respuesta completa; con HEAD, las mismas cabeceras sin el cuerpo. */
    private static void enviar(OutputStream out, boolean cabecera, int codigo, String tipo, byte[] cuerpo,
                               Map<String, String> extra) throws IOException {
        escribirCabeceras(out, codigo, tipo, cuerpo.length, extra);
        if (!cabecera) {
            out.write(cuerpo);
        }
        out.flush();
    }

    /** Línea de estado y cabeceras: las de siempre más las que se pidan. */
    private static void escribirCabeceras(OutputStream out, int codigo, String tipo, long longitud,
                                          Map<String, String> extra) throws IOException {
        StringBuilder sb = new StringBuilder(KIB);
        sb.append("HTTP/1.1 ").append(codigo).append(' ').append(frase(codigo)).append("\r\n");
        Map<String, String> todas = new LinkedHashMap<>();
        todas.put("Date", DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now(ZoneOffset.UTC)));
        todas.put("Content-Type", tipo);
        todas.put("Content-Length", Long.toString(longitud));
        todas.put("Connection", "close");
        todas.put("X-Content-Type-Options", "nosniff");
        todas.put("Content-Security-Policy", POLITICA_CONTENIDO);
        todas.put("Referrer-Policy", "same-origin");
        todas.putAll(extra);
        todas.forEach((nombre, valor) -> sb.append(nombre).append(": ").append(valor).append("\r\n"));
        sb.append("\r\n");
        out.write(sb.toString().getBytes(StandardCharsets.ISO_8859_1));
    }

    /** @return el texto que acompaña a cada código de estado */
    static String frase(int codigo) {
        return switch (codigo) {
            case 200 -> "OK";
            case 301 -> "Moved Permanently";
            case 400 -> "Bad Request";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 405 -> "Method Not Allowed";
            case 408 -> "Request Timeout";
            case 426 -> "Upgrade Required";
            case 503 -> "Service Unavailable";
            default -> "Error";
        };
    }

    private static byte[] texto(String texto) {
        return texto.getBytes(StandardCharsets.UTF_8);
    }

    /** @return los ficheros de la carpeta (sin SHA256SUMS.txt, los ocultos ni nombres raros), en orden */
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
                if (NOMBRE_DESCARGA.matcher(nombre).matches() && !nombre.equals(SUMAS)) {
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
        int punto = n.lastIndexOf('.');
        return switch (punto < 0 ? "" : n.substring(punto + 1)) {
            case "html" -> HTML;
            case "css" -> "text/css; charset=utf-8";
            case "js", "mjs" -> "text/javascript; charset=utf-8";
            case "json" -> "application/json";
            case "webmanifest" -> "application/manifest+json";
            case "png" -> "image/png";
            case "svg" -> "image/svg+xml";
            case "ico" -> "image/x-icon";
            case "txt" -> TEXTO;
            case "pdf" -> "application/pdf";
            default -> "application/octet-stream";
        };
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

    /** @return la página HTML de descarga (los estilos van en {@code /pagina.css}: la política no los deja dentro) */
    static String pagina(List<Archivo> archivos, String host, int puertoJuego) {
        StringBuilder sb = new StringBuilder(4 * KIB);
        sb.append("<!DOCTYPE html><html lang=\"es\"><head><meta charset=\"utf-8\">")
                .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
                .append("<title>Go en red: descargas</title><link rel=\"stylesheet\" href=\"/pagina.css\">")
                .append("</head><body>")
                .append("<h1>Go en red</h1><small>Versión ").append(escapar(VersionPrograma.get()))
                .append("</small><p><a href=\"/\">Jugar en el navegador</a></p><h2>Descargar</h2>");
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

    /** Para los tests: tiempo para que llegue la petición. Hay que llamarlo antes de iniciar(). */
    synchronized void setPlazoPeticionMs(int plazoMs) {
        this.plazoPeticionMs = plazoMs;
    }

    /** Para los tests: conexiones a la vez. Hay que llamarlo antes de iniciar(). */
    synchronized void setMaximoSimultaneas(int maximo) {
        this.maximoSimultaneas = maximo;
    }

    /**
     * Flujo de entrada con un plazo total: antes de cada lectura ajusta el tiempo de espera del socket
     * a lo que queda, así que quien envía un byte cada poco no alarga la espera sin fin.
     */
    private static final class EntradaConPlazo extends InputStream {

        // Atributos
        private final Socket socket;
        private final InputStream origen;
        private final long limiteNanos;
        private boolean sinPlazo;

        // Constructores
        private EntradaConPlazo(Socket socket, int plazoMs) throws IOException {
            this.socket = socket;
            this.origen = socket.getInputStream();
            this.limiteNanos = System.nanoTime() + plazoMs * 1_000_000L;
        }

        // Metodos
        /**
         * A partir de ahora lee sin plazo, con el tiempo de espera que tenga el socket: tras el saludo
         * del WebSocket, la conexión dura lo que dure la partida. Se llama antes de entregarla.
         */
        private void quitarPlazo() {
            sinPlazo = true;
        }

        private void ajustar() throws IOException {
            if (sinPlazo) {
                return;
            }
            long quedaMs = (limiteNanos - System.nanoTime()) / 1_000_000L;
            if (quedaMs <= 0) {
                throw new SocketTimeoutException("Se ha acabado el plazo de la petición.");
            }
            socket.setSoTimeout((int) quedaMs);
        }

        @Override
        public int read() throws IOException {
            ajustar();
            return origen.read();
        }

        @Override
        public int read(byte[] b, int desde, int cuantos) throws IOException {
            ajustar();
            return origen.read(b, desde, cuantos);
        }
    }

    // Getters
    /** @return el puerto en el que escucha (el real, aunque se pidiera 0) */
    public int getPuerto() {
        ServerSocket ss = escucha;
        return ss == null ? puertoSolicitado : ss.getLocalPort();
    }
}
