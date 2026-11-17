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
        Properties p = propiedades("jdbc:mysql://localhost:1/prueba", "ana", "secreta");
        p.setProperty(ConexionBD.CLAVE_POOL_ESPERA_MS, "300");   // para no esperar los 5 s por defecto
        ConexionBD bd = new ConexionBD(p);

        assertFalse(bd.probar());
        assertThrows(SQLException.class, bd::abrir);
        bd.cerrar();
    }

    @Test
    void losValoresDelPoolSonOpcionalesYDebenSerNumerosValidos() {
        Properties p = propiedades("jdbc:mysql://localhost/prueba", "ana", "secreta");
        assertEquals(10, new ConexionBD(p).getPoolMaximo());

        p.setProperty(ConexionBD.CLAVE_POOL_MAXIMO, " 3 ");
        assertEquals(3, new ConexionBD(p).getPoolMaximo());

        p.setProperty(ConexionBD.CLAVE_POOL_MAXIMO, "muchas");
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> new ConexionBD(p));
        assertTrue(e.getMessage().contains(ConexionBD.CLAVE_POOL_MAXIMO));

        p.setProperty(ConexionBD.CLAVE_POOL_MAXIMO, "0");
        assertThrows(IllegalStateException.class, () -> new ConexionBD(p));
    }

    @Test
    void sinAbrirNingunaConexionElPoolNoExisteYCerrarNoFalla() {
        ConexionBD bd = new ConexionBD(propiedades("jdbc:mysql://localhost/prueba", "ana", "secreta"));

        assertEquals(0, bd.getConexionesEnUso());
        assertEquals(0, bd.getConexionesLibres());
        assertEquals(0, bd.getHilosEsperando());
        bd.cerrar();
        bd.cerrar();
        assertThrows(SQLException.class, bd::abrir);   // cerrada: ya no presta conexiones
    }

    @Test
    void conMySQLArrancadoLasConexionesVuelvenAlPoolYSeReutilizan() throws SQLException {
        ConexionBD bd = new ConexionBD();
        assumeTrue(bd.probar(), "MySQL no responde: se salta la prueba con la base de datos real");

        long idPrimera;
        try (Connection conexion = bd.abrir()) {
            assertEquals(1, bd.getConexionesEnUso());
            idPrimera = idDeConexion(conexion);
        }
        assertEquals(0, bd.getConexionesEnUso());
        assertTrue(bd.getConexionesLibres() >= 1);
        try (Connection conexion = bd.abrir()) {
            // La misma conexión de MySQL de antes: no se ha abierto otra
            assertEquals(idPrimera, idDeConexion(conexion));
        }
        bd.cerrar();
    }

    @Test
    void conMySQLArrancadoSiElPoolEstaLlenoAbrirEsperaYFalla() throws SQLException {
        Properties p = propiedades(new ConexionBD().getUrl(), new ConexionBD().getUsuario(), "GoUclm_2026");
        p.setProperty(ConexionBD.CLAVE_POOL_MAXIMO, "1");
        p.setProperty(ConexionBD.CLAVE_POOL_ESPERA_MS, "300");
        ConexionBD bd = new ConexionBD(p);
        assumeTrue(bd.probar(), "MySQL no responde: se salta la prueba con la base de datos real");

        try (Connection unica = bd.abrir()) {
            assertThrows(SQLException.class, bd::abrir);   // la única conexión está prestada
        }
        try (Connection otraVez = bd.abrir()) {            // devuelta: se puede volver a pedir
            assertTrue(otraVez.isValid(2));
        }
        bd.cerrar();
    }

    /** El número que MySQL da a cada conexión: sirve para saber si dos son la misma. */
    private static long idDeConexion(Connection conexion) throws SQLException {
        try (Statement sentencia = conexion.createStatement();
             ResultSet fila = sentencia.executeQuery("SELECT CONNECTION_ID()")) {
            fila.next();
            return fila.getLong(1);
        }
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
        bd.cerrar();
    }
}
