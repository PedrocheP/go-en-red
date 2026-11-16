package es.uclm.go.server;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegistroServidorTest {

    private static final Logger LOG = LoggerFactory.getLogger(RegistroServidorTest.class);

    @TempDir
    Path carpeta;

    @AfterEach
    void dejarDeEscribir() {
        RegistroServidor.desactivarFichero();
    }

    /** Lo que hay escrito en el fichero del registro (hay que desactivarlo antes: se escribe en segundo plano). */
    private String leerFichero() throws IOException {
        return Files.readString(carpeta.resolve(RegistroServidor.FICHERO), StandardCharsets.UTF_8);
    }

    @Test
    void loQueSeApuntaAcabaEnElFicheroConSuNivelYQuienLoDice() throws IOException {
        RegistroServidor.activarFichero(carpeta);

        LOG.error("la base de datos no responde: señal de prueba");
        RegistroServidor.desactivarFichero();

        String texto = leerFichero();
        assertTrue(texto.contains("ERROR"));
        assertTrue(texto.contains("RegistroServidorTest - la base de datos no responde: señal de prueba"));
    }

    @Test
    void loQueApuntaLaSalaTambienLlegaAlFichero() throws IOException {
        RegistroServidor.activarFichero(carpeta);
        ch.qos.logback.classic.Logger sala = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Sala.class);
        sala.setLevel(ch.qos.logback.classic.Level.INFO);   // en los tests solo se apuntan los errores
        try {
            Sala unaSala = new Sala(new es.uclm.go.server.datos.RepositorioMemoria());
            unaSala.entrar(new ParticipanteFalso("ana"), "ana", "secreta");
        } finally {
            sala.setLevel(null);
        }
        RegistroServidor.desactivarFichero();

        assertTrue(leerFichero().contains("ana se ha registrado y ha entrado"));
    }

    @Test
    void trasDesactivarloYaNoSeEscribeYSePuedeVolverAActivar() throws IOException {
        RegistroServidor.activarFichero(carpeta);
        LOG.error("primera");
        RegistroServidor.desactivarFichero();
        LOG.error("segunda");
        assertFalse(leerFichero().contains("segunda"));

        RegistroServidor.activarFichero(carpeta);
        RegistroServidor.activarFichero(carpeta);   // activarlo dos veces no duplica las líneas
        LOG.error("tercera");
        RegistroServidor.desactivarFichero();

        String texto = leerFichero();
        assertTrue(texto.contains("primera"));     // se añade al final: lo anterior se conserva
        assertEquals(1, texto.split("tercera", -1).length - 1);
    }
}
