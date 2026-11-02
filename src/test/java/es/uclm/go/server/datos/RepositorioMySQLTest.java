package es.uclm.go.server.datos;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.server.datos.RepositorioJugadores.ResultadoLogin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Prueba RepositorioMySQL contra la base de datos real (la de db.properties).
 * Solo usa jugadores cuyo nombre empieza por "prueba_" y los borra, con sus partidas,
 * antes y después de cada test. Si MySQL no responde, los tests se saltan.
 */
class RepositorioMySQLTest {

    // Constantes
    private static final String ANA = "prueba_ana";
    private static final String LUIS = "prueba_luis";
    private static final String EVA = "prueba_eva";

    // Atributos
    private final ConexionBD bd = new ConexionBD();
    private final RepositorioMySQL repo = new RepositorioMySQL(bd);

    @BeforeEach
    void prepararBaseDeDatos() throws SQLException {
        assumeTrue(bd.probar(), "MySQL no responde: se saltan las pruebas de RepositorioMySQL");
        borrarDatosDePrueba();
    }

    @AfterEach
    void limpiarBaseDeDatos() throws SQLException {
        if (bd.probar()) {
            borrarDatosDePrueba();
        }
    }

    /** Borra las partidas de los jugadores de prueba (y con ellas sus movimientos) y luego a ellos. */
    private void borrarDatosDePrueba() throws SQLException {
        String deFuera = "(SELECT id FROM jugador WHERE nombre LIKE 'prueba\\_%')";
        ejecutar("DELETE FROM partida WHERE negro_id IN " + deFuera + " OR blanco_id IN " + deFuera);
        ejecutar("DELETE FROM jugador WHERE nombre LIKE 'prueba\\_%'");
    }

    private void ejecutar(String sql) throws SQLException {
        try (Connection c = bd.abrir();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.executeUpdate();
        }
    }

    /** Devuelve la primera columna de la primera fila de una consulta con un parámetro de texto. */
    private String consultar(String sql, String parametro) throws SQLException {
        try (Connection c = bd.abrir();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, parametro);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next(), "La consulta no devuelve nada: " + sql);
                return rs.getString(1);
            }
        }
    }

    /** Id de la última partida de un jugador de prueba (como negras o como blancas). */
    private String ultimaPartida(String nombre) throws SQLException {
        return consultar("SELECT MAX(p.id) FROM partida p JOIN jugador j"
                + " ON p.negro_id = j.id OR p.blanco_id = j.id WHERE j.nombre = ?", nombre);
    }

    // Login

    @Test
    void registraYDespuesCompruebaLaContrasena() {
        assertEquals(ResultadoLogin.REGISTRADO, repo.login(ANA, "secreta"));
        assertEquals(ResultadoLogin.CORRECTO, repo.login(ANA, "secreta"));
        assertEquals(ResultadoLogin.CONTRASENA_INCORRECTA, repo.login(ANA, "otra"));
    }

    @Test
    void laContrasenaNoSeGuardaYLaSalHaceDistintosLosHashes() throws SQLException {
        repo.login(ANA, "1234");
        repo.login(LUIS, "1234");

        String hashAna = consultar("SELECT password_hash FROM jugador WHERE nombre = ?", ANA);
        String hashLuis = consultar("SELECT password_hash FROM jugador WHERE nombre = ?", LUIS);

        assertEquals(64, hashAna.length());
        assertEquals(32, consultar("SELECT salt FROM jugador WHERE nombre = ?", ANA).length());
        assertFalse(hashAna.contains("1234"));
        assertNotEquals(hashAna, hashLuis);   // misma contraseña, distinta sal
    }

    @Test
    void mayusculasYMinusculasSonJugadoresDistintos() {
        assertEquals(ResultadoLogin.REGISTRADO, repo.login("prueba_Ana", "a"));
        assertEquals(ResultadoLogin.REGISTRADO, repo.login(ANA, "b"));
        assertEquals(ResultadoLogin.CORRECTO, repo.login("prueba_Ana", "a"));
    }

    @Test
    void entrarApuntaElUltimoAcceso() throws SQLException {
        repo.login(ANA, "a");
        ejecutar("UPDATE jugador SET ultimo_acceso = NULL WHERE nombre = 'prueba_ana'");

        repo.login(ANA, "a");

        assertNotNull(consultar("SELECT ultimo_acceso FROM jugador WHERE nombre = ?", ANA));
    }

    // Estadísticas

    @Test
    void unJugadorNuevoEmpiezaSinPartidasYConElEloInicial() {
        repo.login(ANA, "a");

        Estadisticas e = repo.getEstadisticas(ANA).get();

        assertEquals(0, e.getPartidas());
        assertEquals(Estadisticas.ELO_INICIAL, e.getElo());
        assertTrue(repo.getEstadisticas("prueba_nadie").isEmpty());
    }

    // Partidas

    @Test
    void guardaLaPartidaConSusMovimientosYApuntaElResultado() throws SQLException {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");
        LocalDateTime inicio = LocalDateTime.now().withNano(0).minusMinutes(5);
        List<Movimiento> movimientos = new ArrayList<>();
        movimientos.add(Movimiento.colocar(1, Piedra.NEGRA, new Point(4, 4), 0, 1500));
        movimientos.add(Movimiento.pase(2, Piedra.BLANCA, 800));
        movimientos.add(Movimiento.pase(3, Piedra.NEGRA, 300));

        repo.registrarPartida(new PartidaTerminada(ANA, LUIS, Piedra.NEGRA, Protocol.MOTIVO_PUNTOS, 9, 7.5,
                new Score(81, 7.5), inicio, inicio.plusMinutes(5), movimientos));

        String id = ultimaPartida(ANA);
        assertEquals("NEGRA", consultar("SELECT resultado FROM partida WHERE id = ?", id));
        assertEquals("PUNTOS", consultar("SELECT motivo_fin FROM partida WHERE id = ?", id));
        assertEquals("81.0", consultar("SELECT puntos_negro FROM partida WHERE id = ?", id));
        assertEquals("7.5", consultar("SELECT komi FROM partida WHERE id = ?", id));
        assertEquals("3", consultar("SELECT COUNT(*) FROM movimiento WHERE partida_id = ?", id));
        assertEquals("4", consultar("SELECT x FROM movimiento WHERE numero = 1 AND partida_id = ?", id));
        assertNull(consultar("SELECT x FROM movimiento WHERE numero = 2 AND partida_id = ?", id));
        assertEquals("1500", consultar("SELECT tiempo_ms FROM movimiento WHERE numero = 1 AND partida_id = ?", id));
        assertEquals(1, repo.getEstadisticas(ANA).get().getGanadas());
        assertEquals(1, repo.getEstadisticas(LUIS).get().getPerdidas());
    }

    @Test
    void porAbandonoLosPuntosQuedanANull() throws SQLException {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");

        repo.registrarPartida(PartidasDePrueba.terminada(ANA, LUIS, Piedra.BLANCA));

        String id = ultimaPartida(ANA);
        assertEquals("ABANDONO", consultar("SELECT motivo_fin FROM partida WHERE id = ?", id));
        assertNull(consultar("SELECT puntos_negro FROM partida WHERE id = ?", id));
    }

    @Test
    void elEloSubeAlGanadorBajaAlPerdedorYNoCambiaEnUnEmpateEntreIguales() {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");

        repo.registrarPartida(PartidasDePrueba.terminada(LUIS, ANA, Piedra.VACIA));
        assertEquals(1200, repo.getEstadisticas(ANA).get().getElo());
        assertEquals(1, repo.getEstadisticas(ANA).get().getEmpatadas());

        repo.registrarPartida(PartidasDePrueba.terminada(ANA, LUIS, Piedra.NEGRA));
        assertEquals(1216, repo.getEstadisticas(ANA).get().getElo());
        assertEquals(1184, repo.getEstadisticas(LUIS).get().getElo());
    }

    @Test
    void siUnJugadorFueEliminadoLaPartidaSeGuardaSinElYSinCambiarElElo() throws SQLException {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");
        repo.eliminar(LUIS);

        repo.registrarPartida(PartidasDePrueba.terminada(ANA, LUIS, Piedra.BLANCA));

        String id = ultimaPartida(ANA);
        assertNull(consultar("SELECT blanco_id FROM partida WHERE id = ?", id));
        assertEquals(1, repo.getEstadisticas(ANA).get().getPerdidas());
        assertEquals(1200, repo.getEstadisticas(ANA).get().getElo());
    }

    @Test
    void alEliminarUnJugadorSusPartidasSeConservan() throws SQLException {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");
        repo.registrarPartida(PartidasDePrueba.terminada(ANA, LUIS, Piedra.NEGRA));
        String id = ultimaPartida(ANA);

        assertTrue(repo.eliminar(ANA));

        assertNull(consultar("SELECT negro_id FROM partida WHERE id = ?", id));
        assertEquals(1, repo.getEstadisticas(LUIS).get().getPerdidas());
    }

    // Ranking, nombres y eliminar

    @Test
    void rankingOrdenadoPorPorcentajeYConMinimoDePartidas() {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");
        repo.login(EVA, "e");
        for (int i = 0; i < 5; i++) {
            repo.registrarPartida(PartidasDePrueba.terminada(ANA, EVA, Piedra.NEGRA));           // ana 5-0
        }
        for (int i = 0; i < 5; i++) {
            Piedra ganador = i < 3 ? Piedra.NEGRA : Piedra.BLANCA;
            repo.registrarPartida(PartidasDePrueba.terminada(LUIS, ANA, ganador));              // luis 3-2
        }

        List<String> orden = new ArrayList<>();
        for (Estadisticas e : repo.ranking()) {
            orden.add(e.getNombre());
        }

        // ana: 7 de 10 (70 %), luis: 3 de 5 (60 %), eva: 0 de 5 (0 %)
        assertTrue(orden.indexOf(ANA) >= 0);
        assertTrue(orden.indexOf(ANA) < orden.indexOf(LUIS));
        assertTrue(orden.indexOf(LUIS) < orden.indexOf(EVA));
    }

    @Test
    void conMenosDelMinimoNoSeEntraEnElRanking() {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");
        for (int i = 0; i < RepositorioJugadores.MINIMO_PARTIDAS_RANKING - 1; i++) {
            repo.registrarPartida(PartidasDePrueba.terminada(ANA, LUIS, Piedra.NEGRA));
        }

        for (Estadisticas e : repo.ranking()) {
            assertNotEquals(ANA, e.getNombre());
        }
    }

    @Test
    void nombresEnOrdenAlfabeticoYEliminar() {
        repo.login(LUIS, "l");
        repo.login(ANA, "a");

        List<String> nombres = repo.getNombres();
        assertTrue(nombres.indexOf(ANA) < nombres.indexOf(LUIS));

        assertTrue(repo.eliminar(ANA));
        assertFalse(repo.eliminar(ANA));
        assertFalse(repo.getNombres().contains(ANA));
        assertEquals(ResultadoLogin.REGISTRADO, repo.login(ANA, "otra"));   // puede volver a registrarse
    }

    @Test
    void sinMySQLLanzaErrorBaseDatos() {
        Properties p = new Properties();
        p.setProperty(ConexionBD.CLAVE_URL, "jdbc:mysql://localhost:1/nada");
        p.setProperty(ConexionBD.CLAVE_USUARIO, "nadie");
        p.setProperty(ConexionBD.CLAVE_CONTRASENA, "");
        RepositorioMySQL sinServidor = new RepositorioMySQL(new ConexionBD(p));

        assertThrows(ErrorBaseDatos.class, () -> sinServidor.login(ANA, "a"));
    }
}