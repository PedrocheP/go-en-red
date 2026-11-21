#!/bin/sh
# Solo la primera vez que se crea el volumen de MySQL (producción).
# juego_go.sql crea 'go_app'@'localhost' con la contraseña de desarrollo (GoUclm_2026): se quita,
# y se crea el usuario del servidor con la contraseña de .env, accesible desde la red interna de Docker.
set -e
mysql -uroot -p"$MYSQL_ROOT_PASSWORD" <<SQL
DROP USER IF EXISTS 'go_app'@'localhost';
CREATE USER 'go_app'@'%' IDENTIFIED BY '$GO_DB_CONTRASENA';
GRANT SELECT, INSERT, UPDATE, DELETE ON juego_go.* TO 'go_app'@'%';
SQL
