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
# Usage: scripts/write-gradle-verification.sh

set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
KEPT="scripts/gradle-verification-metadata.xml"
USED="gradle/verification-metadata.xml"
INVENTORY="licence-inventory.lock"
SAVED="$(mktemp)"
cp "$INVENTORY" "$SAVED"
trap 'rm -f "$USED"; cp "$SAVED" "$INVENTORY"; rm -f "$SAVED"' EXIT
rm -f "$USED"
[[ -f "$KEPT" ]] && cp "$KEPT" "$USED"
# Every task that downloads something for a release: the build, the packages
# of this system (createReleaseDistributable also fetches the jdk-version-probe
# jar of the Compose plugin), the checks, and the platform jars of the others.
./gradlew --write-verification-metadata sha256 \
    clean compileKotlin checkHelpCoverage verifyFfmpegNatives \
    checkLicenceInventory -PwriteLicenceInventory=true \
    createReleaseDistributable packageDistributionForCurrentOS packagePortableArchives \
    --no-build-cache --no-configuration-cache --no-daemon
cp "$USED" "$KEPT.part"
mv "$KEPT.part" "$KEPT"
echo "Written: $KEPT. Read it (git diff $KEPT), then commit it."
