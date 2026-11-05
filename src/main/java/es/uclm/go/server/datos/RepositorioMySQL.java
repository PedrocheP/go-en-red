package es.uclm.go.server.datos;

import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Repeticion;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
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
            SELECT j.nombre, j.elo, j.fecha_registro, j.ultimo_acceso,
                   COALESCE(SUM((p.negro_id = j.id AND p.resultado = 'NEGRA')
                             OR (p.blanco_id = j.id AND p.resultado = 'BLANCA')), 0) AS ganadas,
                   COALESCE(SUM((p.negro_id = j.id AND p.resultado = 'BLANCA')
                             OR (p.blanco_id = j.id AND p.resultado = 'NEGRA')), 0) AS perdidas,
                   COALESCE(SUM(p.resultado = 'EMPATE'), 0) AS empatadas
            FROM jugador j
            LEFT JOIN partida p ON p.negro_id = j.id OR p.blanco_id = j.id
            """;

    /** Las últimas partidas de un jugador, con el nombre de los dos jugadores y cuántos movimientos tuvo. */
    private static final String SELECT_HISTORIAL = """
            SELECT p.id, p.fecha_fin, p.tamano, p.resultado, p.motivo_fin, p.puntos_negro, p.puntos_blanco,
                   p.elo_negro, p.elo_blanco, p.cambio_negro, p.cambio_blanco,
                   p.negro_id = j.id AS con_negras,
                   jn.nombre AS negras, jb.nombre AS blancas,
                   (SELECT COUNT(*) FROM movimiento m WHERE m.partida_id = p.id) AS movimientos
            FROM jugador j
            JOIN partida p ON p.negro_id = j.id OR p.blanco_id = j.id
            LEFT JOIN jugador jn ON jn.id = p.negro_id
            LEFT JOIN jugador jb ON jb.id = p.blanco_id
            WHERE j.nombre = ?
            ORDER BY p.fecha_fin DESC, p.id DESC
            LIMIT ?
            """;

    /** Una partida con el nombre de sus dos jugadores (NULL si alguno fue eliminado). */
    private static final String SELECT_PARTIDA = """
            SELECT p.fecha_fin, p.tamano, p.komi, p.resultado, p.motivo_fin, p.puntos_negro, p.puntos_blanco,
                   jn.nombre AS negras, jb.nombre AS blancas
            FROM partida p
            LEFT JOIN jugador jn ON jn.id = p.negro_id
            LEFT JOIN jugador jb ON jb.id = p.blanco_id
            WHERE p.id = ?
            """;

    private static final String INSERT_PARTIDA = """
            INSERT INTO partida (negro_id, blanco_id, resultado, motivo_fin, tamano, komi,
                                 puntos_negro, puntos_blanco, elo_negro, elo_blanco,
                                 cambio_negro, cambio_blanco, fecha_inicio, fecha_fin)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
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
            Optional<ResultadoLogin> existente = comprobarSiExiste(c, nombre, contrasena);
            if (existente.isPresent()) {
                return existente.get();
            }
            try {
                registrar(c, nombre, contrasena);
                return ResultadoLogin.REGISTRADO;
            } catch (SQLIntegrityConstraintViolationException e) {
                // Otro cliente ha registrado ese nombre justo ahora (lo impide el UNIQUE de la tabla):
                // ya existe, así que se comprueba la contraseña como con cualquier jugador registrado
                existente = comprobarSiExiste(c, nombre, contrasena);
                if (existente.isEmpty()) {
                    throw e;
                }
                return existente.get();
            }
        } catch (SQLException e) {
            throw new ErrorBaseDatos("No se pudo comprobar el login de " + nombre + ".", e);
        }
    }

    /** Si el jugador existe, comprueba su contraseña; si no existe, devuelve vacío. */
    private static Optional<ResultadoLogin> comprobarSiExiste(Connection c, String nombre, String contrasena)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, password_hash, salt FROM jugador WHERE nombre = ?")) {
            ps.setString(1, nombre);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(comprobar(c, rs.getInt("id"), contrasena,
                        rs.getString("password_hash"), rs.getString("salt")));
            }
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
        return getFicha(nombre).map(FichaJugador::getEstadisticas);
    }

    @Override
    public Optional<FichaJugador> getFicha(String nombre) {
        // GROUP BY j.id basta: el resto de columnas de j dependen de su clave primaria
        String sql = SELECT_ESTADISTICAS + " WHERE j.nombre = ? GROUP BY j.id";
        try (Connection c = bd.abrir();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, nombre);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new FichaJugador(leerEstadisticas(rs),
                        rs.getObject("fecha_registro", LocalDateTime.class),
                        rs.getObject("ultimo_acceso", LocalDateTime.class)));
            }
        } catch (SQLException e) {
            throw new ErrorBaseDatos("No se pudo leer la ficha de " + nombre + ".", e);
        }
    }

    @Override
    public List<PartidaHistorial> historial(String nombre, int maximo) {
        try (Connection c = bd.abrir();
             PreparedStatement ps = c.prepareStatement(SELECT_HISTORIAL)) {
            ps.setString(1, nombre);
            ps.setInt(2, maximo);
            List<PartidaHistorial> lista = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    boolean conNegras = rs.getBoolean("con_negras");
                    lista.add(new PartidaHistorial(rs.getInt("id"),
                            rs.getObject("fecha_fin", LocalDateTime.class), rs.getInt("tamano"),
                            conNegras ? Piedra.NEGRA : Piedra.BLANCA,
                            nombreOVacio(rs, conNegras ? "blancas" : "negras"),
                            leerGanador(rs), rs.getString("motivo_fin"), leerPuntos(rs),
                            rs.getInt("movimientos"),
                            rs.getObject(conNegras ? "elo_negro" : "elo_blanco", Integer.class),
                            rs.getObject(conNegras ? "cambio_negro" : "cambio_blanco", Integer.class)));
                }
            }
            return lista;
        } catch (SQLException e) {
            throw new ErrorBaseDatos("No se pudo leer el historial de " + nombre + ".", e);
        }
    }

    @Override
    public Optional<Repeticion> getRepeticion(int id) {
        try (Connection c = bd.abrir()) {
            try (PreparedStatement ps = c.prepareStatement(SELECT_PARTIDA)) {
                ps.setInt(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    return Optional.of(new Repeticion(id, rs.getObject("fecha_fin", LocalDateTime.class),
                            rs.getInt("tamano"), rs.getDouble("komi"), nombreOVacio(rs, "negras"),
                            nombreOVacio(rs, "blancas"), leerGanador(rs), rs.getString("motivo_fin"),
                            leerPuntos(rs), leerMovimientos(c, id)));
                }
            }
        } catch (SQLException e) {
            throw new ErrorBaseDatos("No se pudo leer la partida " + id + ".", e);
        }
    }

    /** Los movimientos de una partida, en orden. */
    private static List<Movimiento> leerMovimientos(Connection c, int idPartida) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT color, tipo, x, y, capturas, tiempo_ms FROM movimiento WHERE partida_id = ? ORDER BY numero")) {
            ps.setInt(1, idPartida);
            List<Movimiento> lista = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int numero = lista.size() + 1;
                    Piedra color = Piedra.valueOf(rs.getString("color"));
                    long tiempo = rs.getLong("tiempo_ms");
                    lista.add(switch (Movimiento.Tipo.valueOf(rs.getString("tipo"))) {
                        case JUGADA -> Movimiento.colocar(numero, color,
                                new Point(rs.getInt("x"), rs.getInt("y")), rs.getInt("capturas"), tiempo);
                        case PASE -> Movimiento.pase(numero, color, tiempo);
                        case ABANDONO -> Movimiento.abandono(numero, color, tiempo);
                    });
                }
            }
            return lista;
        }
    }

    /** El nombre de la columna indicada, o "" si es NULL (el jugador fue eliminado). */
    private static String nombreOVacio(ResultSet rs, String columna) throws SQLException {
        String nombre = rs.getString(columna);
        return nombre == null ? "" : nombre;
    }

    /** La columna resultado ('NEGRA', 'BLANCA' o 'EMPATE') como Piedra (EMPATE = VACIA). */
    private static Piedra leerGanador(ResultSet rs) throws SQLException {
        String resultado = rs.getString("resultado");
        return resultado.equals("EMPATE") ? Piedra.VACIA : Piedra.valueOf(resultado);
    }

    /** Los puntos de la fila, o null si la partida no terminó por puntos. */
    private static Score leerPuntos(ResultSet rs) throws SQLException {
        double negras = rs.getDouble("puntos_negro");
        if (rs.wasNull()) {
            return null;
        }
        return new Score(negras, rs.getDouble("puntos_blanco"));
    }

    @Override
    public List<Estadisticas> ranking() {
        // Mismo orden que RepositorioMemoria: % de victorias, luego victorias, luego nombre
        String sql = SELECT_ESTADISTICAS + """
                 GROUP BY j.id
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
                // El Elo solo cambia si los dos siguen registrados; se calcula antes para guardarlo en la partida
                Optional<NuevoElo> elo = Optional.empty();
                if (negras.isPresent() && blancas.isPresent()) {
                    elo = Optional.of(calcularElo(negras.get(), blancas.get(), partida.getGanador()));
                }
                int idPartida = insertarPartida(c, partida, negras, blancas, elo);
                insertarMovimientos(c, idPartida, partida.getMovimientos());
                if (elo.isPresent()) {
                    guardarElo(c, negras.get(), blancas.get(), elo.get());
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
                                       Optional<FilaJugador> blancas, Optional<NuevoElo> elo) throws SQLException {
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
            if (elo.isPresent()) {
                ps.setInt(9, elo.get().getNegras());
                ps.setInt(10, elo.get().getBlancas());
                ps.setInt(11, elo.get().getNegras() - negras.orElseThrow().getElo());
                ps.setInt(12, elo.get().getBlancas() - blancas.orElseThrow().getElo());
            } else {
                for (int i = 9; i <= 12; i++) {
                    ps.setNull(i, Types.INTEGER);
                }
            }
            ps.setObject(13, p.getInicio());
            ps.setObject(14, p.getFin());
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

    /** El Elo de los dos jugadores después de la partida. */
    private static NuevoElo calcularElo(FilaJugador negras, FilaJugador blancas, Piedra ganador) {
        return new NuevoElo(
                Elo.nuevo(negras.getElo(), blancas.getElo(), Elo.puntuacion(ganador, Piedra.NEGRA)),
                Elo.nuevo(blancas.getElo(), negras.getElo(), Elo.puntuacion(ganador, Piedra.BLANCA)));
    }

    /** Guarda el nuevo Elo de los dos jugadores en la tabla jugador. */
    private static void guardarElo(Connection c, FilaJugador negras, FilaJugador blancas, NuevoElo elo)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE jugador SET elo = ? WHERE id = ?")) {
            ps.setInt(1, elo.getNegras());
            ps.setInt(2, negras.getId());
            ps.addBatch();
            ps.setInt(1, elo.getBlancas());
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
    /** El Elo de negras y de blancas después de una partida. */
    private static final class NuevoElo {

        // Atributos
        private final int negras;
        private final int blancas;

        // Constructores
        private NuevoElo(int negras, int blancas) {
            this.negras = negras;
            this.blancas = blancas;
        }

        // Getters
        private int getNegras() {
            return negras;
        }

        private int getBlancas() {
            return blancas;
        }
    }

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