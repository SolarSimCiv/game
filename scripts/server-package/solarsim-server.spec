# Built by solarsim-publish-repos from the CI-built server release; @VERSION@ and @RELEASE@ are filled in.
Name:           solarsim-server
Version:        @VERSION@
Release:        @RELEASE@
Summary:        SolarSim Civ dedicated server and relay
License:        Proprietary
URL:            https://solarsim.fun/
Packager:       Not a Glitch Studios <support@solarsim.fun>
BuildArch:      noarch
Requires:       (java-21-openjdk-headless or temurin-21-jre or temurin-21-jdk)
Requires:       python3, unzip, curl, systemd, fontconfig, coreutils, diffutils
Recommends:     (dejavu-sans-fonts or dejavu-fonts)

%description
The SolarSim Civ dedicated game server and relay, as a systemd service in /opt/solarsim-java.
Run "sudo solarsim-server-setup dedicated" (or "relay") after installing. Saves and settings
are kept across updates, and a failed update rolls back automatically.

%install
cp -a %{_sourcedir}/root/. %{buildroot}/

%post
bash /usr/share/solarsim-server/package-hook.sh

%files
/usr/share/solarsim-server
/usr/bin/solarsim-server-setup
