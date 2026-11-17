package es.uclm.go.server.datos;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Datos para conectarse a la base de datos MySQL del juego. Se leen del fichero
 * {@code db.properties} (en {@code go-servidor/src/main/resources}) o se reciben ya hechos.
 * <p>
 * Cada operación pide su propia conexión con {@link #abrir()} y la cierra al terminar,
 * porque el servidor atiende a cada cliente en un hilo distinto y una misma conexión
 * no debe compartirse entre hilos.
 * <p>
 * Abrir una conexión con MySQL de verdad es lento (hay que conectar y comprobar el usuario),
 * así que las conexiones se guardan en un <b>pool</b> (HikariCP): {@code abrir()} presta una
 * que ya está abierta y, al cerrarla, vuelve al pool en lugar de cerrarse. El pool se crea
 * la primera vez que se pide una conexión y se cierra con {@link #cerrar()}.
 */
public final class ConexionBD {

    // Constantes
    /** Ruta del fichero de configuración dentro del classpath. */
    public static final String FICHERO_CONFIGURACION = "/db.properties";
    /** Clave de la URL JDBC, por ejemplo {@code jdbc:mysql://localhost:3306/juego_go}. */
    public static final String CLAVE_URL = "url";
    /** Clave del usuario de MySQL. */
    public static final String CLAVE_USUARIO = "usuario";
    /** Clave de la contraseña del usuario de MySQL (puede estar vacía). */
    public static final String CLAVE_CONTRASENA = "contrasena";
    /** Clave opcional: conexiones que puede tener abiertas el pool como mucho. */
    public static final String CLAVE_POOL_MAXIMO = "pool.maximo";
    /** Clave opcional: milisegundos que {@link #abrir()} espera a que haya una conexión libre. */
    public static final String CLAVE_POOL_ESPERA_MS = "pool.espera_ms";
    private static final int POOL_MAXIMO_POR_DEFECTO = 10;
    private static final int POOL_ESPERA_MS_POR_DEFECTO = 5000;
    /** HikariCP no admite esperas más cortas que esta. */
    private static final int POOL_ESPERA_MS_MINIMA = 250;
    /** Conexiones que el pool mantiene abiertas aunque nadie las esté usando. */
    private static final int POOL_LIBRES_MINIMAS = 2;
    /** Segundos que {@link #probar()} espera a que MySQL responda. */
    private static final int SEGUNDOS_PRUEBA = 2;

    // Atributos
    private final String url;
    private final String usuario;
    private final String contrasena;
    private final int poolMaximo;
    private final int poolEsperaMs;
    private HikariDataSource pool;   // null hasta la primera llamada a abrir()
    private boolean cerrada;

    // Constructores
    /**
     * Lee los datos de conexión del fichero {@code db.properties}.
     *
     * @throws IllegalStateException si el fichero no existe, no se puede leer o le falta alguna clave
     */
    public ConexionBD() {
        this(leerFichero());
    }

    /**
     * Toma los datos de conexión de unas propiedades ya cargadas.
     *
     * @param propiedades con las claves {@value #CLAVE_URL}, {@value #CLAVE_USUARIO}
     *                    y {@value #CLAVE_CONTRASENA}; y, si se quiere, {@value #CLAVE_POOL_MAXIMO}
     *                    y {@value #CLAVE_POOL_ESPERA_MS}
     * @throws IllegalStateException si falta alguna clave obligatoria, la URL o el usuario están
     *                               vacíos, o un valor del pool no es un número válido
     */
    public ConexionBD(Properties propiedades) {
        this.url = leerClave(propiedades, CLAVE_URL).trim();
        this.usuario = leerClave(propiedades, CLAVE_USUARIO).trim();
        this.contrasena = leerClave(propiedades, CLAVE_CONTRASENA);   // sin trim: los espacios cuentan
        if (url.isEmpty() || usuario.isEmpty()) {
            throw new IllegalStateException("En " + FICHERO_CONFIGURACION
                    + " la url y el usuario no pueden estar vacíos.");
        }
        this.poolMaximo = leerEntero(propiedades, CLAVE_POOL_MAXIMO, POOL_MAXIMO_POR_DEFECTO, 1);
        this.poolEsperaMs = leerEntero(propiedades, CLAVE_POOL_ESPERA_MS, POOL_ESPERA_MS_POR_DEFECTO,
                POOL_ESPERA_MS_MINIMA);
    }

    // Metodos
    /**
     * Presta una conexión del pool. Hay que cerrarla al terminar (mejor con try-with-resources):
     * al cerrarla no se corta, vuelve al pool para que la use otro.
     *
     * @return la conexión, lista para usar
     * @throws SQLException si MySQL no está arrancado, la base de datos no existe, el usuario o la
     *                      contraseña no son correctos, todas las conexiones siguen ocupadas pasado
     *                      el tiempo de espera, o ya se ha llamado a {@link #cerrar()}
     */
    public Connection abrir() throws SQLException {
        return getPool().getConnection();
    }

    /** Devuelve el pool, creándolo si es la primera vez. Crear el pool no conecta todavía con MySQL. */
    private synchronized HikariDataSource getPool() throws SQLException {
        if (cerrada) {
            throw new SQLException("La conexión con la base de datos ya está cerrada.");
        }
        if (pool == null) {
            HikariConfig configuracion = new HikariConfig();
            configuracion.setPoolName("Pool MySQL");
            configuracion.setJdbcUrl(url);
            configuracion.setUsername(usuario);
            configuracion.setPassword(contrasena);
            configuracion.setMaximumPoolSize(poolMaximo);
            configuracion.setMinimumIdle(Math.min(POOL_LIBRES_MINIMAS, poolMaximo));
            configuracion.setConnectionTimeout(poolEsperaMs);
            // Si MySQL no responde al crear el pool, no falla aquí: fallará abrir(), con SQLException
            configuracion.setInitializationFailTimeout(-1);
            pool = new HikariDataSource(configuracion);
        }
        return pool;
    }

    /**
     * Cierra el pool y todas sus conexiones. Después, {@link #abrir()} falla. Llamarlo más de
     * una vez, o sin haber abierto nunca una conexión, no hace nada malo.
     */
    public synchronized void cerrar() {
        cerrada = true;
        if (pool != null) {
            pool.close();
            pool = null;
        }
    }

    /**
     * Comprueba si se puede conectar con la base de datos. Lo hace con una conexión aparte,
     * sin pasar por el pool, para saberlo enseguida aunque el pool esté ocupado o sin crear.
     *
     * @return true si MySQL responde con estos datos; false si no
     */
    public boolean probar() {
        try (Connection conexion = DriverManager.getConnection(url, usuario, contrasena)) {
            return conexion.isValid(SEGUNDOS_PRUEBA);
        } catch (SQLException e) {
            return false;
        }
    }

    /**
     * @return los datos de conexión por defecto, los de {@code db.properties} (una copia que se
     *         puede modificar)
     * @throws IllegalStateException si el fichero no existe o no se puede leer
     */
    public static Properties propiedadesPorDefecto() {
        return leerFichero();
    }

    /** Carga {@code db.properties} desde el classpath, leyéndolo en UTF-8. */
    private static Properties leerFichero() {
        try (InputStream entrada = ConexionBD.class.getResourceAsStream(FICHERO_CONFIGURACION)) {
            if (entrada == null) {
                throw new IllegalStateException("No se encuentra " + FICHERO_CONFIGURACION
                        + " (debe estar en go-servidor/src/main/resources).");
            }
            try (Reader lector = new InputStreamReader(entrada, StandardCharsets.UTF_8)) {
                Properties propiedades = new Properties();
                propiedades.load(lector);
                return propiedades;
            }
        } catch (IOException e) {
            throw new IllegalStateException("No se puede leer " + FICHERO_CONFIGURACION + ".", e);
        }
    }

    /** Devuelve el valor de una clave obligatoria. */
    private static String leerClave(Properties propiedades, String clave) {
        String valor = propiedades.getProperty(clave);
        if (valor == null) {
            throw new IllegalStateException("Falta la clave '" + clave + "' en " + FICHERO_CONFIGURACION + ".");
        }
        return valor;
    }

    /** Devuelve el valor de una clave opcional que debe ser un número entero. */
    private static int leerEntero(Properties propiedades, String clave, int porDefecto, int minimo) {
        String valor = propiedades.getProperty(clave);
        if (valor == null || valor.isBlank()) {
            return porDefecto;
        }
        int numero;
        try {
            numero = Integer.parseInt(valor.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("En " + FICHERO_CONFIGURACION + " la clave '" + clave
                    + "' debe ser un número entero.", e);
        }
        if (numero < minimo) {
            throw new IllegalStateException("En " + FICHERO_CONFIGURACION + " la clave '" + clave
                    + "' no puede ser menor que " + minimo + ".");
        }
        return numero;
    }

    /** @return los datos del pool, o null si aún no se ha creado o ya se ha cerrado */
    private synchronized HikariPoolMXBean getDatosPool() {
        return pool == null ? null : pool.getHikariPoolMXBean();
    }

    // Getters
    /** @return la URL JDBC de la base de datos */
    public String getUrl() {
        return url;
    }

    /** @return el usuario de MySQL */
    public String getUsuario() {
        return usuario;
    }

    /** @return cuántas conexiones puede tener abiertas el pool como mucho */
    public int getPoolMaximo() {
        return poolMaximo;
    }

    /** @return cuántas conexiones del pool se están usando ahora mismo */
    public int getConexionesEnUso() {
        HikariPoolMXBean datos = getDatosPool();
        return datos == null ? 0 : datos.getActiveConnections();
    }

    /** @return cuántas conexiones del pool están abiertas y libres */
    public int getConexionesLibres() {
        HikariPoolMXBean datos = getDatosPool();
        return datos == null ? 0 : datos.getIdleConnections();
    }

    /** @return cuántos hilos están esperando a que quede una conexión libre */
    public int getHilosEsperando() {
        HikariPoolMXBean datos = getDatosPool();
        return datos == null ? 0 : datos.getThreadsAwaitingConnection();
    }
}
