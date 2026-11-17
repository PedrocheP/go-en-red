package es.uclm.go.common.model;

import java.util.Set;

/** Un grupo: piedras del mismo color unidas en horizontal o vertical, con sus libertades. */
public final class Group {

    // Atributos
    private final Piedra color;
    private final Set<Point> piedras;
    private final Set<Point> libertades;

    // Constructores
    public Group(Piedra color, Set<Point> piedras, Set<Point> libertades){
        this.color = color;
        this.piedras = Set.copyOf(piedras);
        this.libertades = Set.copyOf(libertades);
    }

    // Metodos
    /** Un grupo sin libertades está capturado. */
    public boolean estaCapturado() {
        return libertades.isEmpty();
    }

    @Override
    public String toString() {
        return "Group[" + color + ", piedras=" + piedras + ", libertades=" + libertades + "]";
    }

    // Getters
    public Piedra getColor(){
        return color;

    }

    public Set<Point> getPiedras() {
        return piedras;
    }

    public Set<Point> getLibertades(){
        return libertades;
    }
}
