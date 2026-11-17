package es.uclm.go.common.gui;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Protocol;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Comprueba qué puntos dibuja la gráfica y qué punto hay bajo el ratón. No muestra ninguna ventana. */
class GraficaEloTest {

    /** Partidas con los Elo indicados; la primera de la lista es la más reciente, como en el historial. */
    private static List<PartidaHistorial> partidas(int... elos) {
        List<PartidaHistorial> lista = new ArrayList<>();
        LocalDateTime t = LocalDateTime.of(2026, 11, 2, 18, 0);
        for (int i = 0; i < elos.length; i++) {
            lista.add(new PartidaHistorial(100 - i, t.minusHours(i), 9, Piedra.NEGRA, "luis", Piedra.NEGRA,
                    Protocol.MOTIVO_ABANDONO, null, 10, elos[i], 16));
        }
        return lista;
    }

    @Test
    void conMenosDeDosPuntosNoHayNadaQueElegir() {
        GraficaElo grafica = new GraficaElo(partidas(1216));
        grafica.setSize(400, 180);

        assertEquals(1, grafica.getNumeroPuntos());
        assertEquals(-1, grafica.indiceEn(52, 90));
    }

    @Test
    void elRatonEncimaDeUnPuntoLoEncuentra() {
        GraficaElo grafica = new GraficaElo(partidas(1248, 1232, 1216));   // la más antigua: 1216
        grafica.setSize(400, 180);
        List<Integer> elegidas = new ArrayList<>();
        grafica.setAlElegir(elegidas::add);

        // El punto más antiguo está en el borde izquierdo (x = 52) y el más reciente en el derecho
        int masAntiguo = -1;
        for (int y = 0; y < 180 && masAntiguo < 0; y++) {
            masAntiguo = grafica.indiceEn(52, y);
        }
        assertEquals(0, masAntiguo);
        assertEquals(-1, grafica.indiceEn(200, 0));   // lejos de cualquier punto

        grafica.elegir(2);
        assertEquals(List.of(100), elegidas);         // el más reciente es la partida 100
    }
}
