#!/bin/sh
# Runs once when the PostgreSQL data volume is initialised.
# POSTGRES_DB is already created by the official image; also prepare the automated-test database.
set -e

TEST_DB="${TEST_DB_NAME:-management_system_test}"

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<EOSQL
SELECT format('CREATE DATABASE %I OWNER %I', '${TEST_DB}', '${POSTGRES_USER}')
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = '${TEST_DB}') \gexec
EOSQL
