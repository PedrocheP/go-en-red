package es.uclm.go.common.ia;

import es.uclm.go.common.model.Board;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;

import java.util.Arrays;

/**
 * Tablero de Go pensado para la velocidad, para las simulaciones de la IA (miles por segundo).
 * Las casillas son enteros (y * tamaño + x) y todo se guarda en arrays de int, así que jugar
 * no crea ningún objeto. Los grupos se llevan con "unión": cada piedra apunta a la piedra que
 * representa a su grupo, y el representante lleva el tamaño y las pseudolibertades.
 * <p>
 * Reglas: capturas, suicidio prohibido y ko simple. NO comprueba el superko (es caro y en una
 * simulación casi nunca importa): lo que la IA vaya a jugar de verdad se comprueba siempre con
 * GoRules. El recuento es por área, como ScoreCalculator, sin piedras muertas.
 */
public final class TableroRapido {

    // Constantes
    public static final int VACIA = 0;
    public static final int NEGRA = 1;
    public static final int BLANCA = 2;
    /** Valor de "ninguna casilla" (por ejemplo, cuando no hay ko). */
    public static final int NINGUNA = -1;

    // Atributos
    private final int tamano;
    private final double komi;
    private final int[][] vecinos;     // vecinos[c]: casillas de al lado (se comparte entre copias)
    private final int[][] diagonales;  // diagonales[c]: casillas en diagonal (se comparte entre copias)
    private final int[] color;         // VACIA, NEGRA o BLANCA en cada casilla
    private final int[] raiz;          // representante del grupo de cada piedra
    private final int[] siguiente;     // las piedras de un grupo forman una lista circular
    private final int[] tamanoGrupo;   // solo vale en el representante
    private final int[] pseudo;        // pseudolibertades: solo valen en el representante
    private final int[] marca;         // para contar libertades sin repetir (ver libertades())
    private int generacion;
    private int turno = NEGRA;
    private int ko = NINGUNA;
    private int ultima = NINGUNA;      // casilla de la última jugada (NINGUNA al empezar o tras un pase)
    private int pasesConsecutivos;
    private int capturadasUltima;
    private final int[] capturas = new int[3];   // capturas[NEGRA] = piedras que han capturado las negras

    // Constructores
    /**
     * Tablero vacío. Empiezan las negras.
     *
     * @param tamano 9, 13 o 19 (o cualquier tamaño de 2 a 25)
     * @param komi   puntos que reciben las blancas en el recuento
     */
    public TableroRapido(int tamano, double komi) {
        if (tamano < 2 || tamano > 25) {
            throw new IllegalArgumentException("Tamaño no válido: " + tamano);
        }
        this.tamano = tamano;
        this.komi = komi;
        int n = tamano * tamano;
        this.vecinos = new int[n][];
        this.diagonales = new int[n][];
        for (int c = 0; c < n; c++) {
            vecinos[c] = alrededor(c, new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}});
            diagonales[c] = alrededor(c, new int[][] {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}});
        }
        this.color = new int[n];
        this.raiz = new int[n];
        this.siguiente = new int[n];
        this.tamanoGrupo = new int[n];
        this.pseudo = new int[n];
        this.marca = new int[n];
    }

    /** Copia exacta de otro tablero (los vecinos, que no cambian, se comparten). */
    private TableroRapido(TableroRapido otro) {
        this.tamano = otro.tamano;
        this.komi = otro.komi;
        this.vecinos = otro.vecinos;
        this.diagonales = otro.diagonales;
        this.color = otro.color.clone();
        this.raiz = otro.raiz.clone();
        this.siguiente = otro.siguiente.clone();
        this.tamanoGrupo = otro.tamanoGrupo.clone();
        this.pseudo = otro.pseudo.clone();
        this.marca = new int[otro.marca.length];
        this.turno = otro.turno;
        this.ko = otro.ko;
        this.ultima = otro.ultima;
        this.pasesConsecutivos = otro.pasesConsecutivos;
        this.capturadasUltima = otro.capturadasUltima;
        System.arraycopy(otro.capturas, 0, this.capturas, 0, 3);
    }

    // Metodos
    /**
     * Crea un tablero rápido con la posición, el turno y las capturas de una partida.
     * El ko no se copia (GameState no lo guarda): GoRules lo comprobará al jugar de verdad.
     */
    public static TableroRapido desde(GameState estado) {
        Board b = estado.getTablero();
        TableroRapido t = new TableroRapido(b.getTamano(), estado.getKomi());
        for (int y = 0; y < b.getTamano(); y++) {
            for (int x = 0; x < b.getTamano(); x++) {
                int c = codigo(b.get(x, y));
                if (c != VACIA) {
                    t.colocar(t.casilla(x, y), c);
                }
            }
        }
        t.turno = codigo(estado.getTurno());
        t.pasesConsecutivos = estado.getPasesConsecutivos();
        t.capturas[NEGRA] = estado.getCapturas(Piedra.NEGRA);
        t.capturas[BLANCA] = estado.getCapturas(Piedra.BLANCA);
        return t;
    }

    /** @return una copia independiente, para simular sin tocar este tablero */
    public TableroRapido copiar() {
        return new TableroRapido(this);
    }

    /** @return true si el jugador al que le toca puede jugar en esa casilla */
    public boolean esLegal(int c) {
        return esLegal(c, turno);
    }

    /**
     * ¿Podría jugar ese color en esa casilla? El ko solo se aplica al jugador al que le toca.
     *
     * @param c     la casilla
     * @param quien NEGRA o BLANCA
     */
    public boolean esLegal(int c, int quien) {
        if (color[c] != VACIA || (c == ko && quien == turno)) {
            return false;
        }
        for (int v : vecinos[c]) {
            if (color[v] == VACIA) {
                return true;   // tendrá al menos una libertad
            }
        }
        // Sin libertades propias: es legal si se une a un grupo que conserva otra libertad
        // o si captura algún grupo rival (que se quedaría sin libertades)
        for (int v : vecinos[c]) {
            int r = raiz[v];
            int contactos = contactos(c, r);
            if (color[v] == quien ? pseudo[r] > contactos : pseudo[r] == contactos) {
                return true;
            }
        }
        return false;
    }

    /** Cuántos vecinos de c pertenecen al grupo de representante r. */
    private int contactos(int c, int r) {
        int n = 0;
        for (int v : vecinos[c]) {
            if (color[v] != VACIA && raiz[v] == r) {
                n++;
            }
        }
        return n;
    }

    /**
     * El jugador al que le toca coloca una piedra en c (si es legal) y pasa el turno.
     *
     * @return true si se ha jugado; false si no era legal (el tablero no cambia)
     */
    public boolean jugar(int c) {
        if (!esLegal(c)) {
            return false;
        }
        int quien = turno;
        int rival = opuesto(quien);
        colocar(c, quien);
        int capturadas = 0;
        int ultimaCapturada = NINGUNA;
        for (int v : vecinos[c]) {
            if (color[v] == rival && pseudo[raiz[v]] == 0) {
                ultimaCapturada = v;
                capturadas += quitarGrupo(raiz[v]);
            }
        }
        int r = raiz[c];
        // Ko: capturó una sola piedra con una piedra suelta que se ha quedado con una sola libertad
        ko = capturadas == 1 && tamanoGrupo[r] == 1 && pseudo[r] == 1 ? ultimaCapturada : NINGUNA;
        capturas[quien] += capturadas;
        capturadasUltima = capturadas;
        ultima = c;
        pasesConsecutivos = 0;
        turno = rival;
        return true;
    }

    /** El jugador al que le toca pasa. */
    public void pasar() {
        ko = NINGUNA;
        ultima = NINGUNA;
        capturadasUltima = 0;
        pasesConsecutivos++;
        turno = opuesto(turno);
    }

    /** Pone una piedra y la une a los grupos de su color de al lado (sin capturar nada). */
    private void colocar(int c, int quien) {
        color[c] = quien;
        raiz[c] = c;
        siguiente[c] = c;
        tamanoGrupo[c] = 1;
        pseudo[c] = 0;
        for (int v : vecinos[c]) {
            if (color[v] == VACIA) {
                pseudo[c]++;
            } else {
                pseudo[raiz[v]]--;   // la casilla c era una libertad de ese grupo
            }
        }
        for (int v : vecinos[c]) {
            if (color[v] == quien && raiz[v] != raiz[c]) {
                unir(raiz[c], raiz[v]);
            }
        }
    }

    /** Une dos grupos: las piedras del pequeño pasan a apuntar al representante del grande. */
    private void unir(int a, int b) {
        if (tamanoGrupo[a] < tamanoGrupo[b]) {
            int t = a;
            a = b;
            b = t;
        }
        int s = b;
        do {
            raiz[s] = a;
            s = siguiente[s];
        } while (s != b);
        int t = siguiente[a];      // se enlazan las dos listas circulares en una
        siguiente[a] = siguiente[b];
        siguiente[b] = t;
        tamanoGrupo[a] += tamanoGrupo[b];
        pseudo[a] += pseudo[b];
    }

    /** Quita del tablero el grupo de representante r y devuelve cuántas piedras tenía. */
    private int quitarGrupo(int r) {
        int n = 0;
        int s = r;
        do {
            color[s] = VACIA;
            n++;
            s = siguiente[s];
        } while (s != r);
        // Cada piedra quitada es una libertad nueva para los grupos que la tocaban
        do {
            for (int v : vecinos[s]) {
                if (color[v] != VACIA) {
                    pseudo[raiz[v]]++;
                }
            }
            s = siguiente[s];
        } while (s != r);
        return n;
    }

    /**
     * Libertades reales (sin repetir) del grupo que ocupa la casilla c, contando como mucho hasta maximo.
     *
     * @return de 0 a maximo; 0 si la casilla está vacía
     */
    public int libertades(int c, int maximo) {
        if (color[c] == VACIA) {
            return 0;
        }
        generacion++;
        int n = 0;
        int r = raiz[c];
        int s = r;
        do {
            for (int v : vecinos[s]) {
                if (color[v] == VACIA && marca[v] != generacion) {
                    marca[v] = generacion;
                    if (++n >= maximo) {
                        return n;
                    }
                }
            }
            s = siguiente[s];
        } while (s != r);
        return n;
    }

    /**
     * Una libertad cualquiera del grupo que ocupa la casilla c.
     *
     * @return la casilla de una libertad, o NINGUNA si no tiene (o c está vacía)
     */
    public int libertadDe(int c) {
        if (color[c] == VACIA) {
            return NINGUNA;
        }
        int r = raiz[c];
        int s = r;
        do {
            for (int v : vecinos[s]) {
                if (color[v] == VACIA) {
                    return v;
                }
            }
            s = siguiente[s];
        } while (s != r);
        return NINGUNA;
    }

    /**
     * ¿Es c un ojo de ese color? Vacía, rodeada solo de piedras de ese color (o del borde),
     * y con pocas diagonales rivales: ninguna en el borde o la esquina, como mucho una en el centro.
     * Rellenar un ojo propio casi nunca es bueno, así que las simulaciones lo evitan.
     */
    public boolean esOjo(int c, int quien) {
        if (color[c] != VACIA) {
            return false;
        }
        for (int v : vecinos[c]) {
            if (color[v] != quien) {
                return false;
            }
        }
        int rivales = 0;
        for (int d : diagonales[c]) {
            if (color[d] == opuesto(quien)) {
                rivales++;
            }
        }
        return diagonales[c].length < 4 ? rivales == 0 : rivales <= 1;
    }

    /**
     * A quién pertenece cada casilla en un recuento por área: las piedras, a su color; un hueco
     * vacío, al color que lo rodea si solo toca piedras de ese color (si no, a nadie: VACIA).
     * Sin quitar piedras muertas: al final de una simulación ya no quedan.
     *
     * @param destino array de getCasillas() posiciones donde se escribe el resultado
     */
    public void propietarios(int[] destino) {
        generacion++;
        int[] pila = new int[color.length];
        for (int c = 0; c < color.length; c++) {
            if (color[c] != VACIA) {
                destino[c] = color[c];
            } else if (marca[c] != generacion) {
                // Se recorre el hueco entero y se mira qué colores lo rodean
                int inicio = 0;
                int fin = 0;
                boolean tocaNegra = false;
                boolean tocaBlanca = false;
                pila[fin++] = c;
                marca[c] = generacion;
                while (inicio < fin) {
                    int h = pila[inicio++];
                    for (int v : vecinos[h]) {
                        if (color[v] == VACIA) {
                            if (marca[v] != generacion) {
                                marca[v] = generacion;
                                pila[fin++] = v;
                            }
                        } else if (color[v] == NEGRA) {
                            tocaNegra = true;
                        } else {
                            tocaBlanca = true;
                        }
                    }
                }
                int dueno = tocaNegra == tocaBlanca ? VACIA : (tocaNegra ? NEGRA : BLANCA);
                for (int k = 0; k < fin; k++) {
                    destino[pila[k]] = dueno;
                }
            }
        }
    }

    /** Puntos por área de un color: sus piedras más los huecos vacíos que solo tocan piedras suyas. */
    public int area(int quien) {
        int[] dueno = new int[color.length];
        propietarios(dueno);
        int puntos = 0;
        for (int d : dueno) {
            if (d == quien) {
                puntos++;
            }
        }
        return puntos;
    }

    /** @return área de negras menos área de blancas menos el komi: positivo si ganan las negras */
    public double resultado() {
        return area(NEGRA) - area(BLANCA) - komi;
    }

    /** Las casillas de alrededor de c que están dentro del tablero. */
    private int[] alrededor(int c, int[][] desplazamientos) {
        int x = c % tamano;
        int y = c / tamano;
        int[] lista = new int[4];
        int n = 0;
        for (int[] d : desplazamientos) {
            int nx = x + d[0];
            int ny = y + d[1];
            if (nx >= 0 && ny >= 0 && nx < tamano && ny < tamano) {
                lista[n++] = casilla(nx, ny);
            }
        }
        return Arrays.copyOf(lista, n);
    }

    /** @return la casilla de la intersección (x, y) */
    public int casilla(int x, int y) {
        return y * tamano + x;
    }

    /** @return la intersección de una casilla, como Point del modelo */
    public Point punto(int c) {
        return new Point(c % tamano, c / tamano);
    }

    /** @return el código de una Piedra: VACIA, NEGRA o BLANCA */
    public static int codigo(Piedra p) {
        return switch (p) {
            case VACIA -> VACIA;
            case NEGRA -> NEGRA;
            case BLANCA -> BLANCA;
        };
    }

    /** @return la Piedra de un código */
    public static Piedra piedra(int codigo) {
        return switch (codigo) {
            case NEGRA -> Piedra.NEGRA;
            case BLANCA -> Piedra.BLANCA;
            default -> Piedra.VACIA;
        };
    }

    /** @return el color contrario (NEGRA ↔ BLANCA) */
    public static int opuesto(int quien) {
        return NEGRA + BLANCA - quien;
    }

    // Getters
    public int getTamano() {
        return tamano;
    }

    /** @return cuántas casillas tiene (tamaño × tamaño) */
    public int getCasillas() {
        return color.length;
    }

    public double getKomi() {
        return komi;
    }

    /** @return VACIA, NEGRA o BLANCA */
    public int get(int c) {
        return color[c];
    }

    /** @return NEGRA o BLANCA */
    public int getTurno() {
        return turno;
    }

    /** @return la casilla donde no se puede jugar ahora por ko, o NINGUNA */
    public int getKo() {
        return ko;
    }

    /** @return la casilla de la última jugada, o NINGUNA si fue un pase o aún no se ha jugado */
    public int getUltima() {
        return ultima;
    }

    public int getPasesConsecutivos() {
        return pasesConsecutivos;
    }

    /** @return cuántas piedras capturó la última jugada (0 si fue un pase) */
    public int getCapturadasUltima() {
        return capturadasUltima;
    }

    /** @return cuántas piedras rivales ha capturado ese color en total */
    public int getCapturas(int quien) {
        return capturas[quien];
    }

    /** @return cuántas piedras tiene el grupo que ocupa la casilla c (0 si está vacía) */
    public int tamanoDe(int c) {
        return color[c] == VACIA ? 0 : tamanoGrupo[raiz[c]];
    }

    /** @return las casillas vecinas de c (no modificar el array) */
    public int[] getVecinos(int c) {
        return vecinos[c];
    }

    /** @return las casillas en diagonal de c (no modificar el array) */
    public int[] getDiagonales(int c) {
        return diagonales[c];
    }
}
