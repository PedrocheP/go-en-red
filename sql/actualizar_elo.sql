-- =====================================================================
-- Migración de juego_go: añade a la tabla partida el Elo de cada jugador
-- después de la partida y cuánto cambió (para la gráfica de evolución).
--
-- Cómo usarlo: en MySQL Workbench, conectado como root, abrir este fichero
-- y ejecutarlo con el rayo UNA SOLA VEZ. Si da el error
-- "Duplicate column name 'elo_negro'", es que ya estaba hecho: no pasa nada.
--
-- No hace falta en una base de datos creada desde cero con juego_go.sql,
-- que ya incluye estas columnas.
-- =====================================================================

USE juego_go;

ALTER TABLE partida
    ADD COLUMN elo_negro     INT NULL AFTER puntos_blanco,
    ADD COLUMN elo_blanco    INT NULL AFTER elo_negro,
    ADD COLUMN cambio_negro  INT NULL AFTER elo_blanco,
    ADD COLUMN cambio_blanco INT NULL AFTER cambio_negro;