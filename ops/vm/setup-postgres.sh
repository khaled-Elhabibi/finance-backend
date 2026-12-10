#!/usr/bin/env bash
# FIN-8: PostgreSQL for finance-backend on the finance VM. Localhost only, sized for an
# e2-small shared with Tomcat. Safe to re-run: keeps an existing role, database and password.
set -euo pipefail
cd /

ENV_FILE=/etc/finance/finance.env

# 1 GB swap as a cushion: no swap on the VM, and Tomcat's heap can grow to 1 GB.
if ! swapon --show | grep -q /swapfile; then
  fallocate -l 1G /swapfile
  chmod 600 /swapfile
  mkswap /swapfile >/dev/null
  swapon /swapfile
  grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
  echo 'vm.swappiness=10' > /etc/sysctl.d/90-finance-swap.conf
  sysctl -q -p /etc/sysctl.d/90-finance-swap.conf
  echo "[pg] swap on"
fi

DEBIAN_FRONTEND=noninteractive apt-get install -y -q postgresql >/dev/null
PG_VER="$(ls /etc/postgresql | sort -V | tail -1)"
echo "[pg] PostgreSQL $PG_VER installed"

cat > "/etc/postgresql/$PG_VER/main/conf.d/finance.conf" <<'EOF'
# FIN-8: finance VM (e2-small, 2 GB, shared with Tomcat -Xmx1g)
listen_addresses = 'localhost'
max_connections = 30
shared_buffers = 128MB
effective_cache_size = 512MB
work_mem = 4MB
maintenance_work_mem = 64MB
timezone = 'UTC'
log_timezone = 'UTC'
EOF
systemctl enable -q postgresql
systemctl restart postgresql

if sudo -u postgres psql -tAc "select 1 from pg_roles where rolname='finance'" | grep -q 1; then
  echo "[pg] role finance already exists, password left as is"
else
  pw="$(head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n')"
  printf "create role finance login password '%s';\n" "$pw" | sudo -u postgres psql -q -v ON_ERROR_STOP=1
  sed -i -e "s|^DB_PASSWORD=.*|DB_PASSWORD=$pw|" "$ENV_FILE"
  unset pw
  echo "[pg] role finance created, password written to $ENV_FILE"
fi
if ! sudo -u postgres psql -tAc "select 1 from pg_database where datname='finance'" | grep -q 1; then
  sudo -u postgres createdb -O finance finance
  echo "[pg] database finance created"
fi

sed -i -e 's|^DB_URL=.*|DB_URL=jdbc:postgresql://localhost:5432/finance|' -e 's|^DB_USERNAME=.*|DB_USERNAME=finance|' "$ENV_FILE"
