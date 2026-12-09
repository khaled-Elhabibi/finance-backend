#!/usr/bin/env bash
# FIN-4: prepare the app VM (Debian/Ubuntu) to run finance-backend as a WAR on Tomcat.
#
#   sudo ./setup-vm.sh "<jenkins public key line>"
#
# Safe to run again: every step checks before it changes anything.
# Installs: OpenJDK 17, Tomcat 11 (Spring Boot 4 needs Jakarta Servlet 6.1 -> Tomcat 11),
# a systemd unit, a restricted `deploy` user for Jenkins, and /etc/finance/finance.env.
set -euo pipefail

JENKINS_PUBKEY="${1:-}"
TOMCAT_MAJOR=11
TOMCAT_VERSION="${TOMCAT_VERSION:-}"   # e.g. 11.0.15; empty = latest 11.0.x on the Apache mirror
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"

[[ $EUID -eq 0 ]] || { echo "Run with sudo." >&2; exit 1; }

log() { printf '\n==> %s\n' "$*"; }

log "Packages"
apt-get update -qq
apt-get install -y -qq openjdk-17-jdk-headless curl ca-certificates

if [[ -z "$TOMCAT_VERSION" ]]; then
  TOMCAT_VERSION="$(curl -fsSL "https://dlcdn.apache.org/tomcat/tomcat-${TOMCAT_MAJOR}/" \
    | grep -oE "v${TOMCAT_MAJOR}\.[0-9]+\.[0-9]+/" | tr -d 'v/' | sort -V | tail -1)"
fi
[[ -n "$TOMCAT_VERSION" ]] || { echo "Could not find a Tomcat ${TOMCAT_MAJOR} version." >&2; exit 1; }

log "Users"
id tomcat &>/dev/null || useradd --system --home-dir /opt/tomcat --shell /usr/sbin/nologin tomcat
id deploy &>/dev/null || useradd --create-home --shell /bin/bash deploy
usermod -aG tomcat deploy   # lets deploy write WARs into webapps/

log "Tomcat ${TOMCAT_VERSION}"
if [[ ! -f /opt/tomcat/RELEASE-NOTES ]] || ! grep -q "Apache Tomcat Version ${TOMCAT_VERSION}" /opt/tomcat/RELEASE-NOTES; then
  tmp="$(mktemp -d)"
  base="https://dlcdn.apache.org/tomcat/tomcat-${TOMCAT_MAJOR}/v${TOMCAT_VERSION}/bin"
  curl -fsSL -o "$tmp/tomcat.tgz"        "$base/apache-tomcat-${TOMCAT_VERSION}.tar.gz"
  curl -fsSL -o "$tmp/tomcat.tgz.sha512" "$base/apache-tomcat-${TOMCAT_VERSION}.tar.gz.sha512"
  (cd "$tmp" && echo "$(cut -d' ' -f1 tomcat.tgz.sha512)  tomcat.tgz" | sha512sum -c -)
  systemctl stop tomcat 2>/dev/null || true
  mkdir -p /opt/tomcat
  tar -xzf "$tmp/tomcat.tgz" -C /opt/tomcat --strip-components=1
  rm -rf "$tmp"
  # Drop the sample apps; ROOT.war from Jenkins becomes the site root.
  rm -rf /opt/tomcat/webapps/{ROOT,docs,examples,host-manager,manager}
fi
chown -R tomcat:tomcat /opt/tomcat
chmod -R g+rX,o-rwx /opt/tomcat
chmod 2775 /opt/tomcat/webapps   # group-writable for deploy, new files stay in group tomcat
mkdir -p /opt/tomcat/releases && chown deploy:tomcat /opt/tomcat/releases   # WAR backups (.prev)

log "App config /etc/finance/finance.env"
mkdir -p /etc/finance
if [[ ! -f /etc/finance/finance.env ]]; then
  install -m 640 -o root -g tomcat "$SCRIPT_DIR/finance.env.example" /etc/finance/finance.env
  echo "   -> edit /etc/finance/finance.env and set DB_PASSWORD"
fi

log "systemd unit"
JAVA_HOME_DIR="$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")"
sed "s|^Environment=JAVA_HOME=.*|Environment=JAVA_HOME=${JAVA_HOME_DIR}|" \
  "$SCRIPT_DIR/tomcat.service" > /etc/systemd/system/tomcat.service
systemctl daemon-reload
systemctl enable tomcat

log "sudo rules for deploy (tomcat service control only)"
SYSTEMCTL="$(command -v systemctl)"
cat > /etc/sudoers.d/deploy-tomcat <<EOF
deploy ALL=(root) NOPASSWD: ${SYSTEMCTL} start tomcat, ${SYSTEMCTL} stop tomcat, ${SYSTEMCTL} restart tomcat, ${SYSTEMCTL} status tomcat, ${SYSTEMCTL} is-active tomcat
EOF
chmod 440 /etc/sudoers.d/deploy-tomcat
visudo -cf /etc/sudoers.d/deploy-tomcat

log "Jenkins SSH key"
install -d -m 700 -o deploy -g deploy /home/deploy/.ssh
touch /home/deploy/.ssh/authorized_keys
if [[ -n "$JENKINS_PUBKEY" ]] && ! grep -qF "$JENKINS_PUBKEY" /home/deploy/.ssh/authorized_keys; then
  echo "$JENKINS_PUBKEY" >> /home/deploy/.ssh/authorized_keys
fi
chown deploy:deploy /home/deploy/.ssh/authorized_keys
chmod 600 /home/deploy/.ssh/authorized_keys
[[ -s /home/deploy/.ssh/authorized_keys ]] || echo "   -> no key yet: rerun with the Jenkins public key (FIN-5)"

log "Host firewall"
if command -v ufw &>/dev/null && ufw status | grep -q "Status: active"; then
  ufw allow OpenSSH
  ufw allow 8080/tcp
else
  echo "   ufw not active; on GCP the VPC firewall rules control access (see README)."
fi

log "Start"
systemctl restart tomcat
sleep 5
systemctl --no-pager --lines=0 status tomcat
echo
echo "Done. Tomcat ${TOMCAT_VERSION} on :8080, java at ${JAVA_HOME_DIR}."
