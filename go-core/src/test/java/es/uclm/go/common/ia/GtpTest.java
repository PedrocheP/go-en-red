package es.uclm.go.common.ia;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GtpTest {

    /** Pasa las órdenes por la IA (pensando muy poco) y devuelve todo lo que contesta. */
    private static String conversar(Gtp gtp, String ordenes) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        gtp.atender(new StringReader(ordenes), new PrintStream(bytes, true, StandardCharsets.UTF_8));
        return bytes.toString(StandardCharsets.UTF_8);
    }

    @Test
    void contestaALasOrdenesBasicasConSuNumero() throws IOException {
        String r = conversar(new Gtp(50, 1), "1 protocol_version\n2 name\nknown_command genmove\n"
                + "known_command volar\n3 volar\n");

        assertTrue(r.startsWith("=1 2\n\n=2 Go en red (UCLM)\n\n"), r);
        assertTrue(r.contains("= true\n\n= false\n\n"));
        assertTrue(r.contains("?3 unknown command\n\n"));
    }

    @Test
    void lasCoordenadasSonLasDeGtpSinLaIYConLaFila1Abajo() {
        Gtp gtp = new Gtp(50, 1);
        gtp.ejecutar("boardsize", new String[] {"9"});

        assertEquals(new Point(0, 8), gtp.aPunto("A1"));
        assertEquals(new Point(8, 0), gtp.aPunto("J9"));   // la I no existe: J es la novena
        assertEquals("D4", gtp.aVertice(new Point(3, 5)));
    }

    @Test
    void playAplicaLasJugadasYRechazaLasIlegales() throws IOException {
        Gtp gtp = new Gtp(50, 1);

        String r = conversar(gtp, "boardsize 9\nclear_board\nplay b E5\nplay w e5\nplay w Z1\nplay w pass\n");

        assertEquals(Piedra.NEGRA, gtp.getEstado().getTablero().get(new Point(4, 4)));
        assertTrue(r.contains("? illegal move"));
        assertTrue(r.contains("? invalid coordinate"));
    }

    @Test
    void genmoveJuegaUnaJugadaLegalConElColorPedidoAunqueNoLeToque() throws IOException {
        Gtp gtp = new Gtp(100, 2);

        String r = conversar(gtp, "boardsize 9\nplay b E5\ngenmove b\n");

        String jugada = r.substring(r.lastIndexOf("= ") + 2).trim();
        assertTrue(jugada.matches("[A-HJ][1-9]|pass"), jugada);
        if (!jugada.equals("pass")) {
            assertEquals(Piedra.NEGRA, gtp.getEstado().getTablero().get(gtp.aPunto(jugada)));
        }
    }

    @Test
    void undoVuelveAtrasYFinalScoreDaElResultado() throws IOException {
        Gtp gtp = new Gtp(50, 1);

        String r = conversar(gtp, "boardsize 9\nkomi 6.5\nplay b E5\nundo\nundo\nfinal_score\n");

        assertEquals(Piedra.VACIA, gtp.getEstado().getTablero().get(new Point(4, 4)));
        assertTrue(r.contains("? cannot undo"));
        assertTrue(r.contains("= W+6.5"), r);   // tablero vacío: solo cuenta el komi
    }

    @Test
    void quitTerminaLaConversacion() throws IOException {
        String r = conversar(new Gtp(50, 1), "quit\nname\n");

        assertEquals("= \n\n", r);
    }

    @Test
    void conLaRedJuegaEn9x9() throws IOException {
        Gtp gtp = new Gtp(200, IAPuct.experta(1));
        String r = conversar(gtp, "boardsize 9\nclear_board\ngenmove b\n");
        assertTrue(r.matches("(?s)=\\s+=\\s+= [A-HJ][1-9]\\s+"), r);
    }
}
