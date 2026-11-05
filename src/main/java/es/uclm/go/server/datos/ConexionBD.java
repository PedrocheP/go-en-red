package es.uclm.go.server.datos;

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
 * {@code db.properties} (en {@code src/main/resources}) o se reciben ya hechos.
 * <p>
 * Cada operación abre su propia conexión con {@link #abrir()} y la cierra al terminar,
 * porque el servidor atiende a cada cliente en un hilo distinto y una misma conexión
 * no debe compartirse entre hilos.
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
    /** Segundos que {@link #probar()} espera a que MySQL responda. */
    private static final int SEGUNDOS_PRUEBA = 2;

    // Atributos
    private final String url;
    private final String usuario;
    private final String contrasena;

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
     *                    y {@value #CLAVE_CONTRASENA}
     * @throws IllegalStateException si falta alguna clave, o la URL o el usuario están vacíos
     */
    public ConexionBD(Properties propiedades) {
        this.url = leerClave(propiedades, CLAVE_URL).trim();
        this.usuario = leerClave(propiedades, CLAVE_USUARIO).trim();
        this.contrasena = leerClave(propiedades, CLAVE_CONTRASENA);   // sin trim: los espacios cuentan
        if (url.isEmpty() || usuario.isEmpty()) {
            throw new IllegalStateException("En " + FICHERO_CONFIGURACION
                    + " la url y el usuario no pueden estar vacíos.");
        }
    }

    // Metodos
    /**
     * Abre una conexión nueva. Hay que cerrarla al terminar (mejor con try-with-resources).
     *
     * @return la conexión abierta
     * @throws SQLException si MySQL no está arrancado, la base de datos no existe
     *                      o el usuario o la contraseña no son correctos
     */
    public Connection abrir() throws SQLException {
        return DriverManager.getConnection(url, usuario, contrasena);
    }

    /**
     * Comprueba si se puede conectar con la base de datos.
     *
     * @return true si MySQL responde con estos datos; false si no
     */
    public boolean probar() {
        try (Connection conexion = abrir()) {
            return conexion.isValid(SEGUNDOS_PRUEBA);
        } catch (SQLException e) {
            return false;
        }
    }

    /** Carga {@code db.properties} desde el classpath, leyéndolo en UTF-8. */
    private static Properties leerFichero() {
        try (InputStream entrada = ConexionBD.class.getResourceAsStream(FICHERO_CONFIGURACION)) {
            if (entrada == null) {
                throw new IllegalStateException("No se encuentra " + FICHERO_CONFIGURACION
                        + " (debe estar en src/main/resources).");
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

    // Getters
    /** @return la URL JDBC de la base de datos */
    public String getUrl() {
        return url;
    }

    /** @return el usuario de MySQL */
    public String getUsuario() {
        return usuario;
    }
}
