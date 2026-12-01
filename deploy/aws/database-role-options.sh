#!/usr/bin/env bash
# Source from the startup scripts; never source the environment file itself.
configure_database_role_options() {
  local role_env="${1:-/etc/credenciales/database-roles.env}"
  DATABASE_ROLE_OPTIONS=()
  if [[ -e "$role_env" || -L "$role_env" ]]; then
    [[ -f "$role_env" && ! -L "$role_env" && "$(stat -c %a "$role_env")" == 600 ]] || {
      echo 'Dedicated database credentials require a regular protected 0600 file.' >&2
      return 1
    }
    DATABASE_ROLE_OPTIONS=(--env-file "$role_env" -f compose.database-roles.yml)
  fi
}
