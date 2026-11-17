package es.uclm.go.client.gui;

import es.uclm.go.client.NivelIA;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.Point;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Comprueba que JugadorAutomatico piensa en otro hilo y entrega el resultado en el de Swing. */
class JugadorAutomaticoTest {

    @Test
    void entregaLaJugadaEnElHiloDeSwing() throws Exception {
        CountDownLatch hecho = new CountDownLatch(1);
        AtomicReference<Optional<Point>> jugada = new AtomicReference<>();
        AtomicBoolean enSwing = new AtomicBoolean();
        AtomicReference<JugadorAutomatico> ia = new AtomicReference<>();

        SwingUtilities.invokeAndWait(() -> {
            ia.set(new JugadorAutomatico(NivelIA.FACIL, 0, e -> { }));
            ia.get().pensar(new GameState(9, 7.5), j -> {
                jugada.set(j);
                enSwing.set(SwingUtilities.isEventDispatchThread());
                hecho.countDown();
            });
            assertTrue(ia.get().isPensando());
        });

        assertTrue(hecho.await(5, TimeUnit.SECONDS), "No ha entregado la jugada");
        assertTrue(jugada.get().isPresent(), "Con el tablero vacío no debe pasar");
        assertTrue(enSwing.get());
        SwingUtilities.invokeAndWait(() -> assertFalse(ia.get().isPensando()));
    }

    @Test
    void siSeCancelaNoEntregaNada() throws Exception {
        List<Optional<Point>> entregadas = new ArrayList<>();
        AtomicReference<JugadorAutomatico> ia = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            ia.set(new JugadorAutomatico(NivelIA.NORMAL, 0, e -> { }));   // piensa 1 s
            ia.get().pensar(new GameState(9, 7.5), entregadas::add);
        });
        Thread.sleep(200);

        SwingUtilities.invokeAndWait(() -> ia.get().cancelar());
        Thread.sleep(1500);   // más de lo que habría tardado en pensar

        SwingUtilities.invokeAndWait(() -> {
            assertTrue(entregadas.isEmpty(), "Ha entregado una jugada después de cancelar");
            assertFalse(ia.get().isPensando());
        });
    }

    @Test
    void unaTareaNuevaSustituyeALaAnterior() throws Exception {
        List<String> entregadas = new ArrayList<>();
        CountDownLatch hecho = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            JugadorAutomatico ia = new JugadorAutomatico(NivelIA.NORMAL, 0, e -> { });
            ia.pensar(new GameState(9, 7.5), j -> entregadas.add("primera"));
            ia.setNivel(NivelIA.FACIL);   // cancela la primera
            assertEquals(NivelIA.FACIL, ia.getNivel());
            ia.pensar(new GameState(9, 7.5), j -> {
                entregadas.add("segunda");
                hecho.countDown();
            });
        });

        assertTrue(hecho.await(5, TimeUnit.SECONDS));
        Thread.sleep(1300);
        SwingUtilities.invokeAndWait(() -> assertEquals(List.of("segunda"), entregadas));
    }

    @Test
    void estimaLasMuertasEnOtroHilo() throws Exception {
        CountDownLatch hecho = new CountDownLatch(1);
        AtomicReference<Set<Point>> muertas = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> new JugadorAutomatico(NivelIA.FACIL, 0, e -> { })
                .estimarMuertas(new GameState(9, 7.5), m -> {
                    muertas.set(m);
                    hecho.countDown();
                }));

        assertTrue(hecho.await(5, TimeUnit.SECONDS));
        assertTrue(muertas.get().isEmpty());   // tablero vacío: no hay nada muerto
    }
}
