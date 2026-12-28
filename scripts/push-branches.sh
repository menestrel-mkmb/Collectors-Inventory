#!/usr/bin/env bash
# Envia todas as branches locais para o remoto (padrão: origin) e configura upstream.
# Uso: ./scripts/push-branches.sh [remoto] [args extras do git push, ex.: --dry-run]
set -euo pipefail

REMOTE="${1:-origin}"
shift || true

git push --all --set-upstream "$REMOTE" "$@"
