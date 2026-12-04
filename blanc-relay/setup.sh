#!/usr/bin/env bash
# Blanc relay: runs a bore server so Blanc servers and realms get a public address.
# On your VPS (Ubuntu/Debian): curl -fsSL https://raw.githubusercontent.com/anjalifredy-ai/Blanc-Launcher/feature/server-hosting/blanc-relay/setup.sh | sudo bash
set -euo pipefail
[ "$(id -u)" = 0 ] || { echo "Run as root: sudo bash setup.sh"; exit 1; }

case "$(uname -m)" in
  x86_64) T=x86_64-unknown-linux-musl ;;
  aarch64|arm64) T=aarch64-unknown-linux-musl ;;
  *) echo "Unsupported CPU: $(uname -m)"; exit 1 ;;
esac

VER=$(curl -fsSL https://api.github.com/repos/ekzhang/bore/releases/latest | grep -m1 '"tag_name"' | sed -E 's/.*"([^"]+)",?/\1/')
[ -n "$VER" ] || { echo "Could not find the latest bore release"; exit 1; }
echo "Installing bore $VER ($T)"
curl -fsSL "https://github.com/ekzhang/bore/releases/download/${VER}/bore-${VER}-${T}.tar.gz" | tar -xz -C /usr/local/bin bore
chmod +x /usr/local/bin/bore

cat > /etc/systemd/system/blanc-relay.service <<'EOF'
[Unit]
Description=Blanc relay (bore server)
After=network-online.target
Wants=network-online.target

[Service]
ExecStart=/usr/local/bin/bore server --min-port 20000 --max-port 29999
Restart=always
RestartSec=3
DynamicUser=yes
LimitNOFILE=65535

[Install]
WantedBy=multi-user.target
EOF

systemctl daemon-reload
systemctl enable --now blanc-relay

if command -v ufw >/dev/null 2>&1; then
  ufw allow 7835/tcp || true
  ufw allow 20000:29999/tcp || true
fi

echo
echo "Blanc relay is running. Check: systemctl status blanc-relay"
echo "ALSO open TCP 7835 and 20000-29999 in your provider's firewall / security group."
echo "Your relay address: $(curl -fsS https://api.ipify.org || echo '<your-vps-ip>')"
