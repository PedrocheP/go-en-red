package es.uclm.go.server;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.server.datos.PartidaTerminada;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuardadorPartidasTest {

    /** Apunta el resultado del guardado y permite esperar a que llegue. */
    private static final class Apuntador implements GuardadorPartidas.Resultado {

        private final CountDownLatch avisado = new CountDownLatch(1);
        private volatile boolean guardada;
        private volatile String detalle = "";

        @Override
        public void guardada() {
            guardada = true;
            avisado.countDown();
        }

        @Override
        public void noGuardada(String detalle) {
            this.detalle = detalle;
            avisado.countDown();
        }

        boolean esperar() throws InterruptedException {
            return avisado.await(5, TimeUnit.SECONDS);
        }

        boolean yaAvisado() {
            return avisado.getCount() == 0;
        }
    }

    private static PartidaTerminada partida() {
        LocalDateTime ahora = LocalDateTime.now();
        return new PartidaTerminada("ana", "luis", Piedra.NEGRA, Protocol.MOTIVO_ABANDONO, 9, 7.5, null,
                ahora.minusMinutes(5), ahora, List.of());
    }

    @Test
    void elInmediatoGuardaYAvisaAntesDeVolver() {
        RepositorioGuardadoLento repo = new RepositorioGuardadoLento(false, 0);
        GuardadorPartidas guardador = GuardadorPartidas.inmediato(repo);
        Apuntador resultado = new Apuntador();

        guardador.guardar(partida(), resultado);

        assertTrue(resultado.guardada);
        assertEquals(1, repo.getPartidas().size());
        assertFalse(guardador.isEnSegundoPlano());
    }

    @Test
    void elInmediatoNoReintenta() {
        RepositorioGuardadoLento repo = new RepositorioGuardadoLento(false, 1);
        Apuntador resultado = new Apuntador();

        GuardadorPartidas.inmediato(repo).guardar(partida(), resultado);

        assertFalse(resultado.guardada);
        assertTrue(resultado.detalle.contains("Communications link failure"));
        assertEquals(1, repo.getIntentos());
    }

    @Test
    void enSegundoPlanoGuardarVuelveSinEsperarALaBaseDeDatos() throws Exception {
        RepositorioGuardadoLento repo = new RepositorioGuardadoLento(true, 0);
        GuardadorPartidas guardador = GuardadorPartidas.enSegundoPlano(repo, 1, 0);
        Apuntador resultado = new Apuntador();
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(2), () -> guardador.guardar(partida(), resultado));
            repo.esperarAQueEmpiece();
            assertFalse(resultado.yaAvisado(), "Ha avisado antes de que la base de datos respondiera");

            repo.soltar();

            assertTrue(resultado.esperar());
            assertTrue(resultado.guardada);
            assertEquals(1, repo.getPartidas().size());
        } finally {
            repo.soltar();
            guardador.cerrar();
        }
    }

    @Test
    void siFallaLoVuelveAIntentarHastaConseguirlo() throws Exception {
        RepositorioGuardadoLento repo = new RepositorioGuardadoLento(false, 2);   // falla dos veces
        GuardadorPartidas guardador = GuardadorPartidas.enSegundoPlano(repo, 3, 10);
        Apuntador resultado = new Apuntador();

        guardador.guardar(partida(), resultado);

        assertTrue(resultado.esperar());
        assertTrue(resultado.guardada);
        assertEquals(3, repo.getIntentos());
        assertEquals(1, repo.getPartidas().size());
        guardador.cerrar();
    }

    @Test
    void seRindeAlAgotarLosIntentosYAvisaDelMotivo() throws Exception {
        RepositorioGuardadoLento repo = new RepositorioGuardadoLento(false, 10);
        GuardadorPartidas guardador = GuardadorPartidas.enSegundoPlano(repo, 3, 10);
        Apuntador resultado = new Apuntador();

        guardador.guardar(partida(), resultado);

        assertTrue(resultado.esperar());
        assertFalse(resultado.guardada);
        assertTrue(resultado.detalle.contains("Communications link failure"));
        assertEquals(3, repo.getIntentos());
        assertTrue(repo.getPartidas().isEmpty());
        guardador.cerrar();
    }

    @Test
    void guardaLasPartidasEnElOrdenEnQueTerminan() throws Exception {
        RepositorioGuardadoLento repo = new RepositorioGuardadoLento(false, 0);
        GuardadorPartidas guardador = GuardadorPartidas.enSegundoPlano(repo, 1, 0);
        LocalDateTime ahora = LocalDateTime.now();

        for (int komi = 0; komi < 20; komi++) {
            guardador.guardar(new PartidaTerminada("ana", "luis", Piedra.NEGRA, Protocol.MOTIVO_ABANDONO, 9, komi,
                    null, ahora, ahora, List.of()), new Apuntador());
        }
        guardador.cerrar();   // espera a que se guarden todas

        List<PartidaTerminada> guardadas = repo.getPartidas();
        assertEquals(20, guardadas.size());
        for (int komi = 0; komi < 20; komi++) {
            assertEquals(komi, guardadas.get(komi).getKomi());
        }
    }

    @Test
    void cerrarEsperaALasPartidasPendientes() throws Exception {
        RepositorioGuardadoLento repo = new RepositorioGuardadoLento(true, 0);
        GuardadorPartidas guardador = GuardadorPartidas.enSegundoPlano(repo, 1, 0);
        Apuntador resultado = new Apuntador();
        guardador.guardar(partida(), resultado);
        repo.esperarAQueEmpiece();

        Thread soltador = new Thread(() -> {
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                // se suelta igualmente
            }
            repo.soltar();
        });
        soltador.start();
        guardador.cerrar();

        assertTrue(resultado.guardada, "cerrar() ha vuelto antes de que se guardara la partida pendiente");
    }

    @Test
    void trasCerrarYaNoAdmitePartidasYLoAvisa() {
        RepositorioGuardadoLento repo = new RepositorioGuardadoLento(false, 0);
        GuardadorPartidas guardador = GuardadorPartidas.enSegundoPlano(repo, 1, 0);
        guardador.cerrar();
        Apuntador resultado = new Apuntador();

        guardador.guardar(partida(), resultado);

        assertTrue(resultado.yaAvisado());
        assertFalse(resultado.guardada);
        assertTrue(repo.getPartidas().isEmpty());
    }
}
