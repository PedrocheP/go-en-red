package es.uclm.go.server;

import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.server.datos.ConexionBD;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

/**
 * La configuración del servidor, sacada de varios sitios. Si una opción aparece en varios, gana
 * el primero de esta lista:
 * <ol>
 *   <li>los <b>argumentos</b> del programa: {@code --puerto=5000}, {@code --config=ruta},
 *       {@code --sin-ventana}, {@code --sin-bots}, {@code --tls}, {@code --tls=obligatorio},
 *       {@code --proxy-protocol}
 *       (un número suelto también es el puerto, como en la versión de la práctica);</li>
 *   <li>las <b>variables de entorno</b>: {@code GO_PUERTO}, {@code GO_DB_URL}, {@code GO_DB_USUARIO},
 *       {@code GO_DB_CONTRASENA}, {@code GO_MAXIMO_CONEXIONES}, {@code GO_BOTS}, {@code GO_LOGS},
 *       {@code GO_TLS}, {@code GO_TLS_ALMACEN}, {@code GO_TLS_CONTRASENA}, {@code GO_WEB_PUERTO},
 *       {@code GO_WEB_CARPETA}, {@code GO_PUERTO_PUBLICO}, {@code GO_PROXY_PROTOCOL}
 *       (las usa Docker);</li>
 *   <li>el fichero <b>servidor.properties</b> de la carpeta desde la que se arranca (u otro, con
 *       {@code --config});</li>
 *   <li>los valores por defecto: {@code db.properties} de dentro del programa (MySQL en
 *       localhost, como pide la práctica), puerto 5000, con bots, sin TLS, sin PROXY protocol.</li>
 * </ol>
 */
public final class ConfiguracionServidor {

    // Constantes
    /** El fichero que se busca junto al programa si no se indica otro. */
    public static final String FICHERO = "servidor.properties";

    /** La contraseña de MySQL de desarrollo: pública, porque está en el repositorio. */
    static final String CONTRASENA_DESARROLLO = "GoUclm_2026";

    // Atributos
    private int puerto = Protocol.PUERTO_POR_DEFECTO;
    private int maximoConexiones = GoServer.MAXIMO_CONEXIONES;
    private boolean bots = true;
    private boolean ventana = true;
    private String carpetaLogs = RegistroServidor.CARPETA_POR_DEFECTO;
    private int puertoWeb;   // 0 = sin página web
    private String carpetaWeb = "descargas";
    private int puertoPublico;   // 0 = el mismo del juego
    private boolean ayuda;
    private boolean version;
    private GoServer.ModoTls modoTls = GoServer.ModoTls.NO;
    private String almacenTls = CertificadoServidor.ALMACEN_POR_DEFECTO;
    private String contrasenaTls = CertificadoServidor.CONTRASENA_POR_DEFECTO;
    private boolean proxyProtocol;
    private final Properties baseDeDatos;
    private String origenFichero = "";   // de dónde se leyó servidor.properties ("" si de ninguno)

    // Constructores
    private ConfiguracionServidor(Properties baseDeDatos) {
        this.baseDeDatos = baseDeDatos;
    }

    // Metodos
    /**
     * Lee la configuración del programa.
     *
     * @param args los argumentos del programa
     * @return la configuración
     * @throws IllegalArgumentException si algún valor no es válido (con un mensaje para el usuario)
     */
    public static ConfiguracionServidor leer(String[] args) {
        return leer(args, System.getenv(), Path.of("."));
    }

    /**
     * Igual que el anterior, pero indicando el entorno y la carpeta (para los tests).
     *
     * @param entorno las variables de entorno
     * @param carpeta dónde buscar servidor.properties
     */
    static ConfiguracionServidor leer(String[] args, Map<String, String> entorno, Path carpeta) {
        ConfiguracionServidor c = new ConfiguracionServidor(ConexionBD.propiedadesPorDefecto());
        // El fichero: el indicado con --config o servidor.properties de la carpeta
        Path fichero = carpeta.resolve(FICHERO);
        boolean indicado = false;
        for (String a : args) {
            if (a.startsWith("--config=")) {
                fichero = Path.of(a.substring("--config=".length()));
                indicado = true;
            }
        }
        if (Files.isRegularFile(fichero)) {
            c.aplicar(leerFichero(fichero), "");
            c.origenFichero = fichero.toString();
        } else if (indicado) {
            throw new IllegalArgumentException("No existe el fichero de configuración " + fichero);
        }
        c.aplicarEntorno(entorno);
        c.aplicarArgumentos(args);
        return c;
    }

    private static Properties leerFichero(Path fichero) {
        try (Reader lector = Files.newBufferedReader(fichero, StandardCharsets.UTF_8)) {
            Properties p = new Properties();
            p.load(lector);
            return p;
        } catch (IOException e) {
            throw new IllegalArgumentException("No se puede leer " + fichero + ": " + e.getMessage());
        }
    }

    /** Aplica las claves de servidor.properties (puerto, db.url, db.usuario...). */
    private void aplicar(Properties p, String prefijo) {
        for (String clave : p.stringPropertyNames()) {
            String valor = p.getProperty(clave).trim();
            switch (clave) {
                case "puerto" -> puerto = entero(clave, valor, 1, 65_535);
                case "maximo.conexiones" -> maximoConexiones = entero(clave, valor, 1, 100_000);
                case "bots" -> bots = Boolean.parseBoolean(valor);
                case "logs" -> carpetaLogs = valor;
                case "web.puerto" -> puertoWeb = entero(clave, valor, 0, 65_535);
                case "web.carpeta" -> carpetaWeb = valor;
                case "puerto.publico" -> puertoPublico = entero(clave, valor, 0, 65_535);
                case "tls" -> modoTls = modoTls(clave, valor);
                case "tls.almacen" -> almacenTls = valor;
                case "tls.contrasena" -> contrasenaTls = p.getProperty(clave);
                case "proxy.protocol" -> proxyProtocol = siNo(clave, valor);
                case "db.url" -> baseDeDatos.setProperty(ConexionBD.CLAVE_URL, valor);
                case "db.usuario" -> baseDeDatos.setProperty(ConexionBD.CLAVE_USUARIO, valor);
                case "db.contrasena" -> baseDeDatos.setProperty(ConexionBD.CLAVE_CONTRASENA, p.getProperty(clave));
                case "db.pool.maximo" -> baseDeDatos.setProperty(ConexionBD.CLAVE_POOL_MAXIMO, valor);
                case "db.pool.espera_ms" -> baseDeDatos.setProperty(ConexionBD.CLAVE_POOL_ESPERA_MS, valor);
                default -> throw new IllegalArgumentException(
                        prefijo + "Opción desconocida en " + FICHERO + ": " + clave);
            }
        }
    }

    private void aplicarEntorno(Map<String, String> entorno) {
        Properties p = new Properties();
        copiar(entorno, "GO_PUERTO", p, "puerto");
        copiar(entorno, "GO_MAXIMO_CONEXIONES", p, "maximo.conexiones");
        copiar(entorno, "GO_BOTS", p, "bots");
        copiar(entorno, "GO_LOGS", p, "logs");
        copiar(entorno, "GO_WEB_PUERTO", p, "web.puerto");
        copiar(entorno, "GO_WEB_CARPETA", p, "web.carpeta");
        copiar(entorno, "GO_PUERTO_PUBLICO", p, "puerto.publico");
        copiar(entorno, "GO_TLS", p, "tls");
        copiar(entorno, "GO_TLS_ALMACEN", p, "tls.almacen");
        copiar(entorno, "GO_TLS_CONTRASENA", p, "tls.contrasena");
        copiar(entorno, "GO_PROXY_PROTOCOL", p, "proxy.protocol");
        copiar(entorno, "GO_DB_URL", p, "db.url");
        copiar(entorno, "GO_DB_USUARIO", p, "db.usuario");
        copiar(entorno, "GO_DB_CONTRASENA", p, "db.contrasena");
        aplicar(p, "");
    }

    private static void copiar(Map<String, String> entorno, String variable, Properties p, String clave) {
        String valor = entorno.get(variable);
        if (valor != null && !valor.isBlank()) {
            p.setProperty(clave, valor);
        }
    }

    private void aplicarArgumentos(String[] args) {
        for (String a : args) {
            if (a.equals("--sin-ventana")) {
                ventana = false;
            } else if (a.equals("--sin-bots")) {
                bots = false;
            } else if (a.equals("--ayuda") || a.equals("-h") || a.equals("--help")) {
                ayuda = true;
            } else if (a.equals("--version") || a.equals("-v")) {
                version = true;
            } else if (a.equals("--tls")) {
                modoTls = GoServer.ModoTls.ADMITIDO;
            } else if (a.startsWith("--tls=")) {
                modoTls = modoTls("--tls", a.substring("--tls=".length()));
            } else if (a.equals("--proxy-protocol")) {
                proxyProtocol = true;
            } else if (a.startsWith("--proxy-protocol=")) {
                proxyProtocol = siNo("--proxy-protocol", a.substring("--proxy-protocol=".length()));
            } else if (a.startsWith("--web=")) {
                puertoWeb = entero("--web", a.substring("--web=".length()), 0, 65_535);
            } else if (a.startsWith("--puerto=")) {
                puerto = entero("--puerto", a.substring("--puerto=".length()), 1, 65_535);
            } else if (a.matches("\\d+")) {
                puerto = entero("puerto", a, 1, 65_535);   // como en la versión de la práctica
            } else if (!a.startsWith("--config=")) {
                throw new IllegalArgumentException("Argumento desconocido: " + a + " (usa --ayuda)");
            }
        }
    }

    /** no / false: sin TLS; si / true / admitido: las dos; obligatorio: solo cifradas. */
    private static GoServer.ModoTls modoTls(String clave, String valor) {
        return switch (valor.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "no", "false" -> GoServer.ModoTls.NO;
            case "si", "sí", "true", "admitido" -> GoServer.ModoTls.ADMITIDO;
            case "obligatorio" -> GoServer.ModoTls.OBLIGATORIO;
            default -> throw new IllegalArgumentException(
                    clave + " debe ser no, si u obligatorio: " + valor);
        };
    }

    /**
     * Sí o no, sin adivinar: una errata no puede apagar en silencio una opción de seguridad.
     * no / false: no; si / sí / true: sí.
     */
    private static boolean siNo(String clave, String valor) {
        return switch (valor.trim().toLowerCase(Locale.ROOT)) {
            case "no", "false" -> false;
            case "si", "sí", "true" -> true;
            default -> throw new IllegalArgumentException(clave + " debe ser si o no: " + valor);
        };
    }

    private static int entero(String clave, String valor, int minimo, int maximo) {
        try {
            int n = Integer.parseInt(valor.trim());
            if (n < minimo || n > maximo) {
                throw new IllegalArgumentException(clave + " debe estar entre " + minimo + " y " + maximo + ".");
            }
            return n;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(clave + " debe ser un número: " + valor);
        }
    }

    /** @return el texto de --ayuda */
    public static String textoAyuda() {
        return """
                Servidor de Go en red

                  java -jar go-servidor.jar [opciones]

                  --puerto=N        puerto en el que escuchar (por defecto 5000)
                  --sin-ventana     sin ventana: para un servidor o Docker (registro en consola y en logs/)
                  --sin-bots        sin los bots residentes (IA·Fácil, IA·Normal, IA·Difícil e IA·Experta)
                  --tls             admite también conexiones cifradas (TLS) por el mismo puerto
                  --tls=obligatorio solo admite conexiones cifradas
                  --web=N           página web (HTTP: cliente web y descargas) en el puerto N
                  --proxy-protocol  detrás de un reenvío TCP (tailscale funnel --tcp ... --proxy-protocol 2):
                                    cada conexión debe traer la cabecera PROXY (v1 o v2) con la IP del
                                    jugador; solo se acepta del propio equipo o de una red privada y,
                                    sin ella, se rechaza la conexión
                  --config=RUTA     fichero de configuración (por defecto, servidor.properties si existe)
                  --version         la versión del programa
                  --ayuda           este texto

                En servidor.properties (o con variables de entorno GO_...):
                  puerto, maximo.conexiones, bots, logs, tls (no / si / obligatorio),
                  web.puerto, web.carpeta (por defecto descargas), puerto.publico (el que ven los
                  jugadores si hay un reenvío, como Tailscale Funnel; solo lo enseña la página de descarga),
                  tls.almacen (por defecto go-servidor.p12, se crea si no existe), tls.contrasena,
                  proxy.protocol (no / si; por defecto no),
                  db.url, db.usuario, db.contrasena, db.pool.maximo, db.pool.espera_ms
                """;
    }

    // Getters
    public int getPuerto() {
        return puerto;
    }

    public int getMaximoConexiones() {
        return maximoConexiones;
    }

    public boolean isBots() {
        return bots;
    }

    public boolean isVentana() {
        return ventana;
    }

    public boolean isAyuda() {
        return ayuda;
    }

    /** @return true si se ha pedido la versión (--version) */
    public boolean isVersion() {
        return version;
    }

    public GoServer.ModoTls getModoTls() {
        return modoTls;
    }

    /** @return si cada conexión al juego debe traer la cabecera del PROXY protocol */
    public boolean isProxyProtocol() {
        return proxyProtocol;
    }

    /** @return el fichero del certificado (se crea si no existe) */
    public String getAlmacenTls() {
        return almacenTls;
    }

    public String getContrasenaTls() {
        return contrasenaTls;
    }

    /** @return el puerto HTTP de la página web (cliente web y descargas), o 0 si no se ofrece */
    public int getPuertoWeb() {
        return puertoWeb;
    }

    /** @return el puerto que ven los jugadores desde fuera; el del juego si no se ha indicado otro */
    public int getPuertoPublico() {
        return puertoPublico > 0 ? puertoPublico : puerto;
    }

    public String getCarpetaWeb() {
        return carpetaWeb;
    }

    public String getCarpetaLogs() {
        return carpetaLogs;
    }

    /** @return las propiedades para ConexionBD (una copia) */
    public Properties getBaseDeDatos() {
        Properties copia = new Properties();
        copia.putAll(baseDeDatos);
        return copia;
    }

    /**
     * La contraseña de MySQL de desarrollo (la de sql/juego_go.sql y db.properties) está publicada en el
     * repositorio: vale en el propio equipo, pero un servidor con MySQL en otra máquina debe cambiarla.
     *
     * @return el aviso, si se usa la contraseña de desarrollo con MySQL fuera de este equipo
     */
    public Optional<String> avisoContrasenaDesarrollo() {
        String url = baseDeDatos.getProperty(ConexionBD.CLAVE_URL, "");
        String contrasena = baseDeDatos.getProperty(ConexionBD.CLAVE_CONTRASENA, "");
        if (!contrasena.equals(CONTRASENA_DESARROLLO) || esEsteEquipo(url)) {
            return Optional.empty();
        }
        return Optional.of("MySQL usa la contraseña de desarrollo, que es pública. Cámbiala (db.contrasena "
                + "o GO_DB_CONTRASENA, y en MySQL) si la base de datos es accesible desde otros equipos.");
    }

    /** Si la URL de JDBC apunta a este mismo equipo (localhost, 127.x o ::1). */
    static boolean esEsteEquipo(String url) {
        String resto = url.replaceFirst("^jdbc:mysql://", "").toLowerCase(Locale.ROOT);
        String equipo = resto.startsWith("[") ? resto.substring(1, Math.max(1, resto.indexOf(']')))
                : resto.split("[:/?,]", 2)[0];
        return equipo.equals("localhost") || equipo.startsWith("127.") || equipo.equals("::1");
    }

    /** @return el fichero de configuración que se ha leído, o "" si ninguno */
    public String getOrigenFichero() {
        return origenFichero;
    }
}
