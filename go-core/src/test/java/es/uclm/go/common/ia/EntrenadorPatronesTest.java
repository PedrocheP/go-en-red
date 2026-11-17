package es.uclm.go.common.ia;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas de EntrenadorPatrones. */
class EntrenadorPatronesTest {

    @Test
    void loQueGuardaSePuedeLeer() throws IOException {
        EntrenadorPatrones entrenador = new EntrenadorPatrones(new Random(1), 50);
        entrenador.jugarPartida();
        StringWriter texto = new StringWriter();

        entrenador.guardar(texto, 1);
        Patrones leidos = Patrones.leer(new StringReader(texto.toString()));

        assertTrue(entrenador.getJugadas() > 20, "Jugadas: " + entrenador.getJugadas());
        assertEquals(entrenador.contarPatrones(), leidos.getPatrones());
        assertFalse(leidos.isUniformes());
        // Cada jugada elige un patrón: la suma de "elegido" es el número de jugadas
        long elegidos = texto.toString().lines()
                .filter(l -> !l.startsWith("#"))
                .mapToLong(l -> Long.parseLong(l.split(" ")[2]))
                .sum();
        assertEquals(entrenador.getJugadas(), elegidos);
    }
}
