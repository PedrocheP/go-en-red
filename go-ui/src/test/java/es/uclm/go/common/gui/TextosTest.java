package es.uclm.go.common.gui;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Protocol;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextosTest {

    @Test
    void nombresColoresYMotivos() {
        assertEquals("(eliminado)", Textos.nombre(""));
        assertEquals("ana", Textos.nombre("ana"));
        assertEquals("Blancas", Textos.color(Piedra.BLANCA));
        assertEquals("desconexión", Textos.motivo(Protocol.MOTIVO_DESCONEXION));
    }

    @Test
    void frasesDelResultado() {
        assertEquals("Gana luis (blancas) por abandono",
                Textos.resultado(Piedra.BLANCA, "luis", Protocol.MOTIVO_ABANDONO, null));
        assertEquals("Gana ana (negras) por puntos: 45.5 a 38.0",
                Textos.resultado(Piedra.NEGRA, "ana", Protocol.MOTIVO_PUNTOS, new Score(45.5, 38)));
        assertEquals("Empate: 40.5 a 40.5",
                Textos.resultado(Piedra.VACIA, "", Protocol.MOTIVO_PUNTOS, new Score(40.5, 40.5)));
    }

    @Test
    void tiempoQueTardoEnJugar() {
        assertEquals("3,2 s", Textos.tiempo(3200));
        assertEquals("0,0 s", Textos.tiempo(40));
        assertEquals("1 min 05 s", Textos.tiempo(65_000));
    }

    @Test
    void nombreDeLaCasillaComoEnLosBordesDelTablero() {
        assertEquals("A9", BoardPanel.nombreCasilla(new Point(0, 0), 9));
        assertEquals("J1", BoardPanel.nombreCasilla(new Point(8, 8), 9));   // sin la letra I
        assertEquals("D4", BoardPanel.nombreCasilla(new Point(3, 15), 19));
    }

    @Test
    void eloConSuCambio() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 2, 18, 0);
        assertEquals("1216 (+16)", Textos.elo(new PartidaHistorial(1, t, 9, Piedra.NEGRA, "x", Piedra.NEGRA,
                Protocol.MOTIVO_ABANDONO, null, 1, 1216, 16)));
        assertEquals("1184 (-16)", Textos.elo(new PartidaHistorial(1, t, 9, Piedra.NEGRA, "x", Piedra.BLANCA,
                Protocol.MOTIVO_ABANDONO, null, 1, 1184, -16)));
        assertEquals("—", Textos.elo(new PartidaHistorial(1, t, 9, Piedra.NEGRA, "", Piedra.BLANCA,
                Protocol.MOTIVO_ABANDONO, null, 1, null, null)));
    }

    @Test
    void elRelojSeEscribeEnMinutosYSegundosRedondeandoHaciaArriba() {
        assertEquals("10:00", Textos.reloj(600_000));
        assertEquals("9:05", Textos.reloj(545_000));
        assertEquals("0:30", Textos.reloj(29_001));    // mientras quede algo del segundo 30, marca 30
        assertEquals("0:01", Textos.reloj(1));
        assertEquals("0:00", Textos.reloj(0));
        assertEquals("0:00", Textos.reloj(-50));
        assertEquals("1:02:30", Textos.reloj(3_750_000));
    }
}
