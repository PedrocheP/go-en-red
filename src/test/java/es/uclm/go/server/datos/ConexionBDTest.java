package es.uclm.go.server.datos;

import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ConexionBDTest {

    /** Propiedades completas, con los valores que se indiquen. */
    private static Properties propiedades(String url, String usuario, String contrasena) {
        Properties p = new Properties();
        p.setProperty(ConexionBD.CLAVE_URL, url);
        p.setProperty(ConexionBD.CLAVE_USUARIO, usuario);
        p.setProperty(ConexionBD.CLAVE_CONTRASENA, contrasena);
        return p;
    }

    @Test
    void tomaLosDatosDeLasPropiedades() {
        ConexionBD bd = new ConexionBD(propiedades(" jdbc:mysql://localhost:3306/prueba ", "ana", "secreta"));

        assertEquals("jdbc:mysql://localhost:3306/prueba", bd.getUrl());   // sin espacios
        assertEquals("ana", bd.getUsuario());
    }

    @Test
    void laContrasenaPuedeEstarVacia() {
        ConexionBD bd = new ConexionBD(propiedades("jdbc:mysql://localhost/prueba", "root", ""));

        assertEquals("root", bd.getUsuario());
    }

    @Test
    void siFaltaUnaClaveDaUnErrorQueLaNombra() {
        Properties p = propiedades("jdbc:mysql://localhost/prueba", "ana", "secreta");
        p.remove(ConexionBD.CLAVE_USUARIO);

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> new ConexionBD(p));
        assertTrue(e.getMessage().contains(ConexionBD.CLAVE_USUARIO));
    }

    @Test
    void laUrlYElUsuarioNoPuedenEstarVacios() {
        assertThrows(IllegalStateException.class,
                () -> new ConexionBD(propiedades("  ", "ana", "secreta")));
        assertThrows(IllegalStateException.class,
                () -> new ConexionBD(propiedades("jdbc:mysql://localhost/prueba", "", "secreta")));
    }

    @Test
    void elFicheroDelProyectoSeLeeBien() {
        ConexionBD bd = new ConexionBD();

        assertTrue(bd.getUrl().startsWith("jdbc:mysql://localhost"));
        assertFalse(bd.getUsuario().isEmpty());
    }

    @Test
    void probarDevuelveFalseSiNoHayServidor() {
        // En el puerto 1 no escucha ningún MySQL: la conexión se rechaza enseguida
        ConexionBD bd = new ConexionBD(propiedades("jdbc:mysql://localhost:1/prueba", "ana", "secreta"));

        assertFalse(bd.probar());
        assertThrows(SQLException.class, bd::abrir);
    }

    @Test
    void conMySQLArrancadoEstanLasTresTablas() throws SQLException {
        ConexionBD bd = new ConexionBD();
        // Si MySQL no está arrancado o no se ha ejecutado el script, este test se salta
        assumeTrue(bd.probar(), "MySQL no responde: se salta la prueba con la base de datos real");

        try (Connection conexion = bd.abrir();
             Statement sentencia = conexion.createStatement()) {
            for (String tabla : new String[]{"jugador", "partida", "movimiento"}) {
                try (ResultSet filas = sentencia.executeQuery("SELECT COUNT(*) FROM " + tabla)) {
                    assertTrue(filas.next(), "La tabla " + tabla + " debería existir");
                }
            }
        }
    }
}