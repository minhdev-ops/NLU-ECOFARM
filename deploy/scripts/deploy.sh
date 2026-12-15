#!/usr/bin/env bash
# Deploy stack ecofarm: build WAR trong Docker multi-stage, render datasource luc container start.
# Chay tren server: bash deploy/scripts/deploy.sh
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
if [ -f ./.env ]; then set -a; . ./.env; set +a; fi
docker compose -f docker-compose.yml up -d --build
docker compose -f docker-compose.yml ps
