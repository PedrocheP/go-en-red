#!/bin/sh
# Copia de seguridad diaria de juego_go en /copias (comprimida) y borrado de las antiguas.
# Para recuperar una:  gunzip -c copias/juego_go-AAAA-MM-DD_HHMM.sql.gz | docker exec -i go-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" juego_go'
dias="${GO_COPIAS_DIAS:-14}"
while true; do
    destino="/copias/juego_go-$(date +%Y-%m-%d_%H%M).sql.gz"
    if mysqldump -h mysql -uroot --single-transaction --routines --default-character-set=utf8mb4 juego_go \
            | gzip > "$destino.parcial"; then
        mv "$destino.parcial" "$destino"
        echo "$(date) copia hecha: $destino"
    else
        rm -f "$destino.parcial"
        echo "$(date) ERROR: la copia ha fallado"
    fi
    find /copias -name 'juego_go-*.sql.gz' -mtime +"$dias" -delete
    sleep 86400
done
