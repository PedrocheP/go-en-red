package es.uclm.go.server;

import es.uclm.go.common.model.ControlTiempo;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pedir deshacer la última jugada. */
class GameSessionDeshacerTest {

    // Atributos
    private final RepositorioMemoria repo = new RepositorioMemoria();
    private final ParticipanteFalso ana = new ParticipanteFalso("ana");
    private final ParticipanteFalso luis = new ParticipanteFalso("luis");
    private final ParticipanteFalso eva = new ParticipanteFalso("eva");
    private long ahora = 1_000_000;

    /** ana (negras) contra luis (blancas) en un 9x9 con 10 minutos; ana ya ha jugado en 4,4. */
    private GameSession partidaConUnaJugada() {
        repo.login("ana", "a");
        repo.login("luis", "l");
        GameSession g = new GameSession(1, 9, 7.5, new ControlTiempo(600, 0, 0), () -> ahora,
                ana, Piedra.NEGRA, GuardadorPartidas.inmediato(repo));
        g.unir(luis);
        g.jugar(ana, 4, 4);
        ana.limpiar();
        luis.limpiar();
        return g;
    }

    @Test
    void elRivalRecibeLaPeticionYAlConcederlaSeVuelveAtras() {
        GameSession g = partidaConUnaJugada();
        g.mirar(eva);
        eva.limpiar();

        g.deshacer(ana);
        assertEquals("UNDO|NEGRA", luis.getUltimo());
        assertTrue(ana.getUltimo().startsWith("INFO|Has pedido deshacer"));

        g.deshacer(luis);   // luis lo concede

        assertTrue(ana.getRecibidos().contains("UNDONE|NEGRA"));
        assertTrue(eva.getRecibidos().contains("UNDONE|NEGRA"));
        assertEquals(Piedra.VACIA, g.getEstado().getTablero().get(new Point(4, 4)));
        assertEquals(Piedra.NEGRA, g.getEstado().getTurno());
        assertEquals(0, g.getEstado().getNumeroJugada());
        assertTrue(ana.getUltimo().startsWith("CLOCK|NEGRA|"));   // vuelve a correr el tiempo de ana
    }

    @Test
    void trasDeshacerSeJuegaComoSiLaJugadaNoHubieraExistido() {
        GameSession g = partidaConUnaJugada();
        g.deshacer(ana);
        g.deshacer(luis);

        g.jugar(ana, 2, 2);
        g.jugar(luis, 4, 4);   // la casilla vuelve a estar libre
        g.abandonar(ana);

        assertEquals(3, repo.getPartidas().get(0).getMovimientos().size());   // la deshecha no se guarda
        assertEquals(new Point(2, 2), repo.getPartidas().get(0).getMovimientos().get(0).getCasilla().orElseThrow());
    }

    @Test
    void quienLlegaDespuesNoVeLaJugadaDeshecha() {
        GameSession g = partidaConUnaJugada();
        g.deshacer(ana);
        g.deshacer(luis);

        g.mirar(eva);

        assertFalse(eva.haRecibidoAlgoQueEmpiecePor("MOVED"));
    }

    @Test
    void siElRivalJuegaOLoRechazaSeAvisaYNoSeDeshace() {
        GameSession g = partidaConUnaJugada();
        g.deshacer(ana);
        g.rechazarDeshacer(luis);
        assertEquals("UNDO_DECLINE", ana.getUltimo());

        g.deshacer(ana);
        g.jugar(luis, 2, 2);   // juega sin contestar: es un no
        assertTrue(ana.getRecibidos().contains("UNDO_DECLINE"));
        assertEquals(Piedra.NEGRA, g.getEstado().getTablero().get(new Point(4, 4)));

        g.deshacer(luis);      // ahora UNDO de luis es una petición suya, no una concesión
        assertEquals("UNDO|BLANCA", ana.getUltimo());
    }

    @Test
    void soloSePuedeDeshacerLaPropiaUltimaJugada() {
        GameSession g = partidaConUnaJugada();

        g.deshacer(luis);   // la última jugada es de ana

        assertTrue(luis.getUltimo().startsWith("ERROR|"));
        assertFalse(ana.haRecibidoAlgoQueEmpiecePor("UNDO"));
    }

    @Test
    void tambienSeDeshaceUnPaseYEnElRecuentoNoSePuede() {
        GameSession g = partidaConUnaJugada();
        g.pasar(luis);
        g.deshacer(luis);
        g.deshacer(ana);
        assertEquals(0, g.getEstado().getPasesConsecutivos());
        assertEquals(Piedra.BLANCA, g.getEstado().getTurno());

        g.pasar(luis);
        g.pasar(ana);   // recuento
        g.deshacer(ana);
        assertTrue(ana.getUltimo().startsWith("ERROR|"));
    }

    @Test
    void losEspectadoresNoPuedenPedirlo() {
        GameSession g = partidaConUnaJugada();
        g.mirar(eva);

        g.deshacer(eva);

        assertTrue(eva.getUltimo().startsWith("ERROR|"));
    }
}
