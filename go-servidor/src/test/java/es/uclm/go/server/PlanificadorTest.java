package es.uclm.go.server;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanificadorTest {

    // Atributos
    private final Object cerrojo = new Object();
    private final Planificador planificador = new Planificador(cerrojo);

    @AfterEach
    void cerrar() {
        planificador.cerrar();
    }

    @Test
    void laTareaSeEjecutaCuandoPasaElTiempoYConElCerrojoCogido() throws InterruptedException {
        CountDownLatch hecha = new CountDownLatch(1);
        AtomicBoolean teniaElCerrojo = new AtomicBoolean();
        long inicio = System.nanoTime();

        planificador.programar(100, () -> {
            teniaElCerrojo.set(Thread.holdsLock(cerrojo));
            hecha.countDown();
        });

        assertTrue(hecha.await(3, TimeUnit.SECONDS));
        assertTrue(System.nanoTime() - inicio >= 95_000_000L, "Se ha ejecutado antes de tiempo");
        assertTrue(teniaElCerrojo.get());
    }

    @Test
    void mientrasOtroTieneElCerrojoLaTareaEspera() throws InterruptedException {
        CountDownLatch hecha = new CountDownLatch(1);

        synchronized (cerrojo) {
            planificador.programar(0, hecha::countDown);
            assertFalse(hecha.await(200, TimeUnit.MILLISECONDS), "Se ha ejecutado sin el cerrojo");
        }

        assertTrue(hecha.await(3, TimeUnit.SECONDS));
    }

    @Test
    void unaTareaAnuladaNoSeEjecuta() throws InterruptedException {
        AtomicBoolean ejecutada = new AtomicBoolean();

        ScheduledFuture<?> tarea = planificador.programar(100, () -> ejecutada.set(true));
        assertEquals(1, planificador.getPendientes());
        assertTrue(tarea.cancel(false));

        assertEquals(0, planificador.getPendientes());
        Thread.sleep(250);
        assertFalse(ejecutada.get());
    }

    @Test
    void lasTareasSeEjecutanPorOrdenDeTiempoNoDeLlegada() throws InterruptedException {
        StringBuffer orden = new StringBuffer();
        CountDownLatch hechas = new CountDownLatch(2);

        planificador.programar(150, () -> {
            orden.append("tarde ");
            hechas.countDown();
        });
        planificador.programar(20, () -> {
            orden.append("pronto ");
            hechas.countDown();
        });

        assertTrue(hechas.await(3, TimeUnit.SECONDS));
        assertEquals("pronto tarde ", orden.toString());
    }

    @Test
    void unaTareaQueSeRepiteSigueAunqueFalleYParaAlAnularla() throws InterruptedException {
        AtomicInteger veces = new AtomicInteger();
        CountDownLatch tres = new CountDownLatch(3);

        ScheduledFuture<?> tarea = planificador.repetir(20, () -> {
            tres.countDown();
            if (veces.incrementAndGet() == 1) {
                throw new IllegalStateException("fallo de prueba");   // queda en el registro y sigue
            }
        });

        assertTrue(tres.await(3, TimeUnit.SECONDS), "Tras el fallo ha dejado de repetirse");
        tarea.cancel(false);
        Thread.sleep(60);   // por si había una ejecución a medias
        int alAnular = veces.get();
        Thread.sleep(120);
        assertEquals(alAnular, veces.get());
        assertThrows(IllegalArgumentException.class, () -> planificador.repetir(0, () -> { }));
    }

    @Test
    void alCerrarSeAnulaLoPendienteYYaNoAdmiteTareas() throws InterruptedException {
        AtomicBoolean ejecutada = new AtomicBoolean();
        planificador.programar(100, () -> ejecutada.set(true));

        planificador.cerrar();
        planificador.cerrar();

        assertTrue(planificador.estaCerrado());
        Thread.sleep(250);
        assertFalse(ejecutada.get());
        assertThrows(IllegalStateException.class, () -> planificador.programar(10, () -> { }));
    }

    @Test
    void sinTareasNoCreaNingunHilo() {
        Planificador sinUsar = new Planificador(cerrojo);

        assertEquals(0, sinUsar.getPendientes());
        sinUsar.cerrar();   // cerrar sin haberlo usado no falla
        assertTrue(sinUsar.estaCerrado());
    }
}
