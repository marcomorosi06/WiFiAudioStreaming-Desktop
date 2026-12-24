#!/usr/bin/env bash
# Puts the desktop entry and the AppStream metadata of packaging/linux into an
# AppDir, with the version and the date CHANGELOG.md gives for it.
#
# Usage: scripts/write-metainfo.sh VERSION APPDIR
#
# The names matter: appimagetool and the AppImage catalogue look for
# <desktop entry>.appdata.xml, appstreamcli wants <component id>.appdata.xml and
# the desktop entry in usr/share/applications too. The catalogue refuses an
# AppImage whose metadata does not pass "appstreamcli validate-tree".
#
# To check them (release.yml does): appstreamcli validate-tree --no-net APPDIR
set -euo pipefail

ID=eu.marcomorosi.wifiaudiostreaming

die() { echo "write-metainfo.sh: $*" >&2; exit 1; }

[ $# -eq 2 ] || die "usage: scripts/write-metainfo.sh VERSION APPDIR"
version=$1
appdir=$2
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || die "not a version: $version"
date="$(sed -n "s/^## ${version//./\\.} - \([0-9]\{4\}-[0-9]\{2\}-[0-9]\{2\}\)\$/\1/p" "$root/CHANGELOG.md")"
[ -n "$date" ] || die "CHANGELOG.md has no section \"## $version - <YYYY-MM-DD>\""
[ "$(wc -l <<< "$date")" -eq 1 ] || die "CHANGELOG.md has more than one section for $version"

# The pictures are shown from the default branch: one that was renamed or removed
# would leave a hole in the catalogues.
metainfo="$root/packaging/linux/$ID.metainfo.xml"
images="$(sed -n 's|.*<image>https://raw\.githubusercontent\.com/[^/]*/[^/]*/master/\(.*\)</image>.*|\1|p' "$metainfo")"
[ -n "$images" ] || die "no screenshot in $metainfo"
while IFS= read -r image; do
    [ -f "$root/$image" ] || die "the screenshot $image is not in the repository"
done <<< "$images"

mkdir -p "$appdir/usr/share/applications" "$appdir/usr/share/metainfo"
cp "$root/packaging/linux/$ID.desktop" "$appdir/$ID.desktop"
cp "$root/packaging/linux/$ID.desktop" "$appdir/usr/share/applications/$ID.desktop"
sed -e "s/@VERSION@/$version/" -e "s/@DATE@/$date/" "$metainfo" > "$appdir/usr/share/metainfo/$ID.appdata.xml"
