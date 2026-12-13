#!/usr/bin/env bash
# Installs Jenkins for this user only (no sudo): the LTS war under ~/.local/share/jenkins, run by a
# systemd user service on http://127.0.0.1:8080 with Java 21 or 25 (Jenkins needs one of them). Only this computer (and VMs on it) can
# reach it. Run again to update Jenkins to the newest LTS. See docs/jenkins.md.
set -euo pipefail
J="$HOME/.local/share/jenkins"
# The first Java Jenkins accepts (21 or 25); an empty java-21 folder left by an old package doesn't count.
JAVA="${JENKINS_JAVA:-}"
if [ -z "$JAVA" ]; then
  for j in /usr/lib/jvm/java-25-openjdk/bin/java /usr/lib/jvm/java-21-openjdk/bin/java /usr/lib/jvm/jre-25/bin/java; do
    [ -x "$j" ] && { JAVA="$j"; break; }
  done
fi
[ -x "${JAVA:-}" ] || { echo "Jenkins needs Java 21 or 25: sudo dnf install java-25-openjdk-headless"; exit 1; }
echo "== Using $JAVA"
mkdir -p "$J/home"
echo "== Downloading the Jenkins LTS"
curl -fsSL -o "$J/jenkins.war.new" https://get.jenkins.io/war-stable/latest/jenkins.war
want=$(curl -fsSL https://get.jenkins.io/war-stable/latest/jenkins.war.sha256 | awk '{print $1}')
have=$(sha256sum "$J/jenkins.war.new" | awk '{print $1}')
[ "$want" = "$have" ] || { echo "checksum mismatch, keeping the old war"; rm -f "$J/jenkins.war.new"; exit 1; }
mv "$J/jenkins.war.new" "$J/jenkins.war"
mkdir -p "$HOME/.config/systemd/user"
cat > "$HOME/.config/systemd/user/jenkins.service" <<EOF
[Unit]
Description=Jenkins for Quado builds (this user only)
After=network.target

[Service]
Environment=JENKINS_HOME=$J/home
ExecStart=$JAVA -Djava.awt.headless=true -jar $J/jenkins.war --httpListenAddress=127.0.0.1 --httpPort=8080
Restart=on-failure

[Install]
WantedBy=default.target
EOF
systemctl --user daemon-reload
systemctl --user reset-failed jenkins.service 2>/dev/null || true
systemctl --user enable jenkins.service
systemctl --user restart jenkins.service
echo "== Waiting for Jenkins to start"
up=0; for i in $(seq 1 90); do curl -fs -o /dev/null http://127.0.0.1:8080/login && { up=1; break; }; sleep 2; done
if [ $up = 0 ]; then
  echo "Jenkins didn't start. Its last messages:"; journalctl --user -u jenkins.service --no-pager -n 15; exit 1
fi
echo "Jenkins is at http://127.0.0.1:8080"
[ -f "$J/home/secrets/initialAdminPassword" ] && echo "First time: the setup password is in $J/home/secrets/initialAdminPassword"
