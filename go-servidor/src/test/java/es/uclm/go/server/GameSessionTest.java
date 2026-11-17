package es.uclm.go.server;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.model.Movimiento;
import es.uclm.go.server.datos.PartidaTerminada;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameSessionTest {

    // Atributos (JUnit crea un objeto nuevo para cada test, así que empiezan limpios)
    private final RepositorioMemoria repo = new RepositorioMemoria();
    private final ParticipanteFalso ana = new ParticipanteFalso("ana");
    private final ParticipanteFalso luis = new ParticipanteFalso("luis");
    private final ParticipanteFalso eva = new ParticipanteFalso("eva");

    /** Partida 9x9 con komi 7.5: ana (negras) la crea y luis (blancas) se une. */
    private GameSession partidaEmpezada() {
        repo.login("ana", "a");
        repo.login("luis", "l");
        GameSession g = new GameSession(1, 9, 7.5, ana, Piedra.NEGRA, repo);
        g.unir(luis);
        ana.limpiar();
        luis.limpiar();
        return g;
    }

    // Crear y unirse

    @Test
    void alUnirseLosDosRecibenStartConSuColor() {
        GameSession g = new GameSession(1, 9, 7.5, ana, Piedra.BLANCA, repo);
        assertEquals("ESPERANDO", g.getEstadoTexto());

        assertTrue(g.unir(luis));

        assertEquals("START|1|9|7.5|luis|ana|BLANCA|0|0|0|0", ana.getUltimo());
        assertEquals("START|1|9|7.5|luis|ana|NEGRA|0|0|0|0", luis.getUltimo());
        assertEquals("JUGANDO", g.getEstadoTexto());
    }

    @Test
    void unaPartidaCompletaNoAdmiteMasJugadores() {
        GameSession g = partidaEmpezada();

        assertFalse(g.unir(eva));
        assertTrue(eva.getUltimo().startsWith("ERROR|"));
    }

    @Test
    void datosNoValidosAlCrearDanError() {
        assertThrows(IllegalArgumentException.class, () -> new GameSession(1, 10, 7.5, ana, Piedra.NEGRA, repo));
        assertThrows(IllegalArgumentException.class, () -> new GameSession(1, 9, 6.25, ana, Piedra.NEGRA, repo));
        assertThrows(IllegalArgumentException.class, () -> new GameSession(1, 9, -1, ana, Piedra.NEGRA, repo));
        assertThrows(IllegalArgumentException.class, () -> new GameSession(1, 9, 7.5, ana, Piedra.VACIA, repo));
    }

    // Jugar

    @Test
    void unaJugadaLlegaALosDos() {
        GameSession g = partidaEmpezada();

        g.jugar(ana, 2, 3);

        assertEquals("MOVED|NEGRA|2|3", ana.getUltimo());
        assertEquals("MOVED|NEGRA|2|3", luis.getUltimo());
    }

    @Test
    void jugarFueraDeTurnoLlegaSoloAQuienJugo() {
        GameSession g = partidaEmpezada();

        g.jugar(luis, 2, 3);

        assertEquals("INVALID|NO_ES_TU_TURNO", luis.getUltimo());
        assertTrue(ana.getRecibidos().isEmpty());
    }

    @Test
    void sinRivalNoSePuedeJugar() {
        GameSession g = new GameSession(1, 9, 7.5, ana, Piedra.NEGRA, repo);

        g.jugar(ana, 2, 3);

        assertTrue(ana.getUltimo().startsWith("ERROR|"));
        assertEquals(0, g.getEstado().getNumeroJugada());
    }

    @Test
    void unEspectadorNoPuedeJugar() {
        GameSession g = partidaEmpezada();
        g.mirar(eva);

        g.jugar(eva, 2, 3);

        assertTrue(eva.getUltimo().startsWith("ERROR|"));
        assertEquals(0, g.getEstado().getNumeroJugada());
    }

    // Recuento

    @Test
    void dosPasesLlevanAlRecuento() {
        GameSession g = partidaEmpezada();

        g.pasar(ana);
        g.pasar(luis);

        assertEquals(List.of("PASSED|NEGRA", "PASSED|BLANCA", "SCORING"), ana.getRecibidos());
        assertEquals("RECUENTO", g.getEstadoTexto());
    }

    @Test
    void marcarEnviaElGrupoEnteroYDesmarcarLoQuita() {
        GameSession g = partidaEmpezada();
        g.jugar(ana, 0, 0);
        g.jugar(luis, 5, 5);
        g.jugar(ana, 1, 0);   // grupo negro de dos piedras: (0,0) y (1,0)
        g.pasar(luis);
        g.pasar(ana);

        g.marcar(luis, 0, 0);
        assertEquals("DEAD|0,0;1,0", ana.getUltimo());

        g.marcar(ana, 1, 0);
        assertEquals("DEAD|", luis.getUltimo());
    }

    @Test
    void marcarAnulaLasAceptaciones() {
        GameSession g = partidaEmpezada();
        g.jugar(ana, 4, 4);
        g.pasar(luis);
        g.pasar(ana);

        g.aceptar(ana);
        g.marcar(luis, 4, 4);   // cambia las muertas: ana tiene que volver a aceptar
        g.aceptar(luis);

        assertFalse(g.estaTerminada());
    }

    @Test
    void siAceptanLosDosTerminaPorPuntosYSeGuarda() {
        GameSession g = partidaEmpezada();
        g.jugar(ana, 4, 4);   // una piedra negra domina el tablero: 81 a 7.5
        g.pasar(luis);
        g.pasar(ana);

        g.aceptar(ana);
        g.aceptar(luis);

        assertEquals("GAME_OVER|NEGRA|PUNTOS|81.0|7.5", luis.getUltimo());
        assertTrue(g.estaTerminada());
        assertEquals(1, repo.getEstadisticas("ana").get().getGanadas());
        assertEquals(1, repo.getEstadisticas("luis").get().getPerdidas());
    }

    @Test
    void reanudarVuelveAJugar() {
        GameSession g = partidaEmpezada();
        g.pasar(ana);
        g.pasar(luis);

        g.reanudar(luis);

        assertEquals("RESUMED", ana.getUltimo());
        assertEquals("JUGANDO", g.getEstadoTexto());
    }

    @Test
    void fueraDelRecuentoNoSePuedeMarcar() {
        GameSession g = partidaEmpezada();
        g.jugar(ana, 4, 4);

        g.marcar(luis, 4, 4);

        assertTrue(luis.getUltimo().startsWith("ERROR|"));
    }

    // Abandono y desconexión

    @Test
    void abandonarDaLaVictoriaAlRival() {
        GameSession g = partidaEmpezada();

        g.abandonar(ana);

        assertEquals("GAME_OVER|BLANCA|ABANDONO|0.0|0.0", luis.getUltimo());
        assertEquals(1, repo.getEstadisticas("luis").get().getGanadas());
    }

    @Test
    void unaDesconexionDaLaVictoriaAlRival() {
        GameSession g = partidaEmpezada();

        g.salir(luis, true);

        assertEquals("GAME_OVER|NEGRA|DESCONEXION|0.0|0.0", ana.getUltimo());
        assertTrue(g.estaTerminada());
    }

    @Test
    void siElCreadorSeVaSinRivalSeCancelaSinResultado() {
        repo.login("ana", "a");
        GameSession g = new GameSession(1, 9, 7.5, ana, Piedra.NEGRA, repo);

        g.salir(ana, false);

        assertTrue(g.estaTerminada());
        assertEquals(0, repo.getEstadisticas("ana").get().getPartidas());
    }

    // Espectadores y chat

    @Test
    void unEspectadorQueLlegaAMitadRecibeTodoLoAnterior() {
        GameSession g = partidaEmpezada();
        g.jugar(ana, 2, 2);
        g.pasar(luis);
        g.pasar(ana);
        g.marcar(luis, 2, 2);
        g.aceptar(luis);

        assertTrue(g.mirar(eva));

        assertEquals(List.of(
                "START|1|9|7.5|ana|luis|ESPECTADOR|0|0|0|0",
                "MOVED|NEGRA|2|2",
                "PASSED|BLANCA",
                "PASSED|NEGRA",
                "SCORING",
                "DEAD|2,2",
                "ACCEPTED|BLANCA"), eva.getRecibidos());
    }

    @Test
    void elEspectadorRecibeLasJugadasYSalirNoAfectaALaPartida() {
        GameSession g = partidaEmpezada();
        g.mirar(eva);

        g.jugar(ana, 3, 3);
        assertEquals("MOVED|NEGRA|3|3", eva.getUltimo());

        g.salir(eva, true);
        assertFalse(g.estaTerminada());
        assertEquals(2, g.getParticipantes().size());
    }

    @Test
    void elChatLlegaATodos() {
        GameSession g = partidaEmpezada();
        g.mirar(eva);

        g.chat(luis, "buena jugada | de verdad");

        assertEquals("CHAT|luis|buena jugada | de verdad", ana.getUltimo());
        assertEquals("CHAT|luis|buena jugada | de verdad", eva.getUltimo());
    }

    // Lo que se guarda en la BBDD

    @Test
    void alTerminarSeGuardanLosMovimientosEnOrden() {
        GameSession g = partidaEmpezada();
        g.jugar(ana, 1, 0);
        g.jugar(luis, 0, 0);
        g.jugar(ana, 0, 1);    // captura la piedra blanca de la esquina
        g.pasar(luis);
        g.abandonar(ana);

        PartidaTerminada p = repo.getPartidas().get(0);
        List<Movimiento> m = p.getMovimientos();

        assertEquals("ana", p.getNegras());
        assertEquals(Piedra.BLANCA, p.getGanador());
        assertEquals(Protocol.MOTIVO_ABANDONO, p.getMotivo());
        assertTrue(p.getPuntos().isEmpty());
        assertEquals(9, p.getTamano());
        assertFalse(p.getFin().isBefore(p.getInicio()));
        assertEquals(5, m.size());
        assertEquals(new Point(1, 0), m.get(0).getCasilla().get());
        assertEquals(Piedra.BLANCA, m.get(1).getColor());
        assertEquals(1, m.get(2).getCapturas());
        assertEquals(Movimiento.Tipo.PASE, m.get(3).getTipo());
        assertEquals(Movimiento.Tipo.ABANDONO, m.get(4).getTipo());
        assertEquals(Piedra.NEGRA, m.get(4).getColor());
        for (int i = 0; i < m.size(); i++) {
            assertEquals(i + 1, m.get(i).getNumero());
            assertTrue(m.get(i).getTiempoMs() >= 0);
        }
    }

    @Test
    void porPuntosSeGuardaLaPuntuacion() {
        GameSession g = partidaEmpezada();
        g.jugar(ana, 4, 4);
        g.pasar(luis);
        g.pasar(ana);
        g.aceptar(ana);
        g.aceptar(luis);

        PartidaTerminada p = repo.getPartidas().get(0);

        assertEquals(Protocol.MOTIVO_PUNTOS, p.getMotivo());
        assertEquals(81.0, p.getPuntos().get().getNegras());
        assertEquals(7.5, p.getPuntos().get().getBlancas());
        assertEquals(3, p.getMovimientos().size());   // el recuento no cuenta como movimiento
    }

    @Test
    void lasJugadasNoValidasNoSeGuardanYLaDesconexionCuentaComoAbandono() {
        GameSession g = partidaEmpezada();
        g.jugar(ana, 2, 3);
        g.jugar(luis, 2, 3);   // ocupada
        g.jugar(ana, 5, 5);    // no es su turno
        g.jugar(luis, 3, 3);
        g.salir(luis, true);

        PartidaTerminada p = repo.getPartidas().get(0);

        assertEquals(Protocol.MOTIVO_DESCONEXION, p.getMotivo());
        assertEquals(3, p.getMovimientos().size());
        assertEquals(Movimiento.Tipo.ABANDONO, p.getMovimientos().get(2).getTipo());
        assertEquals(Piedra.BLANCA, p.getMovimientos().get(2).getColor());
    }

    @Test
    void unaPartidaCanceladaNoSeGuarda() {
        GameSession g = new GameSession(1, 9, 7.5, ana, Piedra.NEGRA, repo);

        g.salir(ana, false);

        assertTrue(repo.getPartidas().isEmpty());
    }

    @Test
    void siLaBBDDFallaLaPartidaTerminaIgualYSeAvisa() {
        RepositorioQueFalla roto = new RepositorioQueFalla();
        GameSession g = new GameSession(1, 9, 7.5, ana, Piedra.NEGRA, roto);
        g.unir(luis);
        roto.romper();

        g.abandonar(ana);

        assertTrue(g.estaTerminada());
        assertEquals(List.of("GAME_OVER|BLANCA|ABANDONO|0.0|0.0",
                "INFO|La partida no se ha podido guardar en la base de datos."), luis.getRecibidos().subList(1, 3));
        assertTrue(g.getErrorAlGuardar().contains("Communications link failure"));
    }
}
