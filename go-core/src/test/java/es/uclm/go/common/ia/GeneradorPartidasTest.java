package es.uclm.go.common.ia;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas de GeneradorPartidas: el formato del fichero y que se puede reanudar. */
class GeneradorPartidasTest {

    // Constantes
    private static final int N = 81;
    private static final int BYTES_POSICION = (EntradaRed.PLANOS * N + 7) / 8 + 2 * (N + 1) + 1 + N;

    // Metodos
    private static GeneradorPartidas generador() {
        return new GeneradorPartidas(s -> new IAMonteCarlo(new Random(s), 60, "Prueba"), 1);
    }

    @Test
    void escribeLotesConElFormatoDocumentado(@TempDir Path carpeta) throws Exception {
        assertEquals(2, generador().generar(carpeta, 2, 2));
        for (int lote = 1; lote <= 2; lote++) {
            Path f = carpeta.resolve(String.format("lote-%05d.bin", lote));
            byte[] datos = Files.readAllBytes(f);
            try (DataInputStream in = new DataInputStream(Files.newInputStream(f))) {
                byte[] magico = new byte[8];
                in.readFully(magico);
                assertEquals(GeneradorPartidas.MAGICO, new String(magico, StandardCharsets.US_ASCII));
                assertEquals(EntradaRed.PLANOS, in.readInt());
                assertEquals(9, in.readInt());
                int posiciones = (datos.length - 16) / BYTES_POSICION;
                assertTrue(posiciones > 10, "una partida tiene bastantes posiciones");
                assertEquals(0, (datos.length - 16) % BYTES_POSICION, "posiciones completas");
                comprobarPosiciones(in, posiciones);
            }
        }
    }

    /** Las visitas suman algo, el resultado es ±1 y los resultados se alternan con el turno. */
    private static void comprobarPosiciones(DataInputStream in, int posiciones) throws IOException {
        int anterior = 0;
        for (int i = 0; i < posiciones; i++) {
            in.skipNBytes((EntradaRed.PLANOS * N + 7) / 8);
            int suma = 0;
            for (int c = 0; c <= N; c++) {
                suma += in.readUnsignedShort();
            }
            assertTrue(suma > 0);
            int resultado = in.readByte();
            assertTrue(resultado == 1 || resultado == -1);
            if (i > 0) {
                assertEquals(-anterior, resultado, "cada jugada le toca al otro");
            }
            anterior = resultado;
            in.skipNBytes(N);
        }
    }

    @Test
    void reanudaSaltandoLosLotesHechos(@TempDir Path carpeta) throws Exception {
        GeneradorPartidas g = generador();
        assertEquals(1, g.generar(carpeta, 1, 1));
        byte[] primero = Files.readAllBytes(carpeta.resolve("lote-00001.bin"));
        assertEquals(1, g.generar(carpeta, 2, 1), "solo falta el segundo");
        assertEquals(0, g.generar(carpeta, 2, 1));
        assertArrayEquals(primero, Files.readAllBytes(carpeta.resolve("lote-00001.bin")));
    }

    @Test
    void empaquetaLosPlanosEnBits() throws IOException {
        float[] entrada = new float[EntradaRed.PLANOS * N];
        entrada[0] = 1;
        entrada[9] = 1;
        entrada[entrada.length - 1] = 1;
        int[] visitas = new int[N + 1];
        visitas[N] = 70_000;   // se recorta a 65535
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream salida = new DataOutputStream(bytes)) {
            GeneradorPartidas.escribirPosicion(salida, entrada, visitas, TableroRapido.BLANCA,
                    TableroRapido.NEGRA, new int[N]);
        }
        byte[] b = bytes.toByteArray();
        assertEquals(BYTES_POSICION, b.length);
        assertEquals((byte) 0x80, b[0]);
        assertEquals((byte) 0x40, b[1]);
        int ultimo = (EntradaRed.PLANOS * N + 7) / 8 - 1;
        int bitsSobrantes = ultimo * 8 + 8 - EntradaRed.PLANOS * N;
        assertEquals((byte) (1 << bitsSobrantes), b[ultimo]);
        int pase = ultimo + 1 + 2 * N;
        assertEquals((byte) 0xFF, b[pase]);
        assertEquals((byte) 0xFF, b[pase + 1]);
        assertEquals(-1, b[pase + 2], "juegan blancas y ganan negras");
    }

    @Test
    void nombraLosLotesConCincoCifras() {
        assertTrue(GeneradorPartidas.fichero(Path.of("x"), 3).toString().endsWith("lote-00003.bin"));
    }
}
