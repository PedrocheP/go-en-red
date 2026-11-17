package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Los límites de la Sala contra abusos: contraseñas a ciegas y chat a toda velocidad. */
class SalaLimitesTest {

    // Atributos
    private final RepositorioMemoria repo = new RepositorioMemoria();
    private final Sala sala = new Sala(repo);
    private final OyenteFalso oyente = new OyenteFalso();
    private final ParticipanteFalso ana = new ParticipanteFalso("ana");
    private final ParticipanteFalso luis = new ParticipanteFalso("luis");

    @BeforeEach
    void preparar() {
        sala.setOyente(oyente);
        repo.login("ana", "buena");   // ana ya está registrada
    }

    @Test
    void trasVariasContrasenasIncorrectasSeBloqueaLaDireccion() {
        for (int i = 0; i < Sala.INTENTOS_MAXIMOS; i++) {
            assertFalse(sala.entrar(ana, "ana", "mala" + i));
            assertEquals("LOGIN_ERROR|La contraseña no es correcta.", ana.getUltimo());
        }

        // Ahora ni siquiera con la contraseña buena: la dirección está bloqueada
        assertFalse(sala.entrar(ana, "ana", "buena"));

        assertTrue(ana.getUltimo().startsWith("LOGIN_ERROR|Demasiadas contraseñas incorrectas"));
        assertTrue(oyente.getUltimoRegistro().contains("intento bloqueado"));
        assertTrue(sala.getNombresConectados().isEmpty());
    }

    @Test
    void unosPocosFallosNoImpidenEntrarDespues() {
        for (int i = 0; i < Sala.INTENTOS_MAXIMOS - 1; i++) {
            sala.entrar(ana, "ana", "mala" + i);
        }

        assertTrue(sala.entrar(ana, "ana", "buena"));
    }

    @Test
    void quienEscribeDemasiadoRapidoEnElChatRecibeUnError() {
        sala.entrar(ana, "ana", "buena");
        sala.entrar(luis, "luis", "l");
        luis.limpiar();

        for (int i = 0; i < Sala.CHAT_MAXIMO; i++) {
            sala.procesar(ana, Mensaje.parsear("CHAT|hola " + i));
        }
        sala.procesar(ana, Mensaje.parsear("CHAT|uno de más"));

        assertTrue(ana.getUltimo().startsWith("ERROR|Estás escribiendo demasiado rápido"));
        assertEquals(Sala.CHAT_MAXIMO, luis.getRecibidos().size());   // el de más no le ha llegado
        assertEquals("CHAT|ana|hola " + (Sala.CHAT_MAXIMO - 1), luis.getUltimo());
    }

    @Test
    void elLimiteDelChatEsPorJugador() {
        sala.entrar(ana, "ana", "buena");
        sala.entrar(luis, "luis", "l");
        for (int i = 0; i <= Sala.CHAT_MAXIMO; i++) {
            sala.procesar(ana, Mensaje.parsear("CHAT|hola " + i));
        }

        sala.procesar(luis, Mensaje.parsear("CHAT|yo sí puedo"));

        assertEquals("CHAT|luis|yo sí puedo", luis.getUltimo());
    }

    @Test
    void unMensajeDeChatDemasiadoLargoSeRechaza() {
        sala.entrar(ana, "ana", "buena");
        sala.entrar(luis, "luis", "l");
        luis.limpiar();

        sala.procesar(ana, Mensaje.parsear("CHAT|" + "x".repeat(Protocol.LONGITUD_MAXIMA_CHAT + 1)));
        assertTrue(ana.getUltimo().startsWith("ERROR|El mensaje es demasiado largo"));
        assertTrue(luis.getRecibidos().isEmpty());

        sala.procesar(ana, Mensaje.parsear("CHAT|" + "x".repeat(Protocol.LONGITUD_MAXIMA_CHAT)));
        assertEquals(1, luis.getRecibidos().size());
    }
}
