#!/usr/bin/env bash
# Packs the complete Corresponding Source of the desktop packages of the
# checked-out commit into one archive, which .github/workflows/release.yml
# attaches to every release as <name>-<version>-source.tar.xz.
#
# The packages carry FFmpeg 6.1.1 as built by the JavaCPP Presets 1.5.10
# (LGPL-3.0-or-later: configured with --enable-version3) with the libraries its
# build script links into it, a Java runtime (Eclipse Temurin, GPL-2.0 with the
# Classpath Exception) and, in the .AppImage files, the AppImage runtime with
# libfuse (LGPL-2.1). Their licences ask whoever distributes the binaries to
# keep the corresponding source available; the sites the builds download it
# from can move or disappear: this archive keeps a copy next to the packages.
#
# The archive holds:
#   wifi-audio-streaming/  the program at the checked-out commit (git archive
#                          HEAD), with the WFAS v3 module and every licence text;
#   javacpp-presets/       the JavaCPP Presets at the commit of the tag 1.5.10:
#                          cppbuild.sh, ffmpeg/ (build script and patches) and the
#                          deploy actions that set up the build machines;
#   ffmpeg-sources/        every source ffmpeg/cppbuild.sh downloads for the
#                          default (LGPL) build, nasm included, as downloaded,
#                          each checked against scripts/ffmpeg-sources.lock;
#   raspberrypi-userland-<commit>.tar.gz
#                          the userland the linux-arm64 build links against;
#   OpenJDK17U-jdk-sources_<version>.tar.gz
#                          the source of the Eclipse Temurin runtime (checked
#                          against Adoptium's SHA-256);
#   appimage/              the AppImage type2-runtime, libfuse and squashfuse;
#   ffmpeg-natives.lock    the FFmpeg jars these sources are for;
#   SOURCES.txt            where every file comes from, with its SHA-256.
#
# The list of downloads is read from ffmpeg/cppbuild.sh at the pinned commit
# (its "download URL FILE" lines and the NAME=value lines they use), never run:
# only plain assignments are read, and a URL that still holds a "$" after
# expansion stops the script. x264 and x265 (only in the GPL build of FFmpeg,
# never in these packages) are left out.
#
# A source whose project moved it (zlib.net keeps only its latest release at
# the top, OpenSSL moves old releases to old/, libxml2 left xmlsoft.org and
# GNOME keeps its releases only as .tar.xz) is taken from that project's
# official archive, or from the Ubuntu package archive for the SourceForge ones,
# instead: see alternatives(); where the project publishes a
# checksum, the file is checked against it too. Every download is checked
# against its SHA-256 in scripts/ffmpeg-sources.lock, which also records where
# it came from and under which name it is kept, so later runs take the same
# file; a place that gives another file is skipped, and if no place gives the
# recorded one the script stops. Every download has time limits,
# so a server that does not answer stops the script with an error. --write-lock records the SHA-256 of what it downloads now
# into that file: run it once (and again when the Presets move), read the file,
# and commit it.
#
# Usage: scripts/package-sources.sh [--write-lock] OUTPUT.tar.xz
# Environment: TEMURIN_VERSION (e.g. 17.0.20+8), the runtime the packages are
# built with (the release workflow sets it).
# Needs bash, git, curl, tar, xz and sha256sum. Writes nothing but OUTPUT (and
# with --write-lock the lock), and a temporary folder it deletes.

set -euo pipefail
export GIT_NO_REPLACE_OBJECTS=1 GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_NOSYSTEM=1
export LC_ALL=C

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOCK="$ROOT/scripts/ffmpeg-sources.lock"
GRADLE="$ROOT/build.gradle.kts"
PRESETS_REPOSITORY=https://github.com/bytedeco/javacpp-presets.git
# The commit of the tag 1.5.10 (org.bytedeco:ffmpeg:6.1.1-1.5.10 in build.gradle.kts).
PRESETS_VERSION=1.5.10
PRESETS_COMMIT=e4d04dec6447ae154a05b140b145c580948f8273
# Raspberry Pi userland: the JavaCPP Presets 1.5.10 deploy action builds
# "master" (.github/actions/deploy-ubuntu/action.yml); this was master when
# those binaries were built (from 2023-10-20 to 2024-12-23).
USERLAND_COMMIT=96a7334ae9d5fc9db7ac92e59852377df63f1848
# AppImage runtime release used by the workflow (appimagetool --runtime-file),
# and the sources its build script pins (scripts/common/install-dependencies.sh).
RUNTIME_TAG=20251108
RUNTIME_COMMIT=dd6cebedcbddde9c82f89b011e8e1d40b6e43868
FUSE_URL=https://github.com/libfuse/libfuse/releases/download/fuse-3.15.0/fuse-3.15.0.tar.xz
FUSE_SHA256=70589cfd5e1cff7ccd6ac91c86c01be340b227285c5e200baa284e401eea2ca0
SQUASHFUSE_URL=https://github.com/vasi/squashfuse/archive/0.5.2.tar.gz
SQUASHFUSE_SHA256=db0238c5981dabbd80ee09ae15387f390091668ca060a7bc38047912491443d3

die() { echo "error: $*" >&2; exit 1; }
info() { echo "==> $*"; }

WRITE=false
if [[ "${1:-}" == "--write-lock" ]]; then WRITE=true; shift; fi
[[ $# -eq 1 ]] || die "usage: scripts/package-sources.sh [--write-lock] OUTPUT.tar.xz"
OUT="$1"
case "$OUT" in /*) ;; *) OUT="$PWD/$OUT" ;; esac
[[ "$OUT" == *.tar.xz ]] || die "the output must be a .tar.xz file"
[[ -n "${TEMURIN_VERSION:-}" ]] || die "set TEMURIN_VERSION (e.g. 17.0.20+8)"
[[ "$TEMURIN_VERSION" =~ ^([0-9]+)\.[0-9]+\.[0-9]+(\.[0-9]+)?\+[0-9]+$ ]] || die "TEMURIN_VERSION must look like 17.0.20+8"
for tool in git curl tar xz sha256sum; do
    command -v "$tool" >/dev/null 2>&1 || die "$tool is needed"
done

# The licence notes and this archive describe the FFmpeg build without GPL
# components, from these Presets: stop if build.gradle.kts changed that.
grep -q "val javacvVersion = \"$PRESETS_VERSION\"" "$GRADLE" \
    || die "build.gradle.kts no longer uses the JavaCPP Presets $PRESETS_VERSION: update PRESETS_COMMIT and the lock first"
# shellcheck disable=SC2016 # matched literally in build.gradle.kts
grep -q 'org.bytedeco:ffmpeg:\$javacvVersion' "$GRADLE" || die "build.gradle.kts no longer uses org.bytedeco:ffmpeg:\$javacvVersion"
if grep -q -E 'ffmpeg-platform-gpl|ffmpeg:[^"]*-gpl|javacv-platform' "$GRADLE"; then
    die "build.gradle.kts uses a GPL or -platform JavaCV artifact: update this script and the licence notes"
fi

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
TOP="$WORK/top"
mkdir -p "$TOP/ffmpeg-sources" "$TOP/appimage"
MANIFEST="$WORK/manifest"
: > "$MANIFEST"

# One entry of SOURCES.txt: file (in the archive), origin.
entry() {
    printf '%s\n    %s\n    sha256 %s\n' "$1" "$2" "$(sha256sum "$TOP/$1" | cut -d ' ' -f 1)" >> "$MANIFEST"
}

# Puts commit $3 of repository $2 in $TOP/$4 as a .tar.gz (checked against $3).
git_snapshot() {
    local name="$1" url="$2" commit="$3" out="$4" repo="$WORK/git-$1"
    git -c init.defaultBranch=main init -q "$repo"
    git -C "$repo" fetch -q --depth 1 "$url" "$commit" || die "cannot fetch $name $commit from $url"
    [[ "$(git -C "$repo" rev-parse 'FETCH_HEAD^{commit}')" == "$commit" ]] || die "$name: $url did not give commit $commit"
    git -C "$repo" archive --format=tar --prefix="$name/" FETCH_HEAD \
        | gzip -n -9 > "$TOP/$out"
    entry "$out" "$url  commit $commit"
}

info "the program at $(git -C "$ROOT" rev-parse HEAD)"
mkdir "$TOP/wifi-audio-streaming"
git -C "$ROOT" archive --format=tar HEAD | tar -x -C "$TOP/wifi-audio-streaming"

info "the JavaCPP Presets $PRESETS_VERSION at $PRESETS_COMMIT"
git -c init.defaultBranch=main init -q "$WORK/presets"
git -C "$WORK/presets" fetch -q --depth 1 "$PRESETS_REPOSITORY" "$PRESETS_COMMIT"
[[ "$(git -C "$WORK/presets" rev-parse FETCH_HEAD)" == "$PRESETS_COMMIT" ]] || die "the Presets are not the pinned commit"
mkdir "$TOP/javacpp-presets"
git -C "$WORK/presets" archive --format=tar FETCH_HEAD -- cppbuild.sh pom.xml LICENSE.txt README.md ffmpeg \
    .github/actions/deploy-ubuntu .github/actions/deploy-macosx .github/actions/deploy-windows \
    | tar -x -C "$TOP/javacpp-presets"
SCRIPT="$TOP/javacpp-presets/ffmpeg/cppbuild.sh"

# The plain NAME=value assignments of the script (letters, digits and . _ - only).
declare -A VARS
while IFS='=' read -r k v; do VARS[$k]="$v"; done < <(grep -E '^[A-Z0-9_]+=[A-Za-z0-9._-]+$' "$SCRIPT")

expand() {
    local s="$1" k
    # Longest names first, so that no name is replaced inside a longer one.
    for k in $(printf '%s\n' "${!VARS[@]}" | awk '{ print length, $0 }' | sort -rn | cut -d ' ' -f 2); do
        s="${s//\$\{$k\}/${VARS[$k]}}"
        s="${s//\$$k/${VARS[$k]}}"
    done
    [[ "$s" != *'$'* ]] || die "cannot expand $1"
    printf '%s' "$s"
}

declare -A EXPECTED LOCKED_NAME LOCKED_URL
if [[ -f "$LOCK" ]]; then
    while read -r sha file kept url _; do
        [[ -z "$sha" || "$sha" == \#* ]] && continue
        [[ "$sha" =~ ^[0-9a-f]{64}$ && -n "$url" ]] || die "scripts/ffmpeg-sources.lock: bad line for $file (sha256 script-file kept-as url)"
        EXPECTED[$file]="$sha"
        LOCKED_NAME[$file]="$kept"
        LOCKED_URL[$file]="$url"
    done < "$LOCK"
elif ! $WRITE; then
    die "scripts/ffmpeg-sources.lock is missing: run with --write-lock once, read it and commit it"
fi

LIST="$WORK/list"
: > "$LIST"
SKIPPED=()
while read -r _ url file; do
    url="$(expand "$url")"
    file="$(expand "$file")"
    case "$file" in x264-*|x265-*) SKIPPED+=("$file"); continue ;; esac
    [[ "$file" =~ ^[A-Za-z0-9._-]+$ ]] || die "unexpected file name $file"
    echo "$url $file" >> "$LIST"
done < <(grep -E '^download ' "$SCRIPT")
[[ -s "$LIST" ]] || die "no download found in ffmpeg/cppbuild.sh"
FFMPEG_VERSION_USED="${VARS[FFMPEG_VERSION]:-}"
[[ -n "$FFMPEG_VERSION_USED" ]] || die "no FFMPEG_VERSION in ffmpeg/cppbuild.sh"

# Official places a source moves to when its project publishes a newer one or
# leaves the site the build script names (that URL then stops working). Only the
# projects' own sites, except for the three archives of SourceForge, which at
# times answers the build servers with 403: the Ubuntu package archive keeps the
# same files. Every file is still checked against its SHA-256.
# Each line: URL, the name the file is kept under in ffmpeg-sources/, and the
# URL of the checksum the project publishes for it ("-" when it publishes none).
alternatives() {
    local file="$1" v launchpad=https://launchpad.net/ubuntu/+archive/primary/+sourcefiles
    case "$file" in
        lame-3.100.tar.gz)
            echo "$launchpad/lame/3.100-3build2/lame_3.100.orig.tar.gz $file -"
            ;;
        opencore-amr-0.1.6.tar.gz)
            echo "$launchpad/opencore-amr/0.1.6-1build1/opencore-amr_0.1.6.orig.tar.gz $file -"
            ;;
        vo-amrwbenc-0.1.3.tar.gz)
            echo "$launchpad/vo-amrwbenc/0.1.3-2build1/vo-amrwbenc_0.1.3.orig.tar.gz $file -"
            ;;
        zlib-*.tar.gz)
            v="${file#zlib-}"; v="${v%.tar.gz}"
            echo "https://zlib.net/fossils/$file $file -"
            echo "https://github.com/madler/zlib/releases/download/v$v/$file $file -"
            ;;
        openssl-*.tar.gz)
            v="${file#openssl-}"; v="${v%.tar.gz}"
            echo "https://www.openssl.org/source/old/${v%.*}/$file $file -"
            echo "https://github.com/openssl/openssl/releases/download/openssl-$v/$file $file -"
            ;;
        libxml2-*.tar.gz)
            # libxml2 left xmlsoft.org for GNOME (2022); GNOME keeps its releases
            # only as .tar.xz, with a .sha256sum next to each.
            v="${file#libxml2-}"; v="${v%.tar.gz}"
            echo "https://download.gnome.org/sources/libxml2/${v%.*}/libxml2-$v.tar.xz libxml2-$v.tar.xz https://download.gnome.org/sources/libxml2/${v%.*}/libxml2-$v.sha256sum"
            ;;
    esac
}

# Every download gives up on a server that does not answer (20 s to connect, 60 s
# below 1 KiB/s, 30 min in all) instead of waiting for ever, and retries 3 times.
CURL=(curl --proto '=https' --proto-redir '=https' --tlsv1.2 -fsSL --retry 3 --retry-delay 5
      --connect-timeout 20 --speed-limit 1024 --speed-time 60 --max-time 1800)

# Downloads source $1 (the URL of the build script) whose script name is $2. With
# a lock entry for it, only the place and name the lock records are accepted
# (the URL it records is tried first). Prints "URL NAME" of what it kept.
fetch() {
    local url="$1" file="$2" locked_url="${LOCKED_URL[$2]:-}" locked_name="${LOCKED_NAME[$2]:-}"
    local candidates alt name sums sum
    candidates="$(
        [[ -n "$locked_url" ]] && echo "$locked_url $locked_name -"
        echo "${url/#http:\/\//https://} $file -"
        alternatives "$file"
    )"
    # The same URL only once (the lock's is usually the script's own).
    candidates="$(awk '!seen[$1]++' <<< "$candidates")"
    while read -r alt name sums; do
        [[ -n "$alt" ]] || continue
        if [[ -n "$locked_name" && "$name" != "$locked_name" ]]; then
            echo "    skipped $alt (the lock keeps $file as $locked_name)" >&2
            continue
        fi
        [[ "$name" =~ ^[A-Za-z0-9._-]+$ ]] || die "unexpected file name $name"
        rm -f "$TOP/ffmpeg-sources/$name"
        echo "    trying $alt" >&2
        if ! "${CURL[@]}" -o "$TOP/ffmpeg-sources/$name" -- "$alt"; then
            echo "    $alt failed" >&2
            rm -f "$TOP/ffmpeg-sources/$name"
            continue
        fi
        # A server may answer with something else (a page, an error with status
        # 200): that place is refused, and the next one is tried.
        sum="$(sha256sum "$TOP/ffmpeg-sources/$name" | cut -d ' ' -f 1)"
        if [[ -n "${EXPECTED[$file]:-}" && "$sum" != "${EXPECTED[$file]}" ]]; then
            echo "    $alt gave a file that is not the one in scripts/ffmpeg-sources.lock" \
                "(SHA-256 $sum, $(wc -c < "$TOP/ffmpeg-sources/$name") bytes)" >&2
            rm -f "$TOP/ffmpeg-sources/$name"
            continue
        fi
        if [[ "$sums" != "-" ]]; then
            # The project's own checksum: a second check, besides the lock.
            "${CURL[@]}" -o "$WORK/published.sha256" -- "$sums" || die "cannot download $sums"
            sum="$(awk -v n="$name" '$2 == n || $2 == "*" n { print $1; exit }' "$WORK/published.sha256")"
            [[ "$sum" =~ ^[0-9a-f]{64}$ ]] || die "$sums gives no SHA-256 for $name"
            [[ "$(sha256sum "$TOP/ffmpeg-sources/$name" | cut -d ' ' -f 1)" == "$sum" ]] \
                || die "$name from $alt does not match $sums"
        fi
        echo "$alt $name"
        return 0
    done <<< "$candidates"
    return 1
}

NEW_LOCK="$WORK/lock"
{
    echo "# SHA-256 of each source ffmpeg/cppbuild.sh of the JavaCPP Presets $PRESETS_VERSION"
    echo "# ($PRESETS_COMMIT) downloads for the default (LGPL) FFmpeg build."
    echo "# Written by scripts/package-sources.sh --write-lock; read before committing."
    echo "# sha256 script-file kept-as url"
    echo "# (kept-as differs from script-file where the project now publishes the"
    echo "# same release only in another format: see alternatives() in the script)"
} > "$NEW_LOCK"
SUBSTITUTED=()
while read -r url file; do
    info "$file"
    got_url_name="$(fetch "$url" "$file")" || die "cannot get $file (from $url or any official alternative), or its source changed"
    read -r got_url got_name <<< "$got_url_name"
    got="$(sha256sum "$TOP/ffmpeg-sources/$got_name" | cut -d ' ' -f 1)"
    if [[ -n "${EXPECTED[$file]:-}" ]]; then
        [[ "$got" == "${EXPECTED[$file]}" ]] || die "$got_name is not the one in scripts/ffmpeg-sources.lock: its source changed"
    elif ! $WRITE; then
        die "$file is not in scripts/ffmpeg-sources.lock"
    fi
    echo "$got $file $got_name $got_url" >> "$NEW_LOCK"
    entry "ffmpeg-sources/$got_name" "$got_url"
    [[ "$got_name" == "$file" ]] || SUBSTITUTED+=("$got_name (the script downloads $file from $url)")
done < "$LIST"
if $WRITE; then
    cp "$NEW_LOCK" "$LOCK"
    info "wrote scripts/ffmpeg-sources.lock: read it, then commit it"
fi

# The packages take only the FFmpeg jars pinned in scripts/ffmpeg-natives.lock
# (build.gradle.kts, verifyFfmpegNatives): the archive names them, so it says
# which binaries its sources correspond to.
FFMPEG_LOCK="$ROOT/scripts/ffmpeg-natives.lock"
[[ -f "$FFMPEG_LOCK" ]] || die "scripts/ffmpeg-natives.lock is missing"
for platform in linux-x86_64 linux-arm64 macosx-x86_64 macosx-arm64 windows-x86_64; do
    grep -q -E "^${platform}[[:space:]]+ffmpeg-${FFMPEG_VERSION_USED//./\\.}-${PRESETS_VERSION//./\\.}-$platform\\.jar[[:space:]]+[0-9a-f]{64}$" "$FFMPEG_LOCK" \
        || die "scripts/ffmpeg-natives.lock pins no ffmpeg-$FFMPEG_VERSION_USED-$PRESETS_VERSION jar for $platform"
done
cp "$FFMPEG_LOCK" "$TOP/ffmpeg-natives.lock"
entry "ffmpeg-natives.lock" "scripts/ffmpeg-natives.lock of the program at the same commit"

info "Raspberry Pi userland $USERLAND_COMMIT"
git_snapshot raspberrypi-userland https://github.com/raspberrypi/userland "$USERLAND_COMMIT" \
    "raspberrypi-userland-$USERLAND_COMMIT.tar.gz"

MAJOR="${TEMURIN_VERSION%%.*}"
TEMURIN_FILE="OpenJDK${MAJOR}U-jdk-sources_${TEMURIN_VERSION//+/_}.tar.gz"
TEMURIN_URL="https://github.com/adoptium/temurin${MAJOR}-binaries/releases/download/jdk-${TEMURIN_VERSION//+/%2B}/$TEMURIN_FILE"
info "$TEMURIN_FILE"
"${CURL[@]}" -o "$TOP/$TEMURIN_FILE" -- "$TEMURIN_URL" || die "cannot download $TEMURIN_URL"
"${CURL[@]}" -o "$WORK/temurin.sha256" -- "$TEMURIN_URL.sha256.txt" || die "cannot download $TEMURIN_URL.sha256.txt"
expected="$(awk '{ print $1; exit }' "$WORK/temurin.sha256")"
actual="$(sha256sum "$TOP/$TEMURIN_FILE" | cut -d ' ' -f 1)"
[[ "$expected" == "$actual" ]] || die "$TEMURIN_FILE has SHA-256 $actual, Adoptium says $expected"
entry "$TEMURIN_FILE" "$TEMURIN_URL (SHA-256 checked against Adoptium's .sha256.txt)"

info "the AppImage runtime $RUNTIME_TAG, libfuse and squashfuse"
git_snapshot type2-runtime https://github.com/AppImage/type2-runtime "$RUNTIME_COMMIT" \
    "appimage/type2-runtime-$RUNTIME_TAG.tar.gz"
for spec in "fuse-3.15.0.tar.xz $FUSE_URL $FUSE_SHA256" "squashfuse-0.5.2.tar.gz $SQUASHFUSE_URL $SQUASHFUSE_SHA256"; do
    read -r name url sha <<< "$spec"
    "${CURL[@]}" -o "$TOP/appimage/$name" -- "$url" || die "cannot download $url"
    [[ "$(sha256sum "$TOP/appimage/$name" | cut -d ' ' -f 1)" == "$sha" ]] || die "$url is not the pinned file"
    entry "appimage/$name" "$url"
done

cat > "$TOP/SOURCES.txt" <<EOF
The complete Corresponding Source of WiFi Audio Streaming (Desktop) at
commit $(git -C "$ROOT" rev-parse HEAD).

wifi-audio-streaming/  the program (EUPL-1.2), from
                       https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop.
                       Build it as its BUILDING.md says. Licences:
                       src/main/resources/licenses/README.txt.
javacpp-presets/       $PRESETS_REPOSITORY at $PRESETS_COMMIT
                       (tag $PRESETS_VERSION): ffmpeg/cppbuild.sh builds FFmpeg
                       $FFMPEG_VERSION_USED and the libraries below into
                       org.bytedeco:ffmpeg:$FFMPEG_VERSION_USED-$PRESETS_VERSION (LGPL-3.0-or-later),
                       the FFmpeg the packages carry. Before building it changes
                       some sources: the patches in ffmpeg/ (ffmpeg.patch, and
                       ffmpeg-macosx.patch on macOS; lame.patch;
                       openssl-android.patch; libvpx-linux-arm.patch on
                       linux-arm64) and the "sedinplace" edits in the script.
                       The deploy actions in .github/actions/ set up the machines.
ffmpeg-sources/        every source that script downloads for the default build,
                       as downloaded. Put them where the script downloads them,
                       then run it as the Presets' README says. Not included:
                       ${SKIPPED[*]:-nothing} (only the GPL build of FFmpeg uses them).
                       Kept in another format, because the project now publishes
                       the same release only that way (recompress it as the script
                       names it, or change its "download" line, before building):
                       ${SUBSTITUTED[*]:-none}.
raspberrypi-userland-$USERLAND_COMMIT.tar.gz
                       the userland the linux-arm64 build links against.
$TEMURIN_FILE
                       the source of Eclipse Temurin $TEMURIN_VERSION, the Java
                       runtime of the packages.
appimage/              the AppImage type2-runtime release $RUNTIME_TAG and the
                       libfuse and squashfuse sources its build script pins.
ffmpeg-natives.lock    the FFmpeg jars of the packages, with their SHA-256: these
                       sources are for those binaries, and the build refuses
                       any other.

FILES
$(cat "$MANIFEST")
EOF

info "packing $OUT"
# Fixed names, owners, dates and order, and one xz thread: the same commit
# gives the same archive.
tar --sort=name --owner=0 --group=0 --numeric-owner --mtime='2026-01-01 00:00Z' \
    -C "$TOP" -cf - . | xz -T1 -6 > "$OUT.part"
mv "$OUT.part" "$OUT"
sha256sum "$OUT"
