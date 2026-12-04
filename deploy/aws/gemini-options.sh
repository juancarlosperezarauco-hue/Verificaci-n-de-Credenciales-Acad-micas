#!/usr/bin/env bash
# Source this helper, never the file containing the key.
configure_gemini_options() {
  local gemini_env="${1:-/etc/credenciales/gemini.env}"
  GEMINI_OPTIONS=()
  if [[ -e "$gemini_env" || -L "$gemini_env" ]]; then
    [[ -f "$gemini_env" && ! -L "$gemini_env" && "$(stat -c %a "$gemini_env")" == 600 ]] || {
      echo 'Gemini credentials require a protected regular 0600 file.' >&2
      return 1
    }
    GEMINI_OPTIONS=(--env-file "$gemini_env" -f compose.gemini.yml)
  fi
}
