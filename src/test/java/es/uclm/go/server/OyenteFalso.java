package es.uclm.go.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Oyente para los tests: guarda la última foto de la sala y las líneas del registro. */
final class OyenteFalso implements SalaListener {

    // Atributos
    private Map<String, String> conectados = Map.of();
    private List<ResumenPartida> partidas = List.of();
    private final List<String> registro = new ArrayList<>();
    private int avisos;

    // Metodos
    @Override
    public void salaCambiada(Map<String, String> conectados, List<ResumenPartida> partidas) {
        this.conectados = conectados;
        this.partidas = partidas;
        avisos++;
    }

    @Override
    public void registrar(String texto) {
        registro.add(texto);
    }

    // Getters
    Map<String, String> getConectados() {
        return conectados;
    }

    List<ResumenPartida> getPartidas() {
        return partidas;
    }

    List<String> getRegistro() {
        return registro;
    }

    /** @return la última línea del registro, o "" si está vacío */
    String getUltimoRegistro() {
        return registro.isEmpty() ? "" : registro.get(registro.size() - 1);
    }

    int getAvisos() {
        return avisos;
    }
}
