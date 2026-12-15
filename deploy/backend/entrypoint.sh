#!/bin/sh
set -e
TPL=/opt/ecofarm-ds.xml.template
OUT=/opt/wildfly/standalone/deployments/ecofarm-ds.xml
: "${ECOFARM_DB_PASSWORD:?ECOFARM_DB_PASSWORD required}"
envsubst '${ECOFARM_DB_HOST} ${ECOFARM_DB_PORT} ${ECOFARM_DB_NAME} ${ECOFARM_DB_USER} ${ECOFARM_DB_PASSWORD}' < "$TPL" > "$OUT"
exec /opt/wildfly/bin/standalone.sh -b 0.0.0.0 -bmanagement 127.0.0.1
