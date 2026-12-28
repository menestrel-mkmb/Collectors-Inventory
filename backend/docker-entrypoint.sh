#!/bin/sh
set -e

attempts=0
until ./node_modules/.bin/prisma migrate deploy; do
  attempts=$((attempts + 1))
  if [ "$attempts" -ge 30 ]; then
    echo "Falha ao aplicar migrações após $attempts tentativas." >&2
    exit 1
  fi
  echo "Aguardando banco de dados... tentativa $attempts"
  sleep 2
done

exec node dist/main.js
