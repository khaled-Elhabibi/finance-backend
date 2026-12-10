#!/usr/bin/env bash
# Runs ON the app VM as the `deploy` user (Jenkins pipes it over ssh):
#
#   ssh deploy@<vm> 'bash -s -- /opt/tomcat/releases/<uploaded>.war' < ops/deploy/remote-deploy.sh
#
# Keeps the running WAR as ROOT.war.prev, swaps in the new one, restarts Tomcat,
# then waits for /actuator/health to say UP. Exits non-zero (failing the build) if it doesn't.
set -euo pipefail
cd /

NEW_WAR="${1:?usage: remote-deploy.sh <uploaded war>}"
WEBAPPS=/opt/tomcat/webapps
RELEASES=/opt/tomcat/releases
HEALTH_URL="${HEALTH_URL:-http://localhost:8080/actuator/health}"
HEALTH_TIMEOUT="${HEALTH_TIMEOUT:-180}"   # seconds

log() { printf '[deploy] %s\n' "$*"; }

[[ -f "$NEW_WAR" ]] || { log "missing $NEW_WAR"; exit 1; }

if [[ -f "$WEBAPPS/ROOT.war" ]]; then
  cp -p "$WEBAPPS/ROOT.war" "$RELEASES/ROOT.war.prev"
  log "kept the current WAR as $RELEASES/ROOT.war.prev"
fi

# Fail before stopping Tomcat if the old unpacked app can't be removed (needs group-writable files: UMASK=0007).
if [[ -d "$WEBAPPS/ROOT" ]] && [[ -n "$(find "$WEBAPPS/ROOT" ! -perm -g+w -print -quit)" ]]; then
  log "cannot remove $WEBAPPS/ROOT: files are not group-writable (is UMASK=0007 set for tomcat?)"
  exit 1
fi

log "stopping tomcat"
sudo systemctl stop tomcat
# Whatever happens next, never leave Tomcat stopped.
trap 'rc=$?; if ! systemctl is-active --quiet tomcat; then log "starting tomcat after a failure"; sudo systemctl start tomcat || true; fi; exit $rc' EXIT

# Remove the old exploded app so Tomcat unpacks the new WAR cleanly.
rm -rf "$WEBAPPS/ROOT"
cp -f "$NEW_WAR" "$WEBAPPS/ROOT.war"   # the upload stays in releases/ for manual rollbacks
chmod 640 "$WEBAPPS/ROOT.war"

log "starting tomcat"
sudo systemctl start tomcat

log "waiting up to ${HEALTH_TIMEOUT}s for $HEALTH_URL"
deadline=$(( SECONDS + HEALTH_TIMEOUT ))
not_found=0
while (( SECONDS < deadline )); do
  body="$(curl -sS --max-time 5 -w '\n%{http_code}' "$HEALTH_URL" 2>/dev/null || true)"
  code="${body##*$'\n'}"; body="${body%$'\n'*}"
  # Tomcat only opens its port after deploying the apps, so a 404 at / means the app failed to start.
  if [[ "$code" == 404 ]]; then
    (( ++not_found >= 3 )) && { log "Tomcat is up but the app is not (HTTP 404)"; break; }
  fi
  if [[ "$code" == 200 && "$body" == *'"status":"UP"'* ]]; then
    log "healthy after $(( HEALTH_TIMEOUT - (deadline - SECONDS) ))s: $body"
    # Keep the last 5 uploads around for manual rollbacks; drop older ones.
    ls -1t "$RELEASES"/finance-backend-*.war 2>/dev/null | tail -n +6 | xargs -r rm -f
    exit 0
  fi
  sleep 3
done

log "NOT healthy. Last response: HTTP ${code:-none} ${body:-}"
log "tomcat: $(systemctl is-active tomcat || true)"
latest_log="$(ls -1t /opt/tomcat/logs/catalina.*.log 2>/dev/null | head -1 || true)"
if [[ -n "$latest_log" ]]; then
  log "last lines of $latest_log:"
  tail -n 60 "$latest_log" || true
fi
exit 1
