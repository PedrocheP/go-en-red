package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Comprueba la regla de la Sala: con el cerrojo cogido no se espera a la base de datos.
 * Usa un guardador en segundo plano, como el servidor de verdad, y un repositorio cuyo
 * registrarPartida() se queda parado hasta que el test lo suelta.
 */
class SalaSinEsperasTest {

    // Atributos
    private final RepositorioGuardadoLento repo = new RepositorioGuardadoLento(true, 0);
    private final GuardadorPartidas guardador = GuardadorPartidas.enSegundoPlano(repo, 1, 0);
    private final Sala sala = new Sala(repo, guardador);
    private final OyenteFalso oyente = new OyenteFalso();
    private final ParticipanteFalso ana = new ParticipanteFalso("ana");
    private final ParticipanteFalso luis = new ParticipanteFalso("luis");
    private final ParticipanteFalso eva = new ParticipanteFalso("eva");
    private final ParticipanteFalso juan = new ParticipanteFalso("juan");

    @AfterEach
    void cerrar() {
        repo.soltar();
        guardador.cerrar();
    }

    /** ana y luis juegan la partida 1; eva y juan, la 2. */
    private void empezarDosPartidas() {
        sala.setOyente(oyente);
        sala.entrar(ana, "ana", "a");
        sala.entrar(luis, "luis", "l");
        sala.entrar(eva, "eva", "e");
        sala.entrar(juan, "juan", "j");
        sala.procesar(ana, Mensaje.parsear("CREATE|9|7.5|NEGRA"));
        sala.procesar(luis, Mensaje.parsear("JOIN|1"));
        sala.procesar(eva, Mensaje.parsear("CREATE|9|7.5|NEGRA"));
        sala.procesar(juan, Mensaje.parsear("JOIN|2"));
    }

    @Test
    void conLaBaseDeDatosParadaLaPartidaTerminaYLasDemasSiguenJugando() throws Exception {
        empezarDosPartidas();

        // ana abandona: la partida 1 hay que guardarla, y el repositorio no responde
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> sala.procesar(ana, Mensaje.parsear("RESIGN")));
        repo.esperarAQueEmpiece();

        assertEquals("GAME_OVER|BLANCA|ABANDONO|0.0|0.0", luis.getUltimoQueEmpiezaPor("GAME_OVER|"));
        assertTrue(repo.getPartidas().isEmpty(), "La partida no debería estar guardada todavía");
        // Mientras tanto, la partida 2 sigue como si nada
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> sala.procesar(eva, Mensaje.parsear("MOVE|2|2")));
        assertEquals("MOVED|NEGRA|2|2", juan.getUltimo());
    }

    @Test
    void alGuardarseLaPartidaLosDosJugadoresRecibenSusEstadisticasNuevas() {
        empezarDosPartidas();
        sala.procesar(ana, Mensaje.parsear("RESIGN"));
        assertFalse(ana.haRecibidoAlgoQueEmpiecePor("STATS|"));

        repo.soltar();
        guardador.cerrar();   // espera a que la partida esté guardada y avisada

        assertEquals(1, repo.getPartidas().size());
        assertTrue(ana.getUltimoQueEmpiezaPor("STATS|").startsWith("STATS|1|0|1|0|"));    // 1 jugada, 1 perdida
        assertTrue(luis.getUltimoQueEmpiezaPor("STATS|").startsWith("STATS|1|1|0|0|"));   // 1 jugada, 1 ganada
        assertFalse(eva.haRecibidoAlgoQueEmpiecePor("STATS|"));
    }

    @Test
    void siElGuardadoFallaQuedaEnElRegistroYSeAvisaALosJugadores() throws Exception {
        RepositorioGuardadoLento roto = new RepositorioGuardadoLento(false, 5);
        GuardadorPartidas conFallos = GuardadorPartidas.enSegundoPlano(roto, 2, 10);
        Sala otra = new Sala(roto, conFallos);
        otra.setOyente(oyente);
        otra.entrar(ana, "ana", "a");
        otra.entrar(luis, "luis", "l");
        otra.procesar(ana, Mensaje.parsear("CREATE|9|7.5|NEGRA"));
        otra.procesar(luis, Mensaje.parsear("JOIN|1"));

        otra.procesar(ana, Mensaje.parsear("RESIGN"));
        conFallos.cerrar();   // espera a que se rinda

        assertEquals(2, roto.getIntentos());
        assertTrue(oyente.getUltimoRegistro().startsWith("No se pudo guardar la partida 1"));
        assertTrue(luis.haRecibidoAlgoQueEmpiecePor("INFO|La partida no se ha podido guardar"));
    }

    @Test
    void lasConsultasNoEsperanAlCerrojoDeLaSala() throws Exception {
        empezarDosPartidas();
        Thread consulta = new Thread(() -> sala.procesar(eva, Mensaje.parsear("RANKING")));

        synchronized (sala) {   // como si otro hilo estuviera a mitad de una jugada
            consulta.start();
            consulta.join(2000);
            assertFalse(consulta.isAlive(), "RANKING se ha quedado esperando al cerrojo de la sala");
        }
        assertTrue(eva.getUltimo().startsWith("RANKING|"));
    }
}
