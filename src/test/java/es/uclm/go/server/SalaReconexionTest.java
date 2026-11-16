package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Qué pasa cuando a un jugador se le corta la conexión en mitad de una partida. */
class SalaReconexionTest {

    // Atributos
    private final RepositorioMemoria repo = new RepositorioMemoria();
    private final Sala sala = new Sala(repo);
    private final OyenteFalso oyente = new OyenteFalso();
    private final ParticipanteFalso ana = new ParticipanteFalso("ana");
    private final ParticipanteFalso luis = new ParticipanteFalso("luis");
    private final ParticipanteFalso eva = new ParticipanteFalso("eva");

    @AfterEach
    void cerrar() {
        sala.cerrar();
    }

    private void enviar(ParticipanteFalso p, String linea) {
        sala.procesar(p, Mensaje.parsear(linea));
    }

    /** ana (negras) y luis (blancas) juegan la partida 1; ana ya ha jugado en 4,4. */
    private void partidaEmpezada() {
        sala.setOyente(oyente);
        sala.entrar(ana, "ana", "a");
        sala.entrar(luis, "luis", "l");
        enviar(ana, "CREATE|9|7.5|NEGRA");
        enviar(luis, "JOIN|1");
        enviar(ana, "MOVE|4|4");
        ana.limpiar();
        luis.limpiar();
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
    void alCortarseLaConexionLaPartidaSigueYElRivalRecibeAway() {
        partidaEmpezada();

        sala.salir(luis);

        assertTrue(ana.getRecibidos().contains("AWAY|BLANCA|" + Protocol.PLAZO_RECONEXION_S));
        assertFalse(ana.haRecibidoAlgoQueEmpiecePor("GAME_OVER"));
        assertEquals(1, sala.getPartidas().size());
        assertEquals(List.of("ana"), sala.getNombresConectados());           // luis ya no está conectado...
        assertEquals("GAMES|1,ana,luis,9,JUGANDO,0,0,0,0", ana.getUltimo());   // ...pero su partida sigue
        assertEquals(1, sala.getPlanificador().getPendientes());             // el plazo para volver
        assertTrue(oyente.getRegistro().stream().anyMatch(l -> l.contains("luis ha perdido la conexión")));
    }

    @Test
    void siVuelveATiempoRecibeLaPartidaEnteraYSigueJugando() {
        partidaEmpezada();
        sala.salir(luis);
        ParticipanteFalso luisOtraVez = new ParticipanteFalso("luis");

        assertTrue(sala.entrar(luisOtraVez, "luis", "l"));

        assertEquals(List.of(
                "LOGIN_OK|luis",
                "START|1|9|7.5|ana|luis|BLANCA|0|0|0|0",
                "MOVED|NEGRA|4|4",
                "PLAYERS|ana,JUGANDO;luis,JUGANDO",
                "GAMES|1,ana,luis,9,JUGANDO,0,0,0,0"), luisOtraVez.getRecibidos());
        assertEquals("BACK|BLANCA", ana.getUltimoQueEmpiezaPor("BACK"));
        assertEquals(0, sala.getPlanificador().getPendientes());   // ya no hay plazo corriendo

        enviar(luisOtraVez, "MOVE|2|2");
        assertEquals("MOVED|BLANCA|2|2", ana.getUltimo());
        enviar(ana, "MOVE|6|6");
        assertEquals("MOVED|NEGRA|6|6", luisOtraVez.getUltimo());
        assertFalse(luis.haRecibidoAlgoQueEmpiecePor("MOVED|BLANCA"));   // la conexión vieja ya no recibe nada
    }

    @Test
    void siVuelveEnElRecuentoRecibeLasMuertasYQuienHaAceptado() {
        partidaEmpezada();
        enviar(luis, "PASS");
        enviar(ana, "PASS");
        enviar(ana, "MARK|4|4");
        enviar(ana, "ACCEPT");
        sala.salir(luis);
        ParticipanteFalso luisOtraVez = new ParticipanteFalso("luis");

        sala.entrar(luisOtraVez, "luis", "l");

        assertTrue(luisOtraVez.getRecibidos().contains("SCORING"));
        assertTrue(luisOtraVez.getRecibidos().contains("DEAD|4,4"));
        assertTrue(luisOtraVez.getRecibidos().contains("ACCEPTED|NEGRA"));
    }

    @Test
    void siNoVuelveATiempoPierdePorDesconexion() throws InterruptedException {
        sala.setPlazoReconexion(1);
        partidaEmpezada();

        sala.salir(luis);

        assertEquals("AWAY|BLANCA|1", ana.getUltimoQueEmpiezaPor("AWAY"));
        assertTrue(esperarA(() -> ana.haRecibidoAlgoQueEmpiecePor("GAME_OVER")), "El plazo no se ha cumplido");
        assertEquals("GAME_OVER|NEGRA|DESCONEXION|0.0|0.0", ana.getUltimoQueEmpiezaPor("GAME_OVER"));
        assertTrue(sala.getPartidas().isEmpty());
        assertEquals("GAMES|", ana.getUltimo());
        assertEquals(1, repo.getEstadisticas("ana").get().getGanadas());

        // Si entra después, ya no hay partida a la que volver: entra a la sala como siempre
        ParticipanteFalso luisTarde = new ParticipanteFalso("luis");
        sala.entrar(luisTarde, "luis", "l");
        assertFalse(luisTarde.haRecibidoAlgoQueEmpiecePor("START"));
    }

    @Test
    void conPlazoCeroSePierdeAlInstanteComoAntes() {
        sala.setPlazoReconexion(0);
        partidaEmpezada();

        sala.salir(luis);

        assertTrue(ana.getRecibidos().contains("GAME_OVER|NEGRA|DESCONEXION|0.0|0.0"));
        assertFalse(ana.haRecibidoAlgoQueEmpiecePor("AWAY"));
    }

    @Test
    void siLaPartidaAcabaMientrasEstaFueraSeAnulaElPlazo() {
        partidaEmpezada();
        sala.salir(luis);

        enviar(ana, "RESIGN");   // ana se cansa de esperar y abandona: gana luis, aunque no esté

        assertEquals(0, sala.getPlanificador().getPendientes());
        assertTrue(sala.getPartidas().isEmpty());
        assertEquals(1, repo.getEstadisticas("luis").get().getGanadas());
        ParticipanteFalso luisOtraVez = new ParticipanteFalso("luis");
        sala.entrar(luisOtraVez, "luis", "l");
        assertFalse(luisOtraVez.haRecibidoAlgoQueEmpiecePor("START"));
    }

    @Test
    void siSeCaenLosDosLaPartidaEsperaACualquieraDeEllos() {
        partidaEmpezada();
        sala.salir(luis);
        sala.salir(ana);
        assertEquals(2, sala.getPlanificador().getPendientes());

        ParticipanteFalso anaOtraVez = new ParticipanteFalso("ana");
        sala.entrar(anaOtraVez, "ana", "a");

        assertTrue(anaOtraVez.getRecibidos().contains("START|1|9|7.5|ana|luis|NEGRA|0|0|0|0"));
        assertEquals(1, sala.getPlanificador().getPendientes());   // sigue corriendo el plazo de luis
    }

    @Test
    void unEspectadorOAlguienQueEsperaRivalNoTienenPlazo() {
        partidaEmpezada();
        sala.entrar(eva, "eva", "e");
        enviar(eva, "WATCH|1");

        sala.salir(eva);

        assertEquals(0, sala.getPlanificador().getPendientes());
        assertFalse(ana.haRecibidoAlgoQueEmpiecePor("AWAY"));
        assertEquals(1, sala.getPartidas().size());
    }

    @Test
    void alCerrarLaSalaLasPartidasConAlguienFueraTerminanYSeGuardan() {
        partidaEmpezada();
        sala.salir(luis);

        sala.cerrar();

        assertEquals(1, repo.getPartidas().size());
        assertEquals(Protocol.MOTIVO_DESCONEXION, repo.getPartidas().get(0).getMotivo());
        assertTrue(sala.getPartidas().isEmpty());
    }

    @Test
    void noSePuedeEliminarAUnJugadorAlQueSeEstaEsperando() {
        partidaEmpezada();
        sala.salir(luis);

        assertFalse(sala.eliminarJugador("luis"));
        assertTrue(repo.getNombres().contains("luis"));
    }
}
