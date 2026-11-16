-- Solo para la base de datos de desarrollo en Docker (docker-compose.yml).
-- juego_go.sql crea el usuario 'go_app'@'localhost', pero desde fuera del contenedor
-- las conexiones no llegan como localhost: hace falta el mismo usuario para cualquier origen.
-- El puerto solo se publica en 127.0.0.1, así que nadie de la red puede usarlo.
CREATE USER IF NOT EXISTS 'go_app'@'%' IDENTIFIED BY 'GoUclm_2026';
GRANT SELECT, INSERT, UPDATE, DELETE ON juego_go.* TO 'go_app'@'%';
