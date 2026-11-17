package es.uclm.go.server.datos;

/**
 * Error al trabajar con la base de datos (MySQL parado, conexión perdida...).
 * Envuelve la SQLException original para que el resto del servidor no dependa de JDBC.
 * Es una excepción no comprobada: quien pueda hacer algo útil con ella la captura.
 */
public final class ErrorBaseDatos extends RuntimeException {

    // Constantes
    private static final long serialVersionUID = 1L;

    // Constructores
    /**
     * @param mensaje qué se estaba intentando hacer
     * @param causa   la excepción original
     */
    public ErrorBaseDatos(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }

    // Getters
    /**
     * @return el mensaje y, entre paréntesis, la primera línea del de la excepción original
     *         (los de JDBC ocupan varias); por ejemplo
     *         "No se pudo leer el ranking. (Communications link failure)"
     */
    public String getDetalle() {
        Throwable causa = getCause();
        if (causa == null || causa.getMessage() == null) {
            return getMessage();
        }
        return getMessage() + " (" + causa.getMessage().lines().findFirst().orElse("").trim() + ")";
    }
}
