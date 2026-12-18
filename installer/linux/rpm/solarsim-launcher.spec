%global __os_install_post %{nil}
AutoReqProv: no

Name:           solarsim-launcher
Version:        %{_solarsim_version}
Release:        1%{?dist}
Summary:        SolarSim Civ CDN Game Launcher
License:        Proprietary
URL:            https://solarsim.fun/
Requires:       libX11, libXext, libXi, libXrender, libXtst, alsa-lib, freetype, fontconfig, xdg-utils
Recommends:     libsecret

%description
Official launcher for SolarSim Civ that downloads, SHA-256 verifies,
updates, and launches the desktop client.

%install
rm -rf %{buildroot}
mkdir -p %{buildroot}/opt/solarsim-launcher \
         %{buildroot}/usr/bin \
         %{buildroot}/usr/share/applications \
         %{buildroot}/usr/share/metainfo \
         %{buildroot}/usr/share/icons/hicolor/scalable/apps \
         %{buildroot}/usr/share/icons/hicolor/256x256/apps

cp -a %{_appimage_dir}/. %{buildroot}/opt/solarsim-launcher/
chmod 0755 %{buildroot}/opt/solarsim-launcher/bin/SolarSimCivLauncher
if [ -f %{buildroot}/opt/solarsim-launcher/lib/app/SolarSimCivLauncher.cfg ]; then
  sed -i 's/-Dsolarsim\.packageFormat=[^ ]*/-Dsolarsim.packageFormat=rpm/g' %{buildroot}/opt/solarsim-launcher/lib/app/SolarSimCivLauncher.cfg
fi
ln -s /opt/solarsim-launcher/bin/SolarSimCivLauncher %{buildroot}/usr/bin/solarsim-launcher
cp %{_linux_dir}/solarsim-launcher.desktop %{buildroot}/usr/share/applications/net.notaglitch.SolarSimCivLauncher.desktop
cp %{_linux_dir}/net.notaglitch.SolarSimCivLauncher.metainfo.xml %{buildroot}/usr/share/metainfo/
cp %{_assets_dir}/solarsim-launcher-icon.svg %{buildroot}/usr/share/icons/hicolor/scalable/apps/solarsim-launcher.svg
cp %{_assets_dir}/solarsim-launcher-icon.png %{buildroot}/usr/share/icons/hicolor/256x256/apps/solarsim-launcher.png

%files
/opt/solarsim-launcher
/usr/bin/solarsim-launcher
/usr/share/applications/net.notaglitch.SolarSimCivLauncher.desktop
/usr/share/metainfo/net.notaglitch.SolarSimCivLauncher.metainfo.xml
/usr/share/icons/hicolor/scalable/apps/solarsim-launcher.svg
/usr/share/icons/hicolor/256x256/apps/solarsim-launcher.png
