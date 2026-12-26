#!/usr/bin/env bash
# Writes scripts/gradle-verification-metadata.xml: the SHA-256 of every file
# Gradle downloads for the release build (plugins, libraries, their metadata,
# and the platform jars of all five release platforms: FFmpeg, JavaCPP and the
# Skiko runtime), starting from the file already there. One run on Linux
# covers every platform: checkLicenceInventory with -PwriteLicenceInventory=true
# resolves the platform jars of the other systems too (licence-inventory.lock
# is put back as it was afterwards).
# Read the diff, then commit it.
#
# The file lives in scripts/, not in gradle/: Gradle reads gradle/verification-
# metadata.xml on every build, and an IDE asks for files no release needs
# (sources, javadoc) that it would refuse. The release workflow copies it into
# gradle/ and runs with --dependency-verification=strict: every file of the
# packages is checked there, and nothing is trusted by name or pattern.
#
# Gradle runs with an empty home of its own (deleted at the end): with the usual
# one it leaves out the files it had already read for another build, and the
# release, which starts from nothing, then refuses them.
#
# Usage: scripts/write-gradle-verification.sh

set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
KEPT="scripts/gradle-verification-metadata.xml"
USED="gradle/verification-metadata.xml"
INVENTORY="licence-inventory.lock"
SAVED="$(mktemp)"
# Not in /tmp, which is often in memory: this takes a few GB.
CACHE="${XDG_CACHE_HOME:-$HOME/.cache}"
mkdir -p "$CACHE"
CLEAN="$(mktemp -d "$CACHE/wfas-gradle.XXXXXX")"
# The JDKs Gradle downloaded before are still found there.
JDKS="$(find "${GRADLE_USER_HOME:-$HOME/.gradle}/jdks" -path '*/bin/javac' 2>/dev/null | sed 's|/bin/javac$||' | paste -sd, - || true)"
cp "$INVENTORY" "$SAVED"
trap 'rm -f "$USED"; cp "$SAVED" "$INVENTORY"; rm -f "$SAVED"; rm -rf "$CLEAN"' EXIT
rm -f "$USED"
[[ -f "$KEPT" ]] && cp "$KEPT" "$USED"
# Every task that downloads something for a release: the build, the packages
# of this system (createReleaseDistributable also fetches the jdk-version-probe
# jar of the Compose plugin), the checks, and the platform jars of the others.
export GRADLE_USER_HOME="$CLEAN"
./gradlew ${JDKS:+"-Porg.gradle.java.installations.paths=$JDKS"} --write-verification-metadata sha256 \
    clean compileKotlin checkHelpCoverage verifyFfmpegNatives \
    checkLicenceInventory -PwriteLicenceInventory=true \
    createReleaseDistributable packageDistributionForCurrentOS packagePortableArchives \
    --no-build-cache --no-configuration-cache --no-daemon
cp "$USED" "$KEPT.part"
mv "$KEPT.part" "$KEPT"
echo "Written: $KEPT. Read it (git diff $KEPT), then commit it."
