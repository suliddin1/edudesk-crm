#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

if ! command -v java >/dev/null 2>&1; then
  echo "Error: Java 21 is required but 'java' was not found on PATH." >&2
  exit 1
fi

if ! command -v mvn >/dev/null 2>&1; then
  echo "Error: Apache Maven 3.9+ is required but 'mvn' was not found on PATH." >&2
  exit 1
fi

echo "Launching EduDesk CRM from ${PROJECT_ROOT}..."
cd "${PROJECT_ROOT}"
exec mvn javafx:run "$@"
