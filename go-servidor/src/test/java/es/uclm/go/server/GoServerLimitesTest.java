package es.uclm.go.server;

import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** El límite de clientes conectados a la vez, con sockets de verdad. */
class GoServerLimitesTest {

    // Atributos
    private GoServer servidor;

    @AfterEach
    void pararServidor() {
        servidor.detener();
    }

    @Test
    void conElServidorLlenoElSiguienteClienteRecibeUnErrorYSeLeCierra() throws IOException {
        servidor = new GoServer(0, new RepositorioMemoria());
        servidor.setMaximoConexiones(2);
        servidor.iniciar();

        try (ClienteDePrueba ana = new ClienteDePrueba(servidor.getPuerto());
             ClienteDePrueba luis = new ClienteDePrueba(servidor.getPuerto())) {
            ana.enviar("LOGIN|ana|1234");
            assertEquals("LOGIN_OK|ana", ana.esperar("LOGIN_"));
            luis.enviar("LOGIN|luis|5678");
            assertEquals("LOGIN_OK|luis", luis.esperar("LOGIN_"));

            try (ClienteDePrueba eva = new ClienteDePrueba(servidor.getPuerto())) {
                assertEquals("ERROR|El servidor está lleno. Inténtalo más tarde.", eva.esperar("ERROR|"));
                assertTrue(eva.conexionCerrada());
            }

            // Los que ya estaban siguen atendidos
            ana.enviar("PING");
            assertEquals("PONG", ana.esperar("PONG"));
        }
    }

    @Test
    void cuandoAlguienSeVaVuelveAHaberSitio() throws Exception {
        servidor = new GoServer(0, new RepositorioMemoria());
        servidor.setMaximoConexiones(1);
        servidor.iniciar();

        try (ClienteDePrueba ana = new ClienteDePrueba(servidor.getPuerto())) {
            ana.enviar("LOGIN|ana|1234");
            ana.esperar("LOGIN_OK");
            ana.enviar("BYE");
            assertTrue(ana.conexionCerrada());
        }

        // El hueco se libera cuando el lector de ana termina: puede tardar un instante
        String respuesta = "";
        for (int intento = 0; intento < 50 && !respuesta.startsWith("LOGIN_OK"); intento++) {
            try (ClienteDePrueba luis = new ClienteDePrueba(servidor.getPuerto())) {
                luis.enviar("LOGIN|luis|5678");
                respuesta = luis.esperar("");   // el saludo si ha entrado; ERROR si aún estaba lleno
                if (respuesta.startsWith("HELLO")) {
                    respuesta = luis.esperar("");
                }
            }
            Thread.sleep(20);
        }
        assertEquals("LOGIN_OK|luis", respuesta);
    }
}
