package es.uclm.go.server.datos;

import es.uclm.go.common.model.ControlTiempo;
import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Repeticion;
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
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CyclicBarrier;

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
        bd.cerrar();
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
    void guardaElTiempoConElQueSeJugo() throws SQLException {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");
        LocalDateTime inicio = LocalDateTime.now().withNano(0).minusMinutes(5);

        repo.registrarPartida(new PartidaTerminada(ANA, LUIS, Piedra.BLANCA, Protocol.MOTIVO_TIEMPO, 9, 7.5,
                null, inicio, inicio.plusMinutes(5), List.of(), new ControlTiempo(600, 30, 3)));
        String conTiempo = ultimaPartida(ANA);
        repo.registrarPartida(PartidasDePrueba.terminada(ANA, LUIS, Piedra.BLANCA));   // sin límite
        String sinLimite = ultimaPartida(ANA);

        assertEquals("TIEMPO", consultar("SELECT motivo_fin FROM partida WHERE id = ?", conTiempo));
        assertEquals("600", consultar("SELECT tiempo_principal_s FROM partida WHERE id = ?", conTiempo));
        assertEquals("30", consultar("SELECT byoyomi_s FROM partida WHERE id = ?", conTiempo));
        assertEquals("3", consultar("SELECT byoyomi_periodos FROM partida WHERE id = ?", conTiempo));
        assertEquals("0", consultar("SELECT tiempo_principal_s FROM partida WHERE id = ?", sinLimite));
    }

    @Test
    void guardaElHandicapYLaRepeticionLoDevuelve() throws SQLException {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");
        LocalDateTime inicio = LocalDateTime.now().withNano(0).minusMinutes(5);
        List<Movimiento> movimientos = List.of(Movimiento.colocar(1, Piedra.BLANCA, new Point(4, 4), 0, 900),
                Movimiento.abandono(2, Piedra.NEGRA, 500));

        repo.registrarPartida(new PartidaTerminada(ANA, LUIS, Piedra.BLANCA, Protocol.MOTIVO_ABANDONO, 9, 0.5,
                null, inicio, inicio.plusMinutes(5), movimientos, ControlTiempo.SIN_LIMITE, 3));

        String id = ultimaPartida(ANA);
        assertEquals("3", consultar("SELECT handicap FROM partida WHERE id = ?", id));
        assertEquals(3, repo.getRepeticion(Integer.parseInt(id)).orElseThrow().getHandicap());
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
        p.setProperty(ConexionBD.CLAVE_POOL_ESPERA_MS, "300");   // para no esperar los 5 s por defecto
        RepositorioMySQL sinServidor = new RepositorioMySQL(new ConexionBD(p));

        assertThrows(ErrorBaseDatos.class, () -> sinServidor.login(ANA, "a"));
    }

    // Ficha, historial y repetición

    @Test
    void laFichaTieneLaFechaDeRegistroYElUltimoAcceso() {
        LocalDateTime antes = LocalDateTime.now().withNano(0).minusSeconds(1);
        repo.login(ANA, "a");

        FichaJugador ficha = repo.getFicha(ANA).get();

        assertFalse(ficha.getFechaRegistro().isBefore(antes));
        assertTrue(ficha.getUltimoAcceso().isPresent());
        assertEquals(Estadisticas.ELO_INICIAL, ficha.getEstadisticas().getElo());
        assertTrue(repo.getFicha("prueba_nadie").isEmpty());
    }

    @Test
    void elHistorialVaDeLaMasRecienteALaMasAntiguaDesdeElPuntoDeVistaDelJugador() {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");
        LocalDateTime t = LocalDateTime.now().withNano(0).minusHours(1);
        repo.registrarPartida(new PartidaTerminada(ANA, LUIS, Piedra.NEGRA, Protocol.MOTIVO_ABANDONO, 9, 7.5,
                null, t, t.plusMinutes(1), List.of(Movimiento.abandono(1, Piedra.BLANCA, 10))));
        repo.registrarPartida(new PartidaTerminada(LUIS, ANA, Piedra.BLANCA, Protocol.MOTIVO_PUNTOS, 13, 7.5,
                new Score(40, 52.5), t, t.plusMinutes(2), List.of()));

        List<PartidaHistorial> h = repo.historial(ANA, 10);

        assertEquals(2, h.size());
        assertEquals(13, h.get(0).getTamano());                       // la más reciente primero
        assertEquals(Piedra.BLANCA, h.get(0).getMiColor());
        assertEquals(LUIS, h.get(0).getRival());
        assertEquals(PartidaHistorial.Resultado.GANADA, h.get(0).getResultado());
        assertEquals(52.5, h.get(0).getPuntos().get().getBlancas());
        assertEquals(PartidaHistorial.Resultado.GANADA, h.get(1).getResultado());
        assertEquals(1, h.get(1).getMovimientos());
        assertTrue(h.get(1).getPuntos().isEmpty());
        assertEquals(1, repo.historial(ANA, 1).size());
        assertEquals(PartidaHistorial.Resultado.PERDIDA, repo.historial(LUIS, 1).get(0).getResultado());
    }

    @Test
    void laRepeticionTraeLosMovimientosEnOrden() {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");
        LocalDateTime t = LocalDateTime.now().withNano(0);
        List<Movimiento> movimientos = List.of(
                Movimiento.colocar(1, Piedra.NEGRA, new Point(1, 0), 0, 1500),
                Movimiento.colocar(2, Piedra.BLANCA, new Point(0, 0), 0, 800),
                Movimiento.colocar(3, Piedra.NEGRA, new Point(0, 1), 1, 2300),
                Movimiento.pase(4, Piedra.BLANCA, 400),
                Movimiento.abandono(5, Piedra.NEGRA, 100));
        repo.registrarPartida(new PartidaTerminada(ANA, LUIS, Piedra.BLANCA, Protocol.MOTIVO_ABANDONO, 9, 6.5,
                null, t, t, movimientos));
        int id = repo.historial(ANA, 1).get(0).getId();

        Repeticion r = repo.getRepeticion(id).get();

        assertEquals(ANA, r.getNegras());
        assertEquals(6.5, r.getKomi());
        assertEquals(5, r.getMovimientos().size());
        assertEquals(new Point(0, 1), r.getMovimientos().get(2).getCasilla().get());
        assertEquals(1, r.getMovimientos().get(2).getCapturas());
        assertEquals(2300, r.getMovimientos().get(2).getTiempoMs());
        assertEquals(Movimiento.Tipo.PASE, r.getMovimientos().get(3).getTipo());
        assertEquals(Movimiento.Tipo.ABANDONO, r.getMovimientos().get(4).getTipo());
        assertTrue(repo.getRepeticion(-1).isEmpty());
    }

    @Test
    void siElRivalFueEliminadoAparecenSinNombre() {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");
        repo.registrarPartida(PartidasDePrueba.terminada(ANA, LUIS, Piedra.NEGRA));
        repo.eliminar(LUIS);

        PartidaHistorial fila = repo.historial(ANA, 10).get(0);

        assertEquals("", fila.getRival());
        assertEquals("", repo.getRepeticion(fila.getId()).get().getBlancas());
    }

    @Test
    void dosRegistrosALaVezDelMismoNombreNoFallan() throws Exception {
        CyclicBarrier salida = new CyclicBarrier(2);
        List<ResultadoLogin> resultados = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> errores = Collections.synchronizedList(new ArrayList<>());
        Runnable registrar = () -> {
            try {
                salida.await();                    // los dos hilos empiezan a la vez
                resultados.add(repo.login(ANA, "a"));
            } catch (Exception e) {
                errores.add(e);
            }
        };
        Thread uno = new Thread(registrar);
        Thread dos = new Thread(registrar);
        uno.start();
        dos.start();
        uno.join();
        dos.join();

        assertTrue(errores.isEmpty(), "Errores: " + errores);
        assertEquals(1, Collections.frequency(resultados, ResultadoLogin.REGISTRADO));
        assertEquals(1, Collections.frequency(resultados, ResultadoLogin.CORRECTO));
    }

    @Test
    void elEloDeCadaPartidaQuedaGuardadoConSuCambio() throws SQLException {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");

        repo.registrarPartida(PartidasDePrueba.terminada(ANA, LUIS, Piedra.NEGRA));   // ana gana: 1216 y 1184
        repo.registrarPartida(PartidasDePrueba.terminada(LUIS, ANA, Piedra.NEGRA));   // luis, más flojo, gana

        List<PartidaHistorial> h = repo.historial(ANA, 2);
        assertEquals(1216, h.get(1).getElo().getAsInt());
        assertEquals(16, h.get(1).getCambioElo().getAsInt());
        assertEquals(1199, h.get(0).getElo().getAsInt());     // perder contra uno más flojo cuesta más de 16
        assertEquals(-17, h.get(0).getCambioElo().getAsInt());
        assertEquals(1199, repo.getEstadisticas(ANA).get().getElo());
        String id = String.valueOf(h.get(0).getId());
        assertEquals("1201", consultar("SELECT elo_negro FROM partida WHERE id = ?", id));
        assertEquals("17", consultar("SELECT cambio_negro FROM partida WHERE id = ?", id));
    }

    @Test
    void siUnJugadorFueEliminadoLaPartidaNoTieneElo() {
        repo.login(ANA, "a");
        repo.login(LUIS, "l");
        repo.eliminar(LUIS);

        repo.registrarPartida(PartidasDePrueba.terminada(ANA, LUIS, Piedra.NEGRA));

        assertTrue(repo.historial(ANA, 1).get(0).getElo().isEmpty());
    }
}
