package es.uclm.go.common.protocol;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Properties;

/**
 * Versión del programa (la del proyecto Maven, por ejemplo 3.0.0). Maven la escribe al compilar en
 * {@code es/uclm/go/version.properties}; si el fichero no está (por ejemplo, al ejecutar desde un IDE
 * que no procesa los recursos) se usa {@link #DESCONOCIDA}.
 * No confundir con {@link Protocol#VERSION}, que es la versión del protocolo de red.
 */
public final class VersionPrograma {

    // Constantes
    /** Nombre del programa, tal como sale en las ventanas y en los instaladores. */
    public static final String NOMBRE = "Go en red";
    /** Lo que se devuelve cuando no se sabe la versión. */
    public static final String DESCONOCIDA = "desarrollo";
    /** Titular de los derechos de autor, como en LICENSE-MIT. */
    public static final String COPYRIGHT = "© 2026 Pablo Pedroche Berlanga";
    private static final String FICHERO = "/es/uclm/go/version.properties";
    private static final String VERSION = leer();

    // Constructores
    private VersionPrograma() {
    }

    // Metodos
    /** @return la versión (por ejemplo, 3.0.0), o {@link #DESCONOCIDA} */
    public static String get() {
        return VERSION;
    }

    /** @return el texto de {@code --version}: programa, versión, Java y sistema operativo */
    public static String descripcion() {
        return NOMBRE + " " + VERSION + " (Java " + System.getProperty("java.version") + ", "
                + System.getProperty("os.name") + " " + System.getProperty("os.arch").toLowerCase(Locale.ROOT) + ")";
    }

    /** Lee la versión del fichero que rellena Maven; si falta o no se ha rellenado, DESCONOCIDA. */
    static String leer() {
        try (InputStream in = VersionPrograma.class.getResourceAsStream(FICHERO)) {
            if (in == null) {
                return DESCONOCIDA;
            }
            Properties p = new Properties();
            p.load(in);
            return limpiar(p.getProperty("version"));
        } catch (IOException e) {
            return DESCONOCIDA;
        }
    }

    /** Si el valor está vacío o sin rellenar (sigue poniendo {@code ${project.version}}), DESCONOCIDA. */
    static String limpiar(String valor) {
        if (valor == null || valor.isBlank() || valor.contains("${")) {
            return DESCONOCIDA;
        }
        return valor.strip();
    }
}
