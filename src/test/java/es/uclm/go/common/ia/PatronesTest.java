package es.uclm.go.common.ia;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.HashSet;
import java.util.Set;

import static es.uclm.go.common.ia.TableroRapido.BLANCA;
import static es.uclm.go.common.ia.TableroRapido.NEGRA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas de Patrones. */
class PatronesTest {

    // Simetrias

    @Test
    void lasOchoSimetriasDanElMismoPatron() {
        // Alrededor de (4,4): negra arriba a la izquierda, blanca a la derecha y otra negra abajo.
        // Cada transformación gira o refleja esas piedras alrededor de (4,4)
        int[][] piedras = {{-1, -1, NEGRA}, {1, 0, BLANCA}, {0, 1, NEGRA}};
        Set<Integer> codigos = new HashSet<>();
        Set<Integer> canonicos = new HashSet<>();
        for (int s = 0; s < 8; s++) {
            TableroRapido t = new TableroRapido(9, 7.5);
            for (int[] p : piedras) {
                int[] xy = transformar(s, p[0], p[1]);
                colocar(t, 4 + xy[0], 4 + xy[1], p[2]);
            }
            int codigo = Patrones.codigo(t, t.casilla(4, 4), NEGRA);
            codigos.add(codigo);
            canonicos.add(Patrones.canonico(codigo));
        }
        assertEquals(8, codigos.size());     // las 8 versiones son distintas...
        assertEquals(1, canonicos.size());   // ...pero son el mismo patrón
    }

    @Test
    void lasCuatroEsquinasSonElMismoPatron() {
        TableroRapido t = new TableroRapido(9, 7.5);
        int[][] esquinas = {{0, 0}, {8, 0}, {0, 8}, {8, 8}};
        Set<Integer> canonicos = new HashSet<>();
        for (int[] e : esquinas) {
            canonicos.add(Patrones.canonico(Patrones.codigo(t, t.casilla(e[0], e[1]), NEGRA)));
        }
        assertEquals(1, canonicos.size());
        // Y no es el mismo que el del borde ni el del centro
        assertNotEquals(canonicos.iterator().next(), Patrones.canonico(Patrones.codigo(t, t.casilla(4, 0), NEGRA)));
        assertEquals(0, Patrones.canonico(Patrones.codigo(t, t.casilla(4, 4), NEGRA)));   // todo vacío
    }

    @Test
    void seVeDesdeElColorQueJuega() {
        // Una piedra negra al lado: para negras es "propia" y para blancas "rival"
        TableroRapido t = new TableroRapido(9, 7.5);
        colocar(t, 5, 4, NEGRA);
        int c = t.casilla(4, 4);

        assertNotEquals(Patrones.codigo(t, c, NEGRA), Patrones.codigo(t, c, BLANCA));
        // Con los colores cambiados, lo que ve blancas es lo que veía negras
        TableroRapido cambiado = new TableroRapido(9, 7.5);
        colocar(cambiado, 5, 4, BLANCA);
        assertEquals(Patrones.codigo(t, c, NEGRA), Patrones.codigo(cambiado, c, BLANCA));
    }

    // Pesos

    @Test
    void sinFicheroTodosPesanUno() {
        Patrones p = Patrones.uniformes();

        assertTrue(p.isUniformes());
        assertEquals(1.0, p.peso(0));
        assertEquals(1.0, p.peso(12345));
    }

    @Test
    void calculaLosPesosConSuavizado() throws IOException {
        // Dos patrones: A se eligió 5 de 10 veces y B 0 de 10. La media es 5 / 20 = 0,25
        int a = Patrones.canonico(1);
        int b = Patrones.canonico(2);
        Patrones p = Patrones.leer(new StringReader("# comentario\n" + a + " 10 5\n\n" + b + " 10 0\n"));

        // A: (5 + 10 * 0,25) / (10 + 10) / 0,25 = 1,5;  B: (0 + 2,5) / 20 / 0,25 = 0,5
        assertEquals(1.5, p.peso(a), 1e-6);
        assertEquals(0.5, p.peso(b), 1e-6);
        assertEquals(1.0, p.peso(Patrones.canonico(3)), 1e-6);   // no visto: normal
        assertEquals(2, p.getPatrones());
        assertFalse(p.isUniformes());
    }

    @Test
    void todasLasVersionesDeUnPatronPesanLoMismo() throws IOException {
        int codigo = 1;   // una piedra propia arriba a la izquierda: su canónico puede ser otro
        Patrones p = Patrones.leer(new StringReader(Patrones.canonico(codigo) + " 10 5\n0 10 0\n"));

        assertEquals(p.peso(Patrones.canonico(codigo)), p.peso(codigo));
    }

    @Test
    void rechazaLineasMalEscritas() {
        assertThrows(IllegalArgumentException.class, () -> Patrones.leer(new StringReader("hola 1 2\n")));
        assertThrows(IllegalArgumentException.class, () -> Patrones.leer(new StringReader("0 5\n")));
        // elegido > visto
        assertThrows(IllegalArgumentException.class, () -> Patrones.leer(new StringReader("0 5 6\n")));
        int noCanonico = 1;
        while (Patrones.canonico(noCanonico) == noCanonico) {
            noCanonico++;
        }
        int malo = noCanonico;
        assertThrows(IllegalArgumentException.class, () -> Patrones.leer(new StringReader(malo + " 5 1\n")));
    }

    @Test
    void elFicheroDelProyectoSeCarga() {
        Patrones p = Patrones.aprendidos();

        assertFalse(p.isUniformes(), "No se encuentra " + Patrones.RECURSO);
        assertTrue(p.getPatrones() > 100, "Solo hay " + p.getPatrones() + " patrones");
    }

    // Metodos
    /** s = 0..3: girar s cuartos de vuelta; s = 4..7: lo mismo tras reflejar en x. */
    private static int[] transformar(int s, int x, int y) {
        if (s >= 4) {
            x = -x;
        }
        for (int giro = 0; giro < s % 4; giro++) {
            int viejo = x;
            x = -y;
            y = viejo;
        }
        return new int[] {x, y};
    }

    /** Pone una piedra de ese color en (x, y); si no le toca, antes pasa el otro color. */
    private static void colocar(TableroRapido t, int x, int y, int color) {
        if (t.getTurno() != color) {
            t.pasar();
        }
        assertTrue(t.jugar(t.casilla(x, y)));
    }
}
