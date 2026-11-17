-- =====================================================================
-- Consultas para enseñar la base de datos en MySQL Workbench (defensa).
--
-- Cómo usarlo: en Workbench, conectado como root,
-- File > Open SQL Script... > este fichero. Se pone el cursor en una
-- consulta y se ejecuta solo esa con Ctrl+Intro (el rayo con el cursor).
-- Ninguna modifica datos: solo leen.
-- =====================================================================

USE juego_go;

-- 1. Las tres tablas y sus columnas
DESCRIBE jugador;
DESCRIBE partida;
DESCRIBE movimiento;

-- 2. Jugadores registrados. La contraseña NO se guarda: solo su hash
--    PBKDF2 y la sal (cada jugador tiene una sal distinta).
SELECT id, nombre, elo, password_hash, salt, fecha_registro, ultimo_acceso
FROM jugador
ORDER BY id;

-- 3. Partidas con el nombre de cada jugador (un jugador eliminado sale
--    como "(eliminado)": su id se ha puesto a NULL con ON DELETE SET NULL).
SELECT p.id,
       COALESCE(n.nombre, '(eliminado)') AS negras,
       COALESCE(b.nombre, '(eliminado)') AS blancas,
       p.resultado, p.motivo_fin,
       CONCAT(p.tamano, 'x', p.tamano) AS tablero, p.komi,
       p.puntos_negro, p.puntos_blanco,
       p.elo_negro, p.cambio_negro, p.elo_blanco, p.cambio_blanco,
       p.fecha_inicio, p.fecha_fin,
       (SELECT COUNT(*) FROM movimiento m WHERE m.partida_id = p.id) AS movimientos
FROM partida p
         LEFT JOIN jugador n ON n.id = p.negro_id
         LEFT JOIN jugador b ON b.id = p.blanco_id
ORDER BY p.id DESC;

-- 4. Estadísticas de cada jugador, calculadas contando en partida
--    (no se guardan en jugador: así nunca se desajustan)
SELECT j.nombre, j.elo,
       COUNT(p.id) AS jugadas,
       COALESCE(SUM(p.resultado = 'NEGRA' AND p.negro_id = j.id
           OR p.resultado = 'BLANCA' AND p.blanco_id = j.id), 0) AS ganadas,
       COALESCE(SUM(p.resultado = 'EMPATE'), 0) AS empatadas,
       COALESCE(SUM(p.resultado = 'NEGRA' AND p.blanco_id = j.id
           OR p.resultado = 'BLANCA' AND p.negro_id = j.id), 0) AS perdidas
FROM jugador j
         LEFT JOIN partida p ON j.id IN (p.negro_id, p.blanco_id)
GROUP BY j.id, j.nombre, j.elo
ORDER BY j.nombre;

-- 5. Ranking por porcentaje de victorias (como el botón Ranking;
--    el programa además exige un mínimo de 5 partidas)
SELECT j.nombre,
       COUNT(p.id) AS jugadas,
       SUM(p.resultado = 'NEGRA' AND p.negro_id = j.id
           OR p.resultado = 'BLANCA' AND p.blanco_id = j.id) AS ganadas,
       ROUND(100 * SUM(p.resultado = 'NEGRA' AND p.negro_id = j.id
           OR p.resultado = 'BLANCA' AND p.blanco_id = j.id) / COUNT(p.id), 1) AS porcentaje,
       j.elo
FROM jugador j
         JOIN partida p ON j.id IN (p.negro_id, p.blanco_id)
GROUP BY j.id, j.nombre, j.elo
ORDER BY porcentaje DESC, jugadas DESC;

-- 6. Las jugadas de la última partida, en orden (lo que usa "Ver partida")
SELECT m.numero, m.color, m.tipo, m.x, m.y, m.capturas,
       ROUND(m.tiempo_ms / 1000, 1) AS segundos
FROM movimiento m
WHERE m.partida_id = (SELECT MAX(id) FROM partida)
ORDER BY m.numero;

-- 7. Cuántas filas hay en cada tabla
SELECT (SELECT COUNT(*) FROM jugador)    AS jugadores,
       (SELECT COUNT(*) FROM partida)    AS partidas,
       (SELECT COUNT(*) FROM movimiento) AS movimientos;

-- 8. Las restricciones: claves foráneas (con su ON DELETE) y CHECK
SELECT rc.TABLE_NAME AS tabla, rc.CONSTRAINT_NAME AS restriccion,
       rc.REFERENCED_TABLE_NAME AS referencia, rc.DELETE_RULE AS al_borrar
FROM information_schema.REFERENTIAL_CONSTRAINTS rc
WHERE rc.CONSTRAINT_SCHEMA = 'juego_go';

SELECT cc.CONSTRAINT_NAME AS restriccion, cc.CHECK_CLAUSE AS condicion
FROM information_schema.CHECK_CONSTRAINTS cc
WHERE cc.CONSTRAINT_SCHEMA = 'juego_go';

-- 9. Permisos del usuario que usa el servidor (no es root)
SHOW GRANTS FOR 'go_app'@'localhost';

-- =====================================================================
-- Versión 2 (rama siguiente-nivel): tiempo, hándicap y Elo.
-- Necesitan las columnas de sql/actualizar_v2.sql.
-- =====================================================================

-- 10. Con qué tiempo y con cuántas piedras de ventaja se jugó cada partida
SELECT p.id,
       COALESCE(n.nombre, '(eliminado)') AS negras,
       COALESCE(b.nombre, '(eliminado)') AS blancas,
       CASE
           WHEN p.tiempo_principal_s = 0 AND p.byoyomi_periodos = 0 THEN 'Sin límite'
           ELSE CONCAT(p.tiempo_principal_s DIV 60, ' min + ', p.byoyomi_periodos, 'x', p.byoyomi_s, ' s')
       END AS tiempo,
       p.handicap, p.komi, p.resultado, p.motivo_fin
FROM partida p
         LEFT JOIN jugador n ON n.id = p.negro_id
         LEFT JOIN jugador b ON b.id = p.blanco_id
ORDER BY p.id DESC;

-- 11. Cómo terminan las partidas: por puntos, abandono, tiempo o desconexión
SELECT motivo_fin, COUNT(*) AS partidas,
       ROUND(100 * COUNT(*) / (SELECT COUNT(*) FROM partida), 1) AS porcentaje
FROM partida
GROUP BY motivo_fin
ORDER BY partidas DESC;

-- 12. Ranking por Elo (la segunda lista del botón Ranking)
SELECT j.nombre, j.elo, COUNT(p.id) AS jugadas
FROM jugador j
         LEFT JOIN partida p ON j.id IN (p.negro_id, p.blanco_id)
GROUP BY j.id, j.nombre, j.elo
HAVING jugadas >= 5
ORDER BY j.elo DESC, j.nombre;

-- 13. Evolución del Elo de un jugador, partida a partida (cambiar el nombre)
SELECT p.id, p.fecha_fin,
       IF(p.negro_id = j.id, p.elo_negro, p.elo_blanco)       AS elo_despues,
       IF(p.negro_id = j.id, p.cambio_negro, p.cambio_blanco) AS cambio
FROM partida p
         JOIN jugador j ON j.id IN (p.negro_id, p.blanco_id)
WHERE j.nombre = 'ana' AND p.elo_negro IS NOT NULL
ORDER BY p.fecha_fin;

-- 14. Cuánto se piensa: tiempo medio por jugada de cada jugador
SELECT j.nombre,
       COUNT(*) AS jugadas,
       ROUND(AVG(m.tiempo_ms) / 1000, 1) AS segundos_de_media,
       ROUND(MAX(m.tiempo_ms) / 1000, 1) AS jugada_mas_lenta
FROM movimiento m
         JOIN partida p ON p.id = m.partida_id
         JOIN jugador j ON j.id = IF(m.color = 'NEGRA', p.negro_id, p.blanco_id)
WHERE m.tipo = 'JUGADA'
GROUP BY j.id, j.nombre
ORDER BY segundos_de_media DESC;
