#!/bin/bash

set -Eeuo pipefail

psql -v ON_ERROR_STOP=1 \
    --username "$POSTGRES_USER" \
    --dbname postgres \
    --set=inventory_db="$INVENTORY_DB" \
    --set=inventory_user="$INVENTORY_DB_USER" \
    --set=inventory_password="$INVENTORY_DB_PASSWORD" \
    --set=cdms_db="$CDMS_DB" \
    --set=cdms_user="$CDMS_DB_USER" \
    --set=cdms_password="$CDMS_DB_PASSWORD" <<'EOSQL'

CREATE ROLE :"inventory_user"
    WITH LOGIN PASSWORD :'inventory_password';

CREATE DATABASE :"inventory_db"
    OWNER :"inventory_user";

CREATE ROLE :"cdms_user"
    WITH LOGIN PASSWORD :'cdms_password';

CREATE DATABASE :"cdms_db"
    OWNER :"cdms_user";

REVOKE CONNECT ON DATABASE :"inventory_db" FROM PUBLIC;
REVOKE CONNECT ON DATABASE :"cdms_db" FROM PUBLIC;

GRANT CONNECT ON DATABASE :"inventory_db" TO :"inventory_user";
GRANT CONNECT ON DATABASE :"cdms_db" TO :"cdms_user";

EOSQL