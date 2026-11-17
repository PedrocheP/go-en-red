-- =====================================================================
-- Base de datos del juego del Go (Prácticas 3-4-5, UCLM)
--
-- Cómo usarlo: en MySQL Workbench, conectado como root,
-- File > Open SQL Script... > este fichero, y ejecutarlo con el rayo.
-- Se puede ejecutar varias veces: lo que ya existe no se toca.
--
-- Para empezar de cero (BORRA TODOS LOS DATOS), ejecutar antes:
--     DROP DATABASE IF EXISTS juego_go;
-- =====================================================================

CREATE DATABASE IF NOT EXISTS juego_go
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

USE juego_go;

-- ---------------------------------------------------------------------
-- Jugadores registrados.
-- Las partidas jugadas, ganadas, perdidas y empatadas NO se guardan aquí:
-- se calculan contando en la tabla partida.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS jugador (
                                       id              INT UNSIGNED  NOT NULL AUTO_INCREMENT,
    -- utf8mb4_bin: distingue mayúsculas y tildes ("Ana" y "ana" son distintos)
                                       nombre          VARCHAR(20)   CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    password_hash   CHAR(64)      NOT NULL,   -- PBKDF2 en hexadecimal (32 bytes)
    salt            CHAR(32)      NOT NULL,   -- sal en hexadecimal (16 bytes)
    elo             INT           NOT NULL DEFAULT 1200,
    fecha_registro  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ultimo_acceso   DATETIME      NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_jugador_nombre (nombre)
    ) ENGINE = InnoDB;

-- ---------------------------------------------------------------------
-- Partidas terminadas (las canceladas sin rival no se guardan).
-- Si se borra un jugador, sus partidas se conservan con su id a NULL.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS partida (
                                       id              INT UNSIGNED  NOT NULL AUTO_INCREMENT,
                                       negro_id        INT UNSIGNED  NULL,
                                       blanco_id       INT UNSIGNED  NULL,
                                       resultado       ENUM('NEGRA', 'BLANCA', 'EMPATE') NOT NULL,
    motivo_fin      ENUM('PUNTOS', 'ABANDONO', 'TIEMPO', 'DESCONEXION') NOT NULL,
    tamano          TINYINT UNSIGNED NOT NULL,
    komi            DECIMAL(4,1)  NOT NULL,
    puntos_negro    DECIMAL(5,1)  NULL,       -- NULL si no acabó por puntos
    puntos_blanco   DECIMAL(5,1)  NULL,
    -- Elo de cada jugador DESPUÉS de la partida y cuánto cambió;
    -- NULL si no se calculó (algún jugador ya no estaba registrado)
    elo_negro       INT           NULL,
    elo_blanco      INT           NULL,
    cambio_negro    INT           NULL,
    cambio_blanco   INT           NULL,
    fecha_inicio    DATETIME      NOT NULL,
    fecha_fin       DATETIME      NOT NULL,
    -- Tiempo con el que se jugó; los tres a 0 si la partida no tenía límite
    tiempo_principal_s  INT UNSIGNED      NOT NULL DEFAULT 0,   -- segundos de reserva de cada jugador
    byoyomi_s           SMALLINT UNSIGNED NOT NULL DEFAULT 0,   -- segundos de cada periodo de byo-yomi
    byoyomi_periodos    TINYINT UNSIGNED  NOT NULL DEFAULT 0,
    -- Piedras de ventaja con las que empezaron las negras (0 = sin hándicap; si no, de 2 a 9)
    handicap            TINYINT UNSIGNED  NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT fk_partida_negro  FOREIGN KEY (negro_id)  REFERENCES jugador (id) ON DELETE SET NULL,
    CONSTRAINT fk_partida_blanco FOREIGN KEY (blanco_id) REFERENCES jugador (id) ON DELETE SET NULL,
    CONSTRAINT ck_partida_tamano CHECK (tamano IN (9, 13, 19)),
    -- hay puntos si y solo si la partida acabó por puntos
    CONSTRAINT ck_partida_puntos CHECK ((motivo_fin = 'PUNTOS')
    = (puntos_negro IS NOT NULL AND puntos_blanco IS NOT NULL)),
    -- solo se puede empatar en el recuento
    CONSTRAINT ck_partida_empate CHECK (resultado <> 'EMPATE' OR motivo_fin = 'PUNTOS')
    ) ENGINE = InnoDB;

-- ---------------------------------------------------------------------
-- Jugadas de cada partida, en orden.
-- Si se borra una partida, se borran sus jugadas.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS movimiento (
                                          id              INT UNSIGNED  NOT NULL AUTO_INCREMENT,
                                          partida_id      INT UNSIGNED  NOT NULL,
                                          numero          SMALLINT UNSIGNED NOT NULL,   -- 1, 2, 3...
                                          color           ENUM('NEGRA', 'BLANCA') NOT NULL,
    tipo            ENUM('JUGADA', 'PASE', 'ABANDONO') NOT NULL,
    x               TINYINT UNSIGNED NULL,        -- NULL en pases y abandonos
    y               TINYINT UNSIGNED NULL,
    capturas        SMALLINT UNSIGNED NOT NULL DEFAULT 0,
    tiempo_ms       INT UNSIGNED  NOT NULL,       -- lo que tardó el jugador en mover
    PRIMARY KEY (id),
    UNIQUE KEY uk_movimiento_partida_numero (partida_id, numero),
    CONSTRAINT fk_movimiento_partida FOREIGN KEY (partida_id) REFERENCES partida (id) ON DELETE CASCADE,
    -- una jugada tiene casilla; un pase o un abandono, no
    CONSTRAINT ck_movimiento_casilla CHECK ((tipo = 'JUGADA') = (x IS NOT NULL AND y IS NOT NULL))
    ) ENGINE = InnoDB;

-- ---------------------------------------------------------------------
-- Usuario de MySQL que usa el servidor del juego (no root).
-- Solo puede leer y modificar datos de juego_go, no borrar tablas.
-- La contraseña debe coincidir con la de go-servidor/src/main/resources/db.properties.
-- ---------------------------------------------------------------------
CREATE USER IF NOT EXISTS 'go_app'@'localhost' IDENTIFIED BY 'GoUclm_2026';
GRANT SELECT, INSERT, UPDATE, DELETE ON juego_go.* TO 'go_app'@'localhost';