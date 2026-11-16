package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Partidas con límite de tiempo en la Sala: aquí el tiempo es de verdad, así que se usan tiempos muy cortos. */
class SalaRelojTest {

    // Atributos
    private final RepositorioMemoria repo = new RepositorioMemoria();
    private final Sala sala = new Sala(repo);
    private final OyenteFalso oyente = new OyenteFalso();
    private final ParticipanteFalso ana = new ParticipanteFalso("ana");
    private final ParticipanteFalso luis = new ParticipanteFalso("luis");

    @AfterEach
    void cerrar() {
        sala.cerrar();
    }

    private void enviar(ParticipanteFalso p, String linea) {
        sala.procesar(p, Mensaje.parsear(linea));
    }

    private void entranLosDos() {
        sala.entrar(ana, "ana", "a");
        sala.entrar(luis, "luis", "l");
        sala.setOyente(oyente);
    }

    /** Espera, como mucho cinco segundos, a que se cumpla una condición. */
    private static boolean esperarA(BooleanSupplier condicion) throws InterruptedException {
        long limite = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < limite) {
            if (condicion.getAsBoolean()) {
                return true;
            }
            Thread.sleep(10);
        }
        return condicion.getAsBoolean();
    }

    @Test
    void createConTiempoLoPasaAStart() {
        entranLosDos();

        enviar(ana, "CREATE|9|7.5|NEGRA|600|30|3");
        enviar(luis, "JOIN|1");

        assertEquals("START|1|9|7.5|ana|luis|BLANCA|600|30|3|0", luis.getUltimoQueEmpiezaPor("START"));
        assertTrue(luis.getUltimoQueEmpiezaPor("CLOCK").startsWith("CLOCK|NEGRA|600000|3|"));
        assertTrue(oyente.getRegistro().stream().anyMatch(l -> l.contains("10 min + 3x30 s")));
    }

    @Test
    void createSinTiempoSigueValiendoYNoTieneLimite() {
        entranLosDos();

        enviar(ana, "CREATE|9|7.5|NEGRA");
        enviar(luis, "JOIN|1");

        assertEquals("START|1|9|7.5|ana|luis|BLANCA|0|0|0|0", luis.getUltimoQueEmpiezaPor("START"));
    }

    @Test
    void elTiempoDeCreateDebeSerCoherenteYNoPasarseDelMaximo() {
        entranLosDos();

        assertThrows(IllegalArgumentException.class, () -> enviar(ana, "CREATE|9|7.5|NEGRA|600"));       // a medias
        assertThrows(IllegalArgumentException.class, () -> enviar(ana, "CREATE|9|7.5|NEGRA|600|30|0"));  // sin periodos
        assertThrows(IllegalArgumentException.class, () -> enviar(ana, "CREATE|9|7.5|NEGRA|-5|0|0"));
        assertThrows(IllegalArgumentException.class, () -> enviar(ana, "CREATE|9|7.5|NEGRA|999999|0|0"));
        assertTrue(sala.getPartidas().isEmpty());
    }

    @Test
    void siNadieJuegaLaBanderaCaeSolaYLaPartidaTerminaPorTiempo() throws InterruptedException {
        entranLosDos();
        enviar(ana, "CREATE|9|7.5|NEGRA|1|0|0");   // un segundo para toda la partida
        enviar(luis, "JOIN|1");

        assertTrue(esperarA(() -> ana.haRecibidoAlgoQueEmpiecePor("GAME_OVER")), "La bandera no ha caído");

        assertEquals("GAME_OVER|BLANCA|TIEMPO|0.0|0.0", ana.getUltimoQueEmpiezaPor("GAME_OVER"));
        assertTrue(sala.getPartidas().isEmpty());                       // la sala la ha quitado
        assertEquals("PLAYERS|ana,SALA;luis,SALA", luis.getUltimoQueEmpiezaPor("PLAYERS"));
        assertTrue(oyente.getUltimoRegistro().contains("gana luis (TIEMPO)"));
        assertEquals(0, sala.getPlanificador().getPendientes());
    }

    @Test
    void alJugarLaBanderaPasaAlRival() throws InterruptedException {
        entranLosDos();
        enviar(ana, "CREATE|9|7.5|NEGRA|1|0|0");
        enviar(luis, "JOIN|1");

        enviar(ana, "MOVE|4|4");   // ana juega a tiempo: ahora quien puede caer es luis

        assertTrue(esperarA(() -> luis.haRecibidoAlgoQueEmpiecePor("GAME_OVER")));
        assertEquals("GAME_OVER|NEGRA|TIEMPO|0.0|0.0", luis.getUltimoQueEmpiezaPor("GAME_OVER"));
    }

    @Test
    void siLaPartidaAcabaAntesSeAnulaLaCaidaPendiente() {
        entranLosDos();
        enviar(ana, "CREATE|9|7.5|NEGRA|600|0|0");
        enviar(luis, "JOIN|1");
        assertEquals(1, sala.getPlanificador().getPendientes());

        enviar(luis, "RESIGN");

        assertEquals(0, sala.getPlanificador().getPendientes());
    }

    @Test
    void enElRecuentoNoHayCaidaPendiente() {
        entranLosDos();
        enviar(ana, "CREATE|9|7.5|NEGRA|600|0|0");
        enviar(luis, "JOIN|1");

        enviar(ana, "PASS");
        enviar(luis, "PASS");
        assertEquals(0, sala.getPlanificador().getPendientes());

        enviar(ana, "RESUME");
        assertEquals(1, sala.getPlanificador().getPendientes());
    }
}
