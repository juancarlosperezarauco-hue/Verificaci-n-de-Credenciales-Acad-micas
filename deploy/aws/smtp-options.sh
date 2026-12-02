#!/usr/bin/env bash
# Source only this helper, never the SMTP environment file.
configure_smtp_options() {
  local smtp_env="${1:-/etc/credenciales/smtp.env}"
  SMTP_OPTIONS=()
  if [[ -e "$smtp_env" || -L "$smtp_env" ]]; then
    [[ -f "$smtp_env" && ! -L "$smtp_env" && "$(stat -c %a "$smtp_env")" == 600 ]] || {
      echo 'SMTP credentials require a regular protected 0600 file.' >&2
      return 1
    }
    SMTP_OPTIONS=(--env-file "$smtp_env" -f compose.smtp.yml)
  fi
}
