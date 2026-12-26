# Security

## Read this first

**The WFAS v3 encryption is experimental and must be treated as NOT SECURE.** WFAS v3 encrypts the pairing and the audio, but the protocol and its code are new and have not been reviewed by any independent expert, and they were written by a student, not a cryptographer. Assume that someone on the same network could listen to your audio or tamper with it; the same goes for the optional encryption of WFAS v2. Always prefer the USB cable, or a home or office network you trust, and do not use the app on public or shared networks. The window shows this notice after the welcome screen and the changelog, on a first install and on an update, and starts only once it is accepted (it can be read again in the settings); the command line asks for it in the terminal the first time WFAS v3 is needed, and WFAS v3 does not start before.

The software is provided under the EUPL 1.2, **"AS IS"** and without any warranty; to the extent permitted by law, the author is not liable for any damage or problem arising from its use.

The optional WFAS encryption feature is intended at most as a lightweight privacy and traffic-protection layer for trusted local networks (LAN/P2P).

It is **not intended to provide protection against high-threat attackers, hostile networks, or security-critical environments**, and it should not be relied upon as a substitute for a dedicated secure transport or other security mechanisms where stronger guarantees are required.

Users and integrators are responsible for evaluating whether WFAS's security properties and their network environment are appropriate for their intended use.

The WFAS protocol and its reference implementations are provided under the terms of their respective open-source licenses. No additional security guarantees are implied beyond those explicitly documented by the protocol and implementation.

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
  (`BUILDING.md`, "Releasing"), after the project's own checks have passed. The
  release carries `SHA256SUMS` and a build provenance attestation; once it is
  published, its files are downloaded and checked again.

## Known limits

- The packages are not signed yet: Windows SmartScreen and macOS Gatekeeper
  may warn. Check a download against `SHA256SUMS` of its release, or with
  `gh attestation verify FILE --repo marcomorosi06/WiFiAudioStreaming-Desktop`.
