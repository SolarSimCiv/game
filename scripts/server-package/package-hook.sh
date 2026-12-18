#!/usr/bin/env bash
# Runs after the solarsim-server package is installed or upgraded (deb postinst, rpm %post,
# pacman post_install/post_upgrade). The package only carries the CI-built release files:
# the release's own installer does the work, with its world backup and automatic rollback.
set -uo pipefail
share=/usr/share/solarsim-server
root=/opt/solarsim-java
unit=solarsim-relay.service
new=$(cat "$share/VERSION")
if [[ ! -f $root/SolarSimServer.jar ]]; then
  cat <<MSG
SolarSim server $new is installed. Set it up with one of:
  sudo solarsim-server-setup dedicated    # dedicated game server, with its relay
  sudo solarsim-server-setup relay        # relay only
MSG
  exit 0
fi
if ! grep -Fqs "$root/SolarSimServer.jar" "/etc/systemd/system/$unit"; then
  echo "SolarSim: $root isn't managed by the SolarSim installer, so it was left alone." >&2
  exit 0
fi
old=$(unzip -p "$root/SolarSimServer.jar" META-INF/MANIFEST.MF 2>/dev/null | sed -n 's/^Implementation-Version: //p' | tr -d '\r')
kind=dedicated
if grep -Eqs '^  mode: relay([[:space:]]|$)' "$root/settings.yml"; then kind=relay; fi
if [[ $old == "$new" ]]; then
  bash "$share/solarsim-install.sh" repair "$share" >/dev/null || echo "SolarSim: the maintenance tools couldn't be refreshed; the server keeps running." >&2
elif [[ -n $old && $(printf '%s\n%s\n' "$old" "$new" | sort -V | tail -n1) == "$old" ]]; then
  echo "SolarSim: the installed server ($old) is newer than this package ($new), so it was kept." >&2
  bash "$share/solarsim-install.sh" repair "$share" >/dev/null || true
else
  echo "SolarSim: updating the server from ${old:-an unknown version} to $new…"
  if bash "$share/solarsim-install.sh" update "$share/SolarSimServer.jar" "$kind" "$share/auto-update-on-start.sh"; then
    install -d "$root/.server-auto-update"
    printf '%s\n' "$new" > "$root/.server-auto-update/installed-version"
  else
    echo "SolarSim: the update didn't finish, and the previous version is running again. See: journalctl -u $unit" >&2
  fi
fi
# Never fail the package transaction: the server's own rollback has already restored it.
exit 0
