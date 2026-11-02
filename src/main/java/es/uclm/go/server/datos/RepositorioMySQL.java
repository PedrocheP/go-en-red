package es.uclm.go.server.datos;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.Score;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Repositorio que guarda jugadores, partidas y movimientos en MySQL (tablas del script
 * sql/juego_go.sql). Cada método abre su propia conexión y la cierra al terminar, así que
 * se puede usar desde varios hilos a la vez. Si MySQL falla, lanza {@link ErrorBaseDatos}.
 * <p>
 * Las contraseñas no se guardan: se guarda un hash PBKDF2 con una sal aleatoria por jugador.
 */
public final class RepositorioMySQL implements RepositorioJugadores {

    // Constantes
    private static final String ALGORITMO = "PBKDF2WithHmacSHA256";
    /** Vueltas de PBKDF2: más vueltas, más difícil adivinar contraseñas, pero más lento el login. */
    private static final int ITERACIONES = 210_000;
    private static final int BYTES_SAL = 16;
    private static final int BITS_HASH = 256;
    private static final HexFormat HEX = HexFormat.of();

    /** Jugadores con sus partidas ganadas, perdidas y empatadas, contadas en la tabla partida. */
    private static final String SELECT_ESTADISTICAS = """
            SELECT j.nombre, j.elo,
                   COALESCE(SUM((p.negro_id = j.id AND p.resultado = 'NEGRA')
                             OR (p.blanco_id = j.id AND p.resultado = 'BLANCA')), 0) AS ganadas,
                   COALESCE(SUM((p.negro_id = j.id AND p.resultado = 'BLANCA')
                             OR (p.blanco_id = j.id AND p.resultado = 'NEGRA')), 0) AS perdidas,
                   COALESCE(SUM(p.resultado = 'EMPATE'), 0) AS empatadas
            FROM jugador j
            LEFT JOIN partida p ON p.negro_id = j.id OR p.blanco_id = j.id
            """;

    private static final String INSERT_PARTIDA = """
            INSERT INTO partida (negro_id, blanco_id, resultado, motivo_fin, tamano, komi,
                                 puntos_negro, puntos_blanco, fecha_inicio, fecha_fin)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String INSERT_MOVIMIENTO = """
            INSERT INTO movimiento (partida_id, numero, color, tipo, x, y, capturas, tiempo_ms)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """;

    // Atributos
    private final ConexionBD bd;
    private final SecureRandom azar = new SecureRandom();

    // Constructores
    /**
     * @param bd los datos de conexión a MySQL
     */
    public RepositorioMySQL(ConexionBD bd) {
        this.bd = bd;
    }

    // Metodos
    @Override
    public ResultadoLogin login(String nombre, String contrasena) {
        try (Connection c = bd.abrir()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id, password_hash, salt FROM jugador WHERE nombre = ?")) {
                ps.setString(1, nombre);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return comprobar(c, rs.getInt("id"), contrasena,
                                rs.getString("password_hash"), rs.getString("salt"));
                    }
                }
            }
            registrar(c, nombre, contrasena);
            return ResultadoLogin.REGISTRADO;
        } catch (SQLException e) {
            throw new ErrorBaseDatos("No se pudo comprobar el login de " + nombre + ".", e);
        }
    }

    /** Compara la contraseña con el hash guardado y, si coincide, apunta el último acceso. */
    private static ResultadoLogin comprobar(Connection c, int id, String contrasena,
                                            String hashGuardado, String salHex) throws SQLException {
        byte[] calculado = hash(contrasena, HEX.parseHex(salHex));
        // isEqual tarda lo mismo aunque falle en el primer byte: no da pistas por el tiempo
        if (!MessageDigest.isEqual(calculado, HEX.parseHex(hashGuardado))) {
            return ResultadoLogin.CONTRASENA_INCORRECTA;
        }
        try (PreparedStatement ps = c.prepareStatement("UPDATE jugador SET ultimo_acceso = NOW() WHERE id = ?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
        return ResultadoLogin.CORRECTO;
    }

    /** Da de alta a un jugador nuevo con una sal aleatoria. */
    private void registrar(Connection c, String nombre, String contrasena) throws SQLException {
        byte[] sal = new byte[BYTES_SAL];
        azar.nextBytes(sal);
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO jugador (nombre, password_hash, salt, ultimo_acceso) VALUES (?, ?, ?, NOW())")) {
            ps.setString(1, nombre);
            ps.setString(2, HEX.formatHex(hash(contrasena, sal)));
            ps.setString(3, HEX.formatHex(sal));
            ps.executeUpdate();
        }
    }

    /** Hash PBKDF2 de una contraseña con una sal. */
    private static byte[] hash(String contrasena, byte[] sal) {
        PBEKeySpec especificacion = new PBEKeySpec(contrasena.toCharArray(), sal, ITERACIONES, BITS_HASH);
        try {
            return SecretKeyFactory.getInstance(ALGORITMO).generateSecret(especificacion).getEncoded();
        } catch (GeneralSecurityException e) {
            // No pasa: todo JDK trae PBKDF2WithHmacSHA256
            throw new IllegalStateException("El JDK no tiene " + ALGORITMO + ".", e);
        } finally {
            especificacion.clearPassword();
        }
    }

    @Override
    public Optional<Estadisticas> getEstadisticas(String nombre) {
        String sql = SELECT_ESTADISTICAS + " WHERE j.nombre = ? GROUP BY j.id, j.nombre, j.elo";
        try (Connection c = bd.abrir();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, nombre);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(leerEstadisticas(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new ErrorBaseDatos("No se pudieron leer las estadísticas de " + nombre + ".", e);
        }
    }

    @Override
    public List<Estadisticas> ranking() {
        // Mismo orden que RepositorioMemoria: % de victorias, luego victorias, luego nombre
        String sql = SELECT_ESTADISTICAS + """
                 GROUP BY j.id, j.nombre, j.elo
                 HAVING ganadas + perdidas + empatadas >= ?
                 ORDER BY ganadas / (ganadas + perdidas + empatadas) DESC, ganadas DESC, LOWER(j.nombre)
                """;
        try (Connection c = bd.abrir();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, MINIMO_PARTIDAS_RANKING);
            List<Estadisticas> lista = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(leerEstadisticas(rs));
                }
            }
            return lista;
        } catch (SQLException e) {
            throw new ErrorBaseDatos("No se pudo leer el ranking.", e);
        }
    }

    /** Crea unas Estadisticas con la fila actual de SELECT_ESTADISTICAS. */
    private static Estadisticas leerEstadisticas(ResultSet rs) throws SQLException {
        return new Estadisticas(rs.getString("nombre"), rs.getInt("ganadas"), rs.getInt("perdidas"),
                rs.getInt("empatadas"), rs.getInt("elo"));
    }

    @Override
    public void registrarPartida(PartidaTerminada partida) {
        try (Connection c = bd.abrir()) {
            // Transacción: o se guarda todo (partida, movimientos y Elo) o no se guarda nada
            c.setAutoCommit(false);
            try {
                Optional<FilaJugador> negras = buscar(c, partida.getNegras());
                Optional<FilaJugador> blancas = buscar(c, partida.getBlancas());
                int idPartida = insertarPartida(c, partida, negras, blancas);
                insertarMovimientos(c, idPartida, partida.getMovimientos());
                if (negras.isPresent() && blancas.isPresent()) {
                    actualizarElo(c, negras.get(), blancas.get(), partida.getGanador());
                }
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new ErrorBaseDatos("No se pudo guardar la partida " + partida + ".", e);
        }
    }

    /** Busca un jugador por su nombre; vacío si ya no está registrado. */
    private static Optional<FilaJugador> buscar(Connection c, String nombre) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id, elo FROM jugador WHERE nombre = ?")) {
            ps.setString(1, nombre);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(new FilaJugador(rs.getInt("id"), rs.getInt("elo")))
                        : Optional.empty();
            }
        }
    }

    /** Inserta la fila de la partida y devuelve el id que le ha dado MySQL. */
    private static int insertarPartida(Connection c, PartidaTerminada p, Optional<FilaJugador> negras,
                                       Optional<FilaJugador> blancas) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(INSERT_PARTIDA, Statement.RETURN_GENERATED_KEYS)) {
            ponerId(ps, 1, negras);
            ponerId(ps, 2, blancas);
            ps.setString(3, p.getGanador() == Piedra.VACIA ? "EMPATE" : p.getGanador().name());
            ps.setString(4, p.getMotivo());
            ps.setInt(5, p.getTamano());
            ps.setDouble(6, p.getKomi());
            Optional<Score> puntos = p.getPuntos();
            if (puntos.isPresent()) {
                ps.setDouble(7, puntos.get().getNegras());
                ps.setDouble(8, puntos.get().getBlancas());
            } else {
                ps.setNull(7, Types.DECIMAL);
                ps.setNull(8, Types.DECIMAL);
            }
            ps.setObject(9, p.getInicio());
            ps.setObject(10, p.getFin());
            ps.executeUpdate();
            try (ResultSet claves = ps.getGeneratedKeys()) {
                if (!claves.next()) {
                    throw new SQLException("MySQL no ha devuelto el id de la partida.");
                }
                return claves.getInt(1);
            }
        }
    }

    /** Pone el id del jugador en el parámetro, o NULL si ya no está registrado. */
    private static void ponerId(PreparedStatement ps, int indice, Optional<FilaJugador> jugador)
            throws SQLException {
        if (jugador.isPresent()) {
            ps.setInt(indice, jugador.get().getId());
        } else {
            ps.setNull(indice, Types.INTEGER);
        }
    }

    /** Inserta todos los movimientos de una vez (en lote). */
    private static void insertarMovimientos(Connection c, int idPartida, List<Movimiento> movimientos)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(INSERT_MOVIMIENTO)) {
            for (Movimiento m : movimientos) {
                ps.setInt(1, idPartida);
                ps.setInt(2, m.getNumero());
                ps.setString(3, m.getColor().name());
                ps.setString(4, m.getTipo().name());
                Optional<Point> casilla = m.getCasilla();
                if (casilla.isPresent()) {
                    ps.setInt(5, casilla.get().getX());
                    ps.setInt(6, casilla.get().getY());
                } else {
                    ps.setNull(5, Types.TINYINT);
                    ps.setNull(6, Types.TINYINT);
                }
                ps.setInt(7, m.getCapturas());
                ps.setLong(8, m.getTiempoMs());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    /** Calcula y guarda el nuevo Elo de los dos jugadores. */
    private static void actualizarElo(Connection c, FilaJugador negras, FilaJugador blancas, Piedra ganador)
            throws SQLException {
        double puntuacionNegras;
        if (ganador == Piedra.NEGRA) {
            puntuacionNegras = Elo.VICTORIA;
        } else if (ganador == Piedra.BLANCA) {
            puntuacionNegras = Elo.DERROTA;
        } else {
            puntuacionNegras = Elo.EMPATE;
        }
        int nuevoNegras = Elo.nuevo(negras.getElo(), blancas.getElo(), puntuacionNegras);
        int nuevoBlancas = Elo.nuevo(blancas.getElo(), negras.getElo(), 1 - puntuacionNegras);
        try (PreparedStatement ps = c.prepareStatement("UPDATE jugador SET elo = ? WHERE id = ?")) {
            ps.setInt(1, nuevoNegras);
            ps.setInt(2, negras.getId());
            ps.addBatch();
            ps.setInt(1, nuevoBlancas);
            ps.setInt(2, blancas.getId());
            ps.addBatch();
            ps.executeBatch();
        }
    }

    @Override
    public List<String> getNombres() {
        try (Connection c = bd.abrir();
             PreparedStatement ps = c.prepareStatement("SELECT nombre FROM jugador ORDER BY LOWER(nombre), nombre");
             ResultSet rs = ps.executeQuery()) {
            List<String> nombres = new ArrayList<>();
            while (rs.next()) {
                nombres.add(rs.getString("nombre"));
            }
            return nombres;
        } catch (SQLException e) {
            throw new ErrorBaseDatos("No se pudo leer la lista de jugadores.", e);
        }
    }

    @Override
    public boolean eliminar(String nombre) {
        try (Connection c = bd.abrir();
             PreparedStatement ps = c.prepareStatement("DELETE FROM jugador WHERE nombre = ?")) {
            ps.setString(1, nombre);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new ErrorBaseDatos("No se pudo eliminar a " + nombre + ".", e);
        }
    }

    // Clases auxiliares
    /** El id y el Elo de un jugador, leídos de la tabla jugador. */
    private static final class FilaJugador {

        // Atributos
        private final int id;
        private final int elo;

        // Constructores
        private FilaJugador(int id, int elo) {
            this.id = id;
            this.elo = elo;
        }

        // Getters
        private int getId() {
            return id;
        }

        private int getElo() {
            return elo;
        }
    }
}