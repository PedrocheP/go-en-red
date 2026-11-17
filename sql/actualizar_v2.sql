-- =====================================================================
-- Migración de juego_go a la versión 2: añade a la tabla partida el
-- tiempo con el que se jugó (tiempo principal y byo-yomi) y el hándicap.
--
-- Cómo usarlo: en MySQL Workbench, conectado como root, abrir este fichero
-- y ejecutarlo con el rayo. Se puede ejecutar varias veces: si las columnas
-- ya existen, no hace nada. Las partidas que ya había quedan "sin límite"
-- y sin hándicap.
--
-- No hace falta en una base de datos creada desde cero con juego_go.sql,
-- que ya incluye estas columnas.
-- =====================================================================

USE juego_go;

-- MySQL no tiene "ADD COLUMN IF NOT EXISTS": se mira antes si la columna
-- está y solo entonces se prepara el ALTER TABLE.
SET @falta := (SELECT COUNT(*) = 0 FROM information_schema.columns
               WHERE table_schema = 'juego_go' AND table_name = 'partida'
                 AND column_name = 'tiempo_principal_s');
SET @sql := IF(@falta,
    'ALTER TABLE partida
         ADD COLUMN tiempo_principal_s INT UNSIGNED      NOT NULL DEFAULT 0 AFTER fecha_fin,
         ADD COLUMN byoyomi_s          SMALLINT UNSIGNED NOT NULL DEFAULT 0 AFTER tiempo_principal_s,
         ADD COLUMN byoyomi_periodos   TINYINT UNSIGNED  NOT NULL DEFAULT 0 AFTER byoyomi_s',
    'SELECT ''Las columnas de tiempo ya existen: no hay nada que hacer'' AS aviso');
PREPARE sentencia FROM @sql;
EXECUTE sentencia;
DEALLOCATE PREPARE sentencia;

-- Lo mismo para el hándicap (piedras de ventaja de las negras; 0 = sin hándicap)
SET @falta := (SELECT COUNT(*) = 0 FROM information_schema.columns
               WHERE table_schema = 'juego_go' AND table_name = 'partida'
                 AND column_name = 'handicap');
SET @sql := IF(@falta,
    'ALTER TABLE partida
         ADD COLUMN handicap TINYINT UNSIGNED NOT NULL DEFAULT 0 AFTER byoyomi_periodos',
    'SELECT ''La columna handicap ya existe: no hay nada que hacer'' AS aviso');
PREPARE sentencia FROM @sql;
EXECUTE sentencia;
DEALLOCATE PREPARE sentencia;
