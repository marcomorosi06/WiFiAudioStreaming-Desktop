# Security

## Reporting a vulnerability

Please report it privately, by email to **marcomorosi.dev@gmail.com**, with a
subject that starts with `[SECURITY ISSUE]`. Say what you found, how to see it
happen, and the version of the app. Please do not open a public issue for it.

WiFi Audio Streaming is made by one person in spare time: you will get an
answer as soon as possible. Once a fix is released, it is named in the
release notes, with your name if you wish.

## Supported versions

Only the latest release gets fixes.

## What the app does, in short

- **WFAS v3** (the default protocol) works only between devices paired once
  with a code, a QR or a PIN, and always encrypts audio, microphone and
  control (`WFAS_PROTOCOL.md`, `PRIVACY_POLICY.md`).
- **WFAS v2** (legacy), **RTP, HTTP, DLNA and Snapcast** are open protocols:
  their clients are not authenticated, and their audio travels in the clear.
  Turn them on only on a network you trust.
- **Internet**: only the update check (to `api.github.com`, can be turned
  off), and links you open. The update check built into the tray library
  (dorkbox) is switched off. Details: `PRIVACY_POLICY.md`, section 3.

## How the releases are made

- Every input is checked: the WFAS v3 module against its `MANIFEST.sha256`;
  licence texts against `scripts/licence-copies.lock`; the FFmpeg jars against
  `scripts/ffmpeg-natives.lock`; the FFmpeg sources against
  `scripts/ffmpeg-sources.lock`; Gradle's downloads against
  `scripts/gradle-verification-metadata.xml`. GitHub Actions are pinned by
  commit.
- Every package is built twice, independently, and the two builds must agree
  (`BUILDING.md`, "Releasing"). The release carries `SHA256SUMS` and a build
  provenance attestation.

## Known limits

- The packages are not signed yet: Windows SmartScreen and macOS Gatekeeper
  may warn. Check a download against `SHA256SUMS` of its release, or with
  `gh attestation verify FILE --repo marcomorosi06/WiFiAudioStreaming-Desktop`.
