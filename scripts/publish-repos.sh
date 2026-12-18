#!/usr/bin/env bash
# Build and sign the SolarSim package repositories on pluto from a published CDN release.
#
#   sudo solarsim-publish-repos 0.8.8c8.1
#
# Reads packages from /srv/solarsim-cdn/releases/<version>/ and (re)generates, under
# /srv/solarsim-cdn/repo/ (served at https://solarsim.fun/cdn/repo/):
#   apt/      Debian/Ubuntu (amd64, arm64)          signed Release/InRelease
#   rpm/      Fedora/openSUSE/RHEL (x86_64, aarch64) signed packages + repomd.xml.asc
#   arch/     Arch/Manjaro/Arch ARM (x86_64, aarch64) signed packages + database
#   alpine/   Alpine (x86_64, aarch64)              signed APKINDEX
#   flatpak/  OSTree repo + .flatpakrepo/.flatpakref  signed summary and commits
#   fdroid/   F-Droid repo for the Android APK        signed index
# Signing keys stay in /srv/solarsim-repo-keys (root only); only public keys are published.
# Older versions already in the repos are kept. Snap has no self-hosted repos: it stays a direct download.
set -euo pipefail

V="${1:?usage: $0 <version>}"
[[ "$V" =~ ^[0-9]+\.[0-9]+\.[0-9]+(c[0-9]+(\.[0-9]+)?)?$ ]] || { echo "bad version: $V"; exit 2; }
[ "$(id -u)" = 0 ] || { echo "run as root"; exit 2; }

CDN=/srv/solarsim-cdn
SRC=$CDN/releases/$V
REPO=$CDN/repo
KEYS=/srv/solarsim-repo-keys
URL=https://solarsim.fun/cdn/repo
NAME="Not a Glitch Studios"
export GNUPGHOME=$KEYS/gnupg
[ -d "$SRC" ] || { echo "no release folder $SRC"; exit 2; }

install -d -m 700 "$KEYS" "$GNUPGHOME" "$KEYS/alpine" "$KEYS/fdroid"
install -d -m 755 "$REPO"
# Docker here is the snap build, which can only mount folders under /var/snap/docker/common:
# stage each container step there (root only) and copy the results back.
W=/var/snap/docker/common/solarsim-repo-work
rm -rf "$W"; install -d -m 700 "$W"
trap 'rm -rf "$W"' EXIT
stage_in()  { install -d "$W/$1" "$2"; rsync -a --delete "$2/" "$W/$1/"; }
stage_out() { rsync -a --delete "$W/$1/" "$2/"; }

# ---------- keys ----------
if ! gpg --batch --list-secret-keys "$NAME" >/dev/null 2>&1; then
  echo "== creating the $NAME repository signing key"
  gpg --batch --passphrase '' --quick-gen-key "$NAME (SolarSim package signing)" rsa4096 sign 5y
fi
FPR=$(gpg --batch --with-colons --list-secret-keys "$NAME" | awk -F: '/^fpr:/ {print $10; exit}')
gpg --batch --yes --armor --export "$FPR" > "$REPO/solarsim.asc"
gpg --batch --yes --export "$FPR" > "$REPO/solarsim.gpg"
echo "$FPR" > "$REPO/FINGERPRINT"
echo "signing key $FPR"

ALPINE_KEY=$KEYS/alpine/solarsim-repo.rsa
if [ ! -f "$ALPINE_KEY" ]; then
  openssl genrsa -out "$ALPINE_KEY" 4096 2>/dev/null
  openssl rsa -in "$ALPINE_KEY" -pubout -out "$ALPINE_KEY.pub" 2>/dev/null
  chmod 600 "$ALPINE_KEY"
fi

pick() { ls "$SRC"/$1 2>/dev/null | head -n1; }

# ---------- apt ----------
echo "== apt"
A=$REPO/apt
install -d "$A/pool/main/s/solarsim-launcher"
for arch in x64:amd64 arm64:arm64; do
  f=$(pick "SolarSimCiv-Launcher-${arch%%:*}-$V.deb"); [ -n "$f" ] || continue
  install -m 644 "$f" "$A/pool/main/s/solarsim-launcher/solarsim-launcher_${V}_${arch##*:}.deb"
done
( cd "$A"
  for arch in amd64 arm64; do
    d=dists/stable/main/binary-$arch; install -d "$d"
    apt-ftparchive --arch "$arch" packages pool/main > "$d/Packages"
    gzip -9kf "$d/Packages"
  done
  apt-ftparchive \
    -o APT::FTPArchive::Release::Origin="$NAME" -o APT::FTPArchive::Release::Label="SolarSim Civ" \
    -o APT::FTPArchive::Release::Suite=stable -o APT::FTPArchive::Release::Codename=stable \
    -o APT::FTPArchive::Release::Architectures="amd64 arm64" -o APT::FTPArchive::Release::Components=main \
    -o APT::FTPArchive::Release::Description="SolarSim Civ launcher" \
    release dists/stable > dists/stable/Release.tmp
  mv dists/stable/Release.tmp dists/stable/Release
  gpg --batch --yes --local-user "$FPR" --clearsign -o dists/stable/InRelease dists/stable/Release
  gpg --batch --yes --local-user "$FPR" -abs -o dists/stable/Release.gpg dists/stable/Release )
cat > "$A/solarsim.sources" <<EOF
Types: deb
URIs: $URL/apt
Suites: stable
Components: main
Signed-By: /usr/share/keyrings/solarsim.gpg
EOF

# ---------- rpm ----------
echo "== rpm"
for arch in x64:x86_64 arm64:aarch64; do
  f=$(pick "SolarSimCiv-Launcher-${arch%%:*}-$V.rpm"); [ -n "$f" ] || continue
  d=$REPO/rpm/${arch##*:}; install -d "$d"
  out=$d/solarsim-launcher-$V-1.${arch##*:}.rpm
  install -m 644 "$f" "$out"
  rpmsign --define "_gpg_name $FPR" --define "_gpg_path $GNUPGHOME" --define "_openpgp_sign gpg" --addsign "$out" >/dev/null
done
stage_in rpm "$REPO/rpm"
docker run --rm -v "$W/rpm:/r" fedora:41 sh -c \
  'dnf -q -y install createrepo_c >/dev/null && for d in /r/x86_64 /r/aarch64; do [ -d "$d" ] && createrepo_c -q --update "$d"; done'
stage_out rpm "$REPO/rpm"
for d in "$REPO"/rpm/*/repodata; do
  gpg --batch --yes --local-user "$FPR" --armor --detach-sign -o "$d/repomd.xml.asc" "$d/repomd.xml"
done
cat > "$REPO/rpm/solarsim.repo" <<EOF
[solarsim]
name=SolarSim Civ
baseurl=$URL/rpm/\$basearch
enabled=1
gpgcheck=1
repo_gpgcheck=1
gpgkey=$URL/solarsim.asc
EOF

# ---------- arch ----------
echo "== arch"
for arch in x64:x86_64 arm64:aarch64; do
  f=$(pick "SolarSimCiv-Launcher-${arch%%:*}-$V.pkg.tar.zst"); [ -n "$f" ] || continue
  d=$REPO/arch/${arch##*:}; install -d "$d"
  out=$d/solarsim-launcher-bin-$V-1-${arch##*:}.pkg.tar.zst
  install -m 644 "$f" "$out"
  gpg --batch --yes --local-user "$FPR" --detach-sign --no-armor -o "$out.sig" "$out"
done
stage_in arch "$REPO/arch"
docker run --rm -v "$W/arch:/r" archlinux:latest sh -c \
  'for d in /r/x86_64 /r/aarch64; do [ -d "$d" ] || continue; cd "$d"; rm -f solarsim.db* solarsim.files*; repo-add -q --include-sigs solarsim.db.tar.gz *.pkg.tar.zst; done'
stage_out arch "$REPO/arch"
for d in "$REPO"/arch/*/; do
  ( cd "$d"
    for db in solarsim.db.tar.gz solarsim.files.tar.gz; do
      gpg --batch --yes --local-user "$FPR" --detach-sign --no-armor -o "$db.sig" "$db"
    done
    ln -sfn solarsim.db.tar.gz solarsim.db; ln -sfn solarsim.db.tar.gz.sig solarsim.db.sig
    ln -sfn solarsim.files.tar.gz solarsim.files; ln -sfn solarsim.files.tar.gz.sig solarsim.files.sig )
done

# ---------- alpine ----------
echo "== alpine"
# CI signs each .apk with a throwaway key, which apk rejects, so each package is re-signed with the repo key.
install -d "$W/apkin/x86_64" "$W/apkin/aarch64" "$W/tools"
for arch in x64:x86_64 arm64:aarch64; do
  f=$(pick "SolarSimCiv-Launcher-musl-${arch%%:*}-$V.apk"); [ -n "$f" ] || continue
  pv=$(tar -xzOf "$f" .PKGINFO 2>/dev/null | awk -F' = ' '$1=="pkgver"{print $2}')
  cp "$f" "$W/apkin/${arch##*:}/solarsim-launcher-$pv.apk"
  install -d "$REPO/alpine/stable/${arch##*:}"
done
install -m 644 "$ALPINE_KEY.pub" "$REPO/alpine/solarsim-repo.rsa.pub"
cp /usr/local/lib/solarsim/apk-resign.py "$W/tools/"
stage_in alpine "$REPO/alpine"; stage_in alpinekey "$KEYS/alpine"
docker run --rm -v "$W/alpine:/r" -v "$W/alpinekey:/k:ro" -v "$W/apkin:/in:ro" -v "$W/tools:/t:ro" alpine:3.21 sh -ec '
  apk add -q abuild python3 >/dev/null
  cp /k/solarsim-repo.rsa.pub /etc/apk/keys/
  for a in x86_64 aarch64; do
    d=/r/stable/$a; [ -d "$d" ] || continue
    for p in /in/$a/*.apk; do [ -f "$p" ] && python3 /t/apk-resign.py "$p" "$d/$(basename "$p")" /k/solarsim-repo.rsa; done
    cd "$d"; rm -f APKINDEX.tar.gz
    apk index -q --no-warnings --rewrite-arch "$a" -d "SolarSim Civ" -o APKINDEX.tar.gz *.apk
    abuild-sign -q -k /k/solarsim-repo.rsa APKINDEX.tar.gz
  done'
stage_out alpine "$REPO/alpine"; rm -rf "$W/alpinekey" "$W/apkin" "$W/tools"

# ---------- flatpak ----------
echo "== flatpak"
F=$REPO/flatpak
install -d "$F"
GPGKEY_B64=$(base64 -w0 "$REPO/solarsim.gpg")
stage_in flatpak "$F"; stage_in gnupg "$GNUPGHOME"
install -d "$W/src"; cp "$SRC"/SolarSimCiv-Launcher-*-"$V".flatpak "$W/src/"
docker run --rm -v "$W/flatpak:/f" -v "$W/src:/src:ro" -v "$W/gnupg:/gnupg" fedora:41 sh -c "
  dnf -q -y install flatpak ostree gnupg2 >/dev/null
  [ -d /f/repo/objects ] || ostree --repo=/f/repo init --mode=archive-z2
  for b in /src/SolarSimCiv-Launcher-x64-$V.flatpak /src/SolarSimCiv-Launcher-arm64-$V.flatpak; do
    [ -f \"\$b\" ] && flatpak build-import-bundle --no-update-summary --gpg-sign=$FPR --gpg-homedir=/gnupg /f/repo \"\$b\"
  done
  flatpak build-update-repo --title='SolarSim Civ' --gpg-sign=$FPR --gpg-homedir=/gnupg /f/repo
  ostree --repo=/f/repo refs | grep '^app/' > /f/REFS
"
stage_out flatpak "$F"; rm -rf "$W/gnupg" "$W/src"
BRANCH=$(awk -F/ 'NR==1{print $4}' "$F/REFS")
cat > "$F/solarsim.flatpakrepo" <<EOF
[Flatpak Repo]
Title=SolarSim Civ
Url=$URL/flatpak/repo/
Homepage=https://solarsim.fun/
Comment=SolarSim Civ launcher by $NAME
GPGKey=$GPGKEY_B64
EOF
cat > "$F/solarsim.flatpakref" <<EOF
[Flatpak Ref]
Title=SolarSim Civ Launcher
Name=net.notaglitch.SolarSimCivLauncher
Branch=${BRANCH:-master}
Url=$URL/flatpak/repo/
SuggestRemoteName=solarsim
Homepage=https://solarsim.fun/
IsRuntime=false
RuntimeRepo=https://dl.flathub.org/repo/flathub.flatpakrepo
GPGKey=$GPGKEY_B64
EOF

# ---------- f-droid ----------
echo "== f-droid"
FD=$KEYS/fdroid
APK=$(pick "SolarSimCiv-v$V-*.apk")
if [ -n "$APK" ]; then
  install -d "$FD/repo"
  install -m 644 "$APK" "$FD/repo/net.notaglitch.SolarSim_$(basename "$APK" .apk | sed 's/.*-//').apk"
  stage_in fdroid "$FD"
  docker run --rm -v "$W/fdroid:/fd" -w /fd debian:trixie sh -c "
    export DEBIAN_FRONTEND=noninteractive
    apt-get -qq update >/dev/null && apt-get -qq install -y fdroidserver apksigner default-jdk-headless >/dev/null 2>&1
    if [ ! -f config.yml ]; then
      fdroid init -q >/dev/null 2>&1
      cat >> config.yml <<'C'
repo_url: $URL/fdroid/repo
repo_name: SolarSim Civ
repo_description: >-
  Official builds of SolarSim Civ for Android, published by $NAME.
C
    fi
    chmod 600 config.yml
    fdroid update -q --create-metadata --use-date-from-apk
  "
  stage_out fdroid "$FD"; rm -rf "$W/fdroid"
  install -d "$REPO/fdroid"
  rsync -a --delete --exclude 'index-*.html' "$FD/repo/" "$REPO/fdroid/repo/"
fi

chown -R root:root "$REPO"
chmod -R a+rX "$REPO"
echo "REPOS UPDATED for $V (key $FPR)"
