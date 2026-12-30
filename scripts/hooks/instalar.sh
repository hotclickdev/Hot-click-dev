#!/bin/sh
# Activa los hooks versionados. Una vez por clon: sh scripts/hooks/instalar.sh
# El ajuste vale para todos los worktrees del clon.
set -e

if ! command -v "${GITLEAKS_BIN:-gitleaks}" >/dev/null 2>&1; then
  echo "Falta gitleaks 8.30.1 (en el PATH o en GITLEAKS_BIN). Ver docs/seguridad-dev.md" >&2
  exit 1
fi

cd "$(git rev-parse --show-toplevel)"
git config core.hooksPath scripts/hooks
echo "Hooks activos: core.hooksPath = $(git config core.hooksPath)"
