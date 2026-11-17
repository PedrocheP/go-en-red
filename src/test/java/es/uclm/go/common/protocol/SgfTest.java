package es.uclm.go.common.protocol;

import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.Score;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SgfTest {

    private static Repeticion partida(String motivo, Score puntos, int handicap, List<Movimiento> movimientos) {
        return new Repeticion(7, LocalDateTime.of(2026, 11, 2, 18, 0), 9, 6.5, "ana", "luis",
                Piedra.NEGRA, motivo, puntos, movimientos, handicap);
    }

    @Test
    void seEscribeConLaCabeceraLasJugadasYElResultado() {
        Repeticion r = partida(Protocol.MOTIVO_ABANDONO, null, 0, List.of(
                Movimiento.colocar(1, Piedra.NEGRA, new Point(4, 4), 0, 500),
                Movimiento.pase(2, Piedra.BLANCA, 300),
                Movimiento.colocar(3, Piedra.NEGRA, new Point(2, 6), 0, 500),
                Movimiento.abandono(4, Piedra.BLANCA, 100)));

        String sgf = Sgf.escribir(r);

        assertTrue(sgf.startsWith("(;GM[1]FF[4]CA[UTF-8]"), sgf);
        assertTrue(sgf.contains("SZ[9]KM[6.5]PB[ana]PW[luis]DT[2026-11-02]RE[B+R]"), sgf);
        assertTrue(sgf.contains(";B[ee];W[];B[cg])"), sgf);
    }

    @Test
    void loEscritoSeLeeIgual() {
        Repeticion original = partida(Protocol.MOTIVO_ABANDONO, null, 3, List.of(
                Movimiento.colocar(1, Piedra.BLANCA, new Point(4, 4), 0, 500),
                Movimiento.colocar(2, Piedra.NEGRA, new Point(4, 5), 0, 500),
                Movimiento.abandono(3, Piedra.BLANCA, 100)));

        Repeticion leida = Sgf.leer(Sgf.escribir(original));

        assertEquals(9, leida.getTamano());
        assertEquals(6.5, leida.getKomi());
        assertEquals(3, leida.getHandicap());
        assertEquals("ana", leida.getNegras());
        assertEquals(Piedra.NEGRA, leida.getGanador());
        assertEquals(Protocol.MOTIVO_ABANDONO, leida.getMotivo());
        assertEquals(3, leida.getMovimientos().size());   // el abandono se reconstruye a partir de RE
        assertEquals(new Point(4, 5), leida.getMovimientos().get(1).getCasilla().orElseThrow());
        assertEquals(Movimiento.Tipo.ABANDONO, leida.getMovimientos().get(2).getTipo());
    }

    @Test
    void porPuntosSoloSeGuardaLaDiferencia() {
        Repeticion r = partida(Protocol.MOTIVO_PUNTOS, new Score(45, 38.5), 0, List.of());

        assertTrue(Sgf.escribir(r).contains("RE[B+6.5]"));
        Repeticion leida = Sgf.leer(Sgf.escribir(r));
        assertEquals(Protocol.MOTIVO_PUNTOS, leida.getMotivo());
        assertEquals(6.5, leida.getPuntos().orElseThrow().getNegras() - leida.getPuntos().orElseThrow().getBlancas());
    }

    @Test
    void leeUnSgfDeOtroProgramaConVariantesYCapturas() {
        String sgf = """
                (;GM[1]FF[4]SZ[9]KM[7]PB[Negro \\] raro]PW[Blanco]RE[W+T]
                 C[un comentario con ; y ( dentro]
                 ;B[ba];W[aa]
                 (;B[ab]C[captura la blanca de la esquina];W[ee])
                 (;B[ii];W[hh]))
                """;

        Repeticion r = Sgf.leer(sgf);

        assertEquals("Negro ] raro", r.getNegras());
        assertEquals(Protocol.MOTIVO_TIEMPO, r.getMotivo());
        assertEquals(Piedra.BLANCA, r.getGanador());
        assertEquals(4, r.getMovimientos().size());   // la línea principal: ba, aa, ab, ee
        assertEquals(1, r.getMovimientos().get(2).getCapturas());
        assertEquals(new Point(4, 4), r.getMovimientos().get(3).getCasilla().orElseThrow());
    }

    @Test
    void unPaseAntiguoTtTambienSeEntiende() {
        Repeticion r = Sgf.leer("(;SZ[9];B[ee];W[tt];B[cc])");

        assertEquals(Movimiento.Tipo.PASE, r.getMovimientos().get(1).getTipo());
    }

    @Test
    void loQueNoSePuedeReproducirSeExplica() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> Sgf.leer("(;SZ[7];B[aa])"));
        assertTrue(e.getMessage().contains("9, 13 o 19"));
        assertThrows(IllegalArgumentException.class, () -> Sgf.leer("(;SZ[9];B[ee];W[ee])"));        // ocupada
        assertThrows(IllegalArgumentException.class, () -> Sgf.leer("(;SZ[9]AB[aa][bb];W[ee])"));   // ventaja rara
        assertThrows(IllegalArgumentException.class, () -> Sgf.leer("no es un sgf"));
        assertThrows(IllegalArgumentException.class, () -> Sgf.leer("(;GM[2]SZ[9])"));               // no es Go
    }
}
