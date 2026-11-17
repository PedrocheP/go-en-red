package es.uclm.go.common.model;

/**
 * Contenido de una intersección del tablero.
 * Se llama Piedra (y no Color) para no chocar con java.awt.Color en la interfaz gráfica.
 */
public enum Piedra {
    VACIA, NEGRA, BLANCA;

    /** Devuelve el color rival. VACIA devuelve VACIA. */
    public Piedra opuesta() {
        return switch (this) {
            case NEGRA -> BLANCA; // Forma moderna de switch
            case BLANCA -> NEGRA;
            case VACIA -> VACIA;
        };
    }
}
