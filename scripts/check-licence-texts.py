#!/usr/bin/env python3
"""
Checks the licence texts the desktop app ships (src/main/resources/licenses/)
against their record (licenses/SOURCES.txt) and against the notices that name
them (src/main/resources/third_party_licenses.txt). Run by
.github/workflows/release.yml before every build; run it by hand any time.

Offline, it checks that:
  - every file in licenses/ has an entry in SOURCES.txt, and every entry a file;
  - every file is byte for byte the one recorded (its SHA-256);
  - every licenses/<path> that third_party_licenses.txt names exists (a folder
    must hold at least one file).

With --online it also reads, for every entry copied from a GitHub repository
at a pinned commit, the upstream file at that commit: it must be the one
recorded. With --drift too, it says which of those files have changed upstream
since (at HEAD): a note, not a failure, since the app ships the pinned
versions; useful when a component is updated.

Exit status 0 when everything agrees, 1 otherwise. Not legal advice.
"""

import argparse
import hashlib
import os
import re
import sys
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src", "main", "resources")
LICENSES = os.path.join(RES, "licenses")
SOURCES = os.path.join(LICENSES, "SOURCES.txt")
NOTICES = os.path.join(RES, "third_party_licenses.txt")

problems = []
notes = []


def problem(message):
    problems.append(message)
    print("FAIL  " + message)


def ok(message):
    print("ok    " + message)


def note(message):
    notes.append(message)
    print("note  " + message)


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def records():
    """SOURCES.txt: {file: {"sha256": ..., "origins": [line, ...]}}."""
    out = {}
    current = None
    with open(SOURCES, encoding="utf-8") as f:
        for raw_line in f:
            line = raw_line.rstrip("\n")
            if not line.strip():
                current = None
                continue
            if not line.startswith(" "):
                # A file name starts an entry; the header lines have no indented body.
                current = {"sha256": None, "origins": []}
                out[line.strip()] = current
                continue
            if current is None:
                continue
            body = line.strip()
            m = re.fullmatch(r"sha256 ([0-9a-f]{64})", body)
            if m:
                current["sha256"] = m.group(1)
            else:
                current["origins"].append(body)
    # Header paragraphs parse as entries without a SHA-256: drop them.
    return {k: v for k, v in out.items() if v["sha256"]}


def shipped_files():
    files = []
    for folder, _, names in os.walk(LICENSES):
        for name in names:
            rel = os.path.relpath(os.path.join(folder, name), LICENSES).replace(os.sep, "/")
            if rel != "SOURCES.txt":
                files.append(rel)
    return sorted(files)


def github_origins(origins):
    """(repository, commit, path) for each origin of the form
    'https://github.com/OWNER/REPO  [ref]  commit SHA  path' (an
    'identical to:' line included). Extracts ('licence header only') are
    skipped: they are not whole files upstream."""
    out = []
    for o in origins:
        o = o.removeprefix("identical to:").strip()
        if "licence header only" in o:
            continue
        m = re.match(r"(https://github\.com/[^\s]+)\s+(?:\S+\s+)?commit ([0-9a-f]{40})\s+(\S+)$", o)
        if m:
            out.append((m.group(1), m.group(2), m.group(3)))
    return out


def raw(repository, ref, path):
    url = repository.replace("https://github.com/", "https://raw.githubusercontent.com/") + "/%s/%s" % (ref, path)
    request = urllib.request.Request(url, headers={"User-Agent": "wfas-desktop-licence-texts"})
    with urllib.request.urlopen(request, timeout=60) as response:
        return response.read()


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--online", action="store_true", help="also compare with the upstream files")
    parser.add_argument("--drift", action="store_true", help="with --online: note the files changed upstream since")
    args = parser.parse_args()

    rec = records()
    files = shipped_files()
    before = len(problems)

    for f in files:
        if f not in rec:
            problem("licenses/%s is not recorded in licenses/SOURCES.txt" % f)
            continue
        with open(os.path.join(LICENSES, f), "rb") as fh:
            got = sha256(fh.read())
        if got != rec[f]["sha256"]:
            problem("licenses/%s is not the file SOURCES.txt records (SHA-256 %s)" % (f, got))
    for f in rec:
        if f not in files:
            problem("licenses/SOURCES.txt records %s, which is missing" % f)
    if len(problems) == before:
        ok("%d licence texts, each as recorded in SOURCES.txt" % len(files))

    with open(NOTICES, encoding="utf-8") as fh:
        notices = fh.read()
    named = sorted(set(re.findall(r"licenses/([A-Za-z0-9._/+-]+)", notices)))
    missing = 0
    for n in named:
        n = n.rstrip(".,;)")
        path = os.path.join(LICENSES, n)
        if n.endswith("/") or os.path.isdir(path):
            if not os.path.isdir(path) or not os.listdir(path):
                problem("third_party_licenses.txt names licenses/%s, which is missing or empty" % n)
                missing += 1
        elif not os.path.isfile(path):
            problem("third_party_licenses.txt names licenses/%s, which is missing" % n)
            missing += 1
    if not missing:
        ok("every licence text third_party_licenses.txt names is in the app (%d)" % len(named))

    if args.online:
        checked = 0
        for f, r in sorted(rec.items()):
            for repository, commit, path in github_origins(r["origins"]):
                try:
                    pinned = sha256(raw(repository, commit, path))
                except Exception as error:  # noqa: BLE001 - any failure is reported
                    problem("%s: cannot read %s at %s: %s" % (f, path, commit[:12], error))
                    continue
                checked += 1
                if pinned != r["sha256"]:
                    problem("%s: %s at commit %s is not the file recorded" % (f, path, commit[:12]))
                    continue
                if not args.drift:
                    continue
                try:
                    today = sha256(raw(repository, "HEAD", path))
                except Exception:  # noqa: BLE001 - a moved or renamed file is only a note
                    note("%s: %s is no longer at that path upstream" % (f, path))
                    continue
                if today != pinned:
                    note("%s: %s has changed upstream since commit %s" % (f, path, commit[:12]))
        ok("%d upstream files read at their pinned commits" % checked)

    if problems:
        print("\n%d problem(s)." % len(problems))
        sys.exit(1)
    print("\nEvery licence text agrees%s." % (" (%d note(s))" % len(notes) if notes else ""))


if __name__ == "__main__":
    main()
