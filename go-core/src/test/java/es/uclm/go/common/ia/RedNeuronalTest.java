package es.uclm.go.common.ia;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de RedNeuronal: con una red diminuta hecha en PyTorch (ia-entrenamiento/crear_red_prueba.py),
 * Java tiene que dar los mismos números que Python, incluidas las normalizaciones de lotes plegadas.
 */
class RedNeuronalTest {

    // Constantes
    private static final double TOLERANCIA = 1e-4;

    // Metodos
    /** La misma entrada que crea crear_red_prueba.py para cada k. */
    private static float[] entrada(int k) {
        float[] e = new float[EntradaRed.PLANOS * 81];
        for (int i = 0; i < e.length; i++) {
            e[i] = (i * (k + 3) + k) % 5 < 2 ? 1 : 0;
        }
        return e;
    }

    private static RedNeuronal redDePrueba() throws IOException {
        try (InputStream in = RedNeuronalTest.class.getResourceAsStream("/ia/red-prueba.bin")) {
            assertNotNull(in, "Falta la red de prueba");
            return RedNeuronal.leer(in);
        }
    }

    @Test
    void calculaLoMismoQuePyTorch() throws IOException {
        RedNeuronal red = redDePrueba();
        assertEquals(9, red.getTamano());
        assertEquals(2, red.getBloques());
        assertEquals(8, red.getCanales());
        List<String> esperado;
        try (InputStream in = RedNeuronalTest.class.getResourceAsStream("/ia/red-prueba-esperado.txt")) {
            assertNotNull(in);
            esperado = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
        for (int k = 0; k < 3; k++) {
            String[] numeros = esperado.get(k).trim().split(" ");
            RedNeuronal.Evaluacion e = red.evaluar(entrada(k));
            assertEquals(Double.parseDouble(numeros[0]), e.valor(), TOLERANCIA, "valor de la entrada " + k);
            assertEquals(82, e.politica().length);
            for (int i = 0; i < 82; i++) {
                assertEquals(Double.parseDouble(numeros[i + 1]), e.politica()[i], TOLERANCIA,
                        "logit " + i + " de la entrada " + k);
            }
        }
    }

    @Test
    void esLaMismaRespuestaSiempre() throws IOException {
        RedNeuronal red = redDePrueba();
        RedNeuronal.Evaluacion a = red.evaluar(entrada(1));
        RedNeuronal.Evaluacion b = red.evaluar(entrada(1));
        assertArrayEquals(a.politica(), b.politica());
        assertEquals(a.valor(), b.valor());
        assertTrue(a.valor() >= -1 && a.valor() <= 1);
    }

    @Test
    void rechazaUnaEntradaDeOtroTamano() throws IOException {
        RedNeuronal red = redDePrueba();
        assertThrows(IllegalArgumentException.class, () -> red.evaluar(new float[10]));
    }

    @Test
    void rechazaFicherosQueNoSonRedes() {
        byte[] basura = "NOESUNARED".getBytes(StandardCharsets.US_ASCII);
        assertThrows(IOException.class, () -> RedNeuronal.leer(new ByteArrayInputStream(basura)));
    }

    @Test
    void rechazaUnaRedCortada() throws IOException {
        byte[] completa;
        try (InputStream in = RedNeuronalTest.class.getResourceAsStream("/ia/red-prueba.bin")) {
            assertNotNull(in);
            completa = in.readAllBytes();
        }
        byte[] cortada = java.util.Arrays.copyOf(completa, completa.length - 10);
        assertThrows(IOException.class, () -> RedNeuronal.leer(new ByteArrayInputStream(cortada)));
        byte[] larga = java.util.Arrays.copyOf(completa, completa.length + 4);
        assertThrows(IOException.class, () -> RedNeuronal.leer(new ByteArrayInputStream(larga)));
    }

    @Test
    void laRedIncluidaEsDe9x9() {
        RedNeuronal red = RedNeuronal.incluida();
        assertEquals(9, red.getTamano());
        assertTrue(red.getBloques() > 0);
    }
}
