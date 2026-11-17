package es.uclm.go.server;

import es.uclm.go.common.model.ControlTiempo;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.server.datos.PartidaTerminada;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Las partidas con límite de tiempo, con una hora falsa que los tests adelantan a mano. */
class GameSessionRelojTest {

    // Atributos
    private final RepositorioMemoria repo = new RepositorioMemoria();
    private final ParticipanteFalso ana = new ParticipanteFalso("ana");
    private final ParticipanteFalso luis = new ParticipanteFalso("luis");
    private final ParticipanteFalso eva = new ParticipanteFalso("eva");
    private long ahora = 5_000_000;

    /** Partida 9x9 con 60 s + 2x10 s: ana (negras) la crea y luis (blancas) se une. */
    private GameSession partidaEmpezada() {
        repo.login("ana", "a");
        repo.login("luis", "l");
        GameSession g = new GameSession(1, 9, 7.5, new ControlTiempo(60, 10, 2), () -> ahora,
                ana, Piedra.NEGRA, GuardadorPartidas.inmediato(repo));
        g.unir(luis);
        return g;
    }

    @Test
    void startLlevaElTiempoYDespuesLlegaElRelojConNegrasEnMarcha() {
        GameSession g = partidaEmpezada();

        assertEquals("START|1|9|7.5|ana|luis|NEGRA|60|10|2|0", ana.getUltimoQueEmpiezaPor("START"));
        assertEquals("CLOCK|NEGRA|60000|2|60000|60000|2|60000", ana.getUltimo());
        assertEquals("CLOCK|NEGRA|60000|2|60000|60000|2|60000", luis.getUltimo());
        assertTrue(g.tieneLimiteDeTiempo());
        assertEquals(80_000, g.getMsHastaCaer());
    }

    @Test
    void cadaJugadaDescuentaElTiempoGastadoYPasaElRelojAlRival() {
        GameSession g = partidaEmpezada();

        ahora += 12_000;
        g.jugar(ana, 4, 4);
        assertEquals("CLOCK|BLANCA|48000|2|48000|60000|2|60000", luis.getUltimo());

        ahora += 5_000;
        g.pasar(luis);
        assertEquals("CLOCK|NEGRA|48000|2|48000|55000|2|55000", ana.getUltimo());
    }

    @Test
    void unaJugadaNoValidaNoCambiaElReloj() {
        GameSession g = partidaEmpezada();
        g.jugar(ana, 4, 4);
        ana.limpiar();

        g.jugar(ana, 3, 3);   // no es su turno

        assertTrue(ana.getUltimo().startsWith("INVALID|"));
        assertFalse(ana.haRecibidoAlgoQueEmpiecePor("CLOCK"));
        assertEquals(80_000, g.getMsHastaCaer());   // sigue corriendo el de blancas, entero
    }

    @Test
    void enByoyomiElRelojMarcaElPeriodoYLosPeriodosQueQuedan() {
        GameSession g = partidaEmpezada();

        ahora += 75_000;   // el minuto, un periodo entero y 5 s del segundo
        g.jugar(ana, 4, 4);

        // a ana le queda un periodo, que vuelve a estar entero
        assertEquals("CLOCK|BLANCA|0|1|10000|60000|2|60000", ana.getUltimo());
    }

    @Test
    void alAgotarseElTiempoPierdeQuienTeniaElTurno() {
        GameSession g = partidaEmpezada();
        g.jugar(ana, 4, 4);

        ahora += 79_999;
        assertFalse(g.comprobarTiempo());
        ahora += 1;
        assertTrue(g.comprobarTiempo());

        assertEquals("GAME_OVER|NEGRA|TIEMPO|0.0|0.0", ana.getUltimo());
        assertTrue(g.estaTerminada());
        assertEquals(Protocol.MOTIVO_TIEMPO, g.getMotivoFin());
        assertEquals(-1, g.getMsHastaCaer());
        assertFalse(g.comprobarTiempo());   // ya ha terminado: no vuelve a terminar

        PartidaTerminada guardada = repo.getPartidas().get(0);
        assertEquals(Protocol.MOTIVO_TIEMPO, guardada.getMotivo());
        assertEquals(Piedra.NEGRA, guardada.getGanador());
        assertEquals(new ControlTiempo(60, 10, 2), guardada.getTiempo());
        assertEquals(1, guardada.getMovimientos().size());   // caer por tiempo no es un movimiento
    }

    @Test
    void unaJugadaQueLlegaTardeNoValeYSePierdePorTiempo() {
        GameSession g = partidaEmpezada();

        ahora += 80_000;
        g.jugar(ana, 4, 4);

        assertFalse(ana.haRecibidoAlgoQueEmpiecePor("MOVED"));
        assertEquals("GAME_OVER|BLANCA|TIEMPO|0.0|0.0", luis.getUltimo());
    }

    @Test
    void enElRecuentoNoCorreElTiempoYAlReanudarVuelveACorrer() {
        GameSession g = partidaEmpezada();
        g.pasar(ana);
        g.pasar(luis);
        assertEquals("CLOCK|VACIA|60000|2|60000|60000|2|60000", ana.getUltimo());
        assertEquals(-1, g.getMsHastaCaer());

        ahora += 500_000;   // discuten las piedras muertas todo lo que quieran
        assertFalse(g.comprobarTiempo());
        g.reanudar(ana);

        assertTrue(ana.getUltimo().startsWith("CLOCK|" + g.getEstado().getTurno().name() + "|60000|2|60000|60000"));
        assertEquals(80_000, g.getMsHastaCaer());
    }

    @Test
    void quienLlegaAMirarRecibeElRelojDeEseMomento() {
        GameSession g = partidaEmpezada();
        ahora += 10_000;
        g.jugar(ana, 4, 4);
        ahora += 3_000;

        g.mirar(eva);

        assertEquals("START|1|9|7.5|ana|luis|ESPECTADOR|60|10|2|0", eva.getRecibidos().get(0));
        assertEquals("CLOCK|BLANCA|50000|2|50000|57000|2|57000", eva.getUltimo());
    }

    @Test
    void sinLimiteNoSeEnviaRelojNiSeCaeNunca() {
        repo.login("ana", "a");
        repo.login("luis", "l");
        GameSession g = new GameSession(1, 9, 7.5, ControlTiempo.SIN_LIMITE, () -> ahora,
                ana, Piedra.NEGRA, GuardadorPartidas.inmediato(repo));
        g.unir(luis);
        ahora += 1_000_000_000L;
        g.jugar(ana, 4, 4);

        assertFalse(ana.haRecibidoAlgoQueEmpiecePor("CLOCK"));
        assertFalse(g.tieneLimiteDeTiempo());
        assertEquals(-1, g.getMsHastaCaer());
        assertFalse(g.comprobarTiempo());
        assertEquals("MOVED|NEGRA|4|4", luis.getUltimo());
    }
}
