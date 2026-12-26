#!/usr/bin/env python3
"""
Checks the licence texts WiFi Audio Streaming carries (src/main/resources/licenses):

  - every copy of an upstream text is byte for byte the file that
    scripts/licence-copies.lock pins (line endings made LF);
  - the program's own licence is LICENSE.md, and the WFAS v3 texts are the
    module's (src/main/native/wfas3/core/LICENSE and NOTICE);
  - every file of the folder is listed in files.txt (the list the app reads)
    and named in README.txt (by its path, or by the path of its folder), and
    files.txt lists nothing that is not there;
  - no line of the lock is still to be pinned ("-").

Run, online, by .github/workflows/release.yml for every v* tag; the build runs
the offline part as the Gradle task verifyLicenceCopies. Run it by hand any time.

  --online           also read each upstream file at the pinned commit (it must
                     be the pinned one) and, for git repositories, today: a
                     change there is a note, not a failure (the program ships
                     the pinned version); read it when the component is updated.
  --fetch NAME --commit COMMIT [--file FILE]
                     make the copy of the line NAME (the one for FILE, when NAME
                     has several) from its upstream file at COMMIT, and print
                     the line to put in the lock.

Where a text comes from (the "repository" field of the lock):
  https://github.com/...git, https://...googlesource.com/...
                     a git repository; "commit" is the commit. An upstream file
                     written FILE#Lstart-Lend is an excerpt: those lines only.
  maven:GROUP:ARTIFACT
                     the jar on Maven Central; "commit" is the version and the
                     file is the path inside the jar.
  tarball:URL        a release archive; "commit" is the SHA-256 of the archive
                     (checked before anything is read from it), and the file is
                     the path inside it, "*/" standing for its top folder.

Texts are compared with their line endings made LF (CRLF and CR become LF):
the same licence with Windows line endings is the same licence, and git may
change them on the way.

Exit status 0 when everything agrees, 1 otherwise. Not legal advice.
"""

import argparse
import base64
import fnmatch
import hashlib
import io
import os
import sys
import tarfile
import urllib.request
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LOCK = os.path.join(ROOT, "scripts", "licence-copies.lock")
FOLDER = os.path.join(ROOT, "src", "main", "resources", "licenses")
README = os.path.join(FOLDER, "README.txt")
FILES = os.path.join(FOLDER, "files.txt")
MAVEN = "https://repo.maven.apache.org/maven2"

# Files of the folder that are not upstream copies: (copy, the file it must equal).
OWN = {
    "wifi-audio-streaming/LICENSE.txt": "LICENSE.md",
    "wfas3/LICENSE": "src/main/native/wfas3/core/LICENSE",
    "wfas3/NOTICE": "src/main/native/wfas3/core/NOTICE",
}
# Written for this program, checked only for being listed.
WRITTEN = {"README.txt", "files.txt", "wifi-audio-streaming/NOTICE.txt"}

problems = []
notes = []


def problem(message):
    problems.append(message)
    print("FAIL  " + message)


def note(message):
    notes.append(message)
    print("note  " + message)


def ok(message):
    print("ok    " + message)


def lf(data):
    return data.replace(b"\r\n", b"\n").replace(b"\r", b"\n")


def text_sha256(data):
    """SHA-256 of a text with its line endings made LF."""
    return hashlib.sha256(lf(data)).hexdigest()


def entries():
    out = []
    with open(LOCK, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            fields = line.split()
            if len(fields) != 6:
                problem("scripts/licence-copies.lock: a line needs 6 fields: %s" % line)
                continue
            out.append(dict(zip(("name", "repository", "commit", "file", "sha256", "copy"), fields)))
    return out


# SourceForge at times answers the build servers with 403. The same archives, byte
# for byte, are in the Ubuntu package archive, which keeps every version. A
# mirror cannot change anything: the archive must have the SHA-256 in the lock.
LAUNCHPAD = "https://launchpad.net/ubuntu/+archive/primary/+sourcefiles"
MIRRORS = {
    "https://sourceforge.net/projects/opencore-amr/files/opencore-amr/opencore-amr-0.1.6.tar.gz/download":
        LAUNCHPAD + "/opencore-amr/0.1.6-1build1/opencore-amr_0.1.6.orig.tar.gz",
}


def download_archive(url, sha256):
    """The archive at url, or at its mirror, only if its SHA-256 is the given one."""
    failures = []
    for place in [url] + ([MIRRORS[url]] if url in MIRRORS else []):
        try:
            data = download(place)
        except Exception as error:  # noqa: BLE001 - the next place is tried
            failures.append("%s: %s" % (place, error))
            continue
        got = hashlib.sha256(data).hexdigest()
        if got == sha256:
            return data
        failures.append("%s: the archive has SHA-256 %s, not %s" % (place, got, sha256))
    raise ValueError("; ".join(failures))


def download(url):
    request = urllib.request.Request(url, headers={"User-Agent": "wifi-audio-streaming-licence-copies"})
    with urllib.request.urlopen(request, timeout=120) as response:
        return response.read()


def raw(repository, ref, path):
    """The upstream file: from a git repository at ref, from a Maven jar of
    version ref, or from a release archive whose SHA-256 is ref."""
    lines = None
    if "#L" in path:
        path, span = path.split("#L", 1)
        start, end = span.split("-L")
        lines = (int(start), int(end))
    if repository.startswith("https://github.com/"):
        base = repository[: -len(".git")] if repository.endswith(".git") else repository
        data = download(base.replace("https://github.com/", "https://raw.githubusercontent.com/") + "/%s/%s" % (ref, path))
    elif ".googlesource.com/" in repository:
        data = base64.b64decode(download(repository.rstrip("/") + "/+/%s/%s?format=TEXT" % (ref, path)))
    elif repository.startswith("maven:"):
        group, artifact = repository[len("maven:"):].split(":")
        url = "%s/%s/%s/%s/%s-%s.jar" % (MAVEN, group.replace(".", "/"), artifact, ref, artifact, ref)
        with zipfile.ZipFile(io.BytesIO(download(url))) as jar:
            data = jar.read(path)
    elif repository.startswith("tarball:"):
        archive = download_archive(repository[len("tarball:"):], ref)
        data = None
        with tarfile.open(fileobj=io.BytesIO(archive)) as tar:
            for member in tar.getmembers():
                if member.isfile() and fnmatch.fnmatchcase(member.name, path) and member.name.count("/") == path.count("/"):
                    data = tar.extractfile(member).read()
                    break
        if data is None:
            raise ValueError("%s is not in the archive" % path)
    else:
        raise ValueError("no way to read files from %s" % repository)
    if lines:
        data = b"\n".join(lf(data).split(b"\n")[lines[0] - 1:lines[1]]) + b"\n"
    return data


def listed_files():
    with open(FILES, encoding="utf-8") as f:
        return [l.strip() for l in f if l.strip() and not l.startswith("#")]


def named_in(rel, readme):
    """A file is named by its path or by the path of a folder that holds it."""
    if rel in readme:
        return True
    parts = rel.split("/")[:-1]
    return any("/".join(parts[:i]) + "/" in readme for i in range(1, len(parts) + 1))


def fetch(args):
    for e in entries():
        if e["name"] != args.fetch or (args.file and e["file"] != args.file):
            continue
        data = raw(e["repository"], args.commit, e["file"])
        path = os.path.join(ROOT, e["copy"])
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "wb") as f:
            f.write(data)
        print("wrote %s; the line for the lock:" % e["copy"])
        print(" ".join((e["name"], e["repository"], args.commit, e["file"], text_sha256(data), e["copy"])))
        if not args.file:
            return
    print("done (no further line named %s)" % args.fetch)


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--online", action="store_true")
    parser.add_argument("--fetch")
    parser.add_argument("--commit")
    parser.add_argument("--file")
    args = parser.parse_args()
    if args.fetch:
        if not args.commit:
            parser.error("--fetch needs --commit")
        fetch(args)
        return

    with open(README, encoding="utf-8") as f:
        readme = f.read()
    listed = listed_files()
    on_disk = []
    for base, _, names in os.walk(FOLDER):
        for n in names:
            on_disk.append(os.path.relpath(os.path.join(base, n), FOLDER).replace(os.sep, "/"))
    for rel in sorted(set(on_disk) - set(listed)):
        problem("licenses/%s is not in licenses/files.txt" % rel)
    for rel in sorted(set(listed) - set(on_disk)):
        problem("licenses/files.txt lists %s, which is not there" % rel)
    for rel in sorted(on_disk):
        if rel not in ("README.txt", "files.txt") and not named_in(rel, readme):
            problem("licenses/%s is not named in licenses/README.txt" % rel)

    locked = set()
    for e in entries():
        rel = e["copy"].split("resources/licenses/", 1)[-1]
        locked.add(rel)
        if e["commit"] == "-" or e["sha256"] == "-":
            problem("%s: not pinned yet (scripts/check-licence-copies.py --fetch %s --commit COMMIT)" % (e["name"], e["name"]))
            continue
        path = os.path.join(ROOT, e["copy"])
        if not os.path.isfile(path):
            problem("%s: %s is missing" % (e["name"], e["copy"]))
            continue
        with open(path, "rb") as f:
            got = text_sha256(f.read())
        if got != e["sha256"]:
            problem("%s: %s is not the upstream %s the lock pins" % (e["name"], rel, e["file"]))
        else:
            ok("%s: %s as upstream" % (e["name"], rel))
        if args.online:
            refs = [(e["commit"], True)]
            if not e["repository"].startswith(("maven:", "tarball:")):
                refs.append(("HEAD", False))
            for ref, strict in refs:
                try:
                    digest = text_sha256(raw(e["repository"], ref, e["file"]))
                except Exception as error:  # noqa: BLE001 - any failure is reported
                    (problem if strict else note)("%s: cannot read %s at %s: %s" % (e["name"], e["file"], ref[:12], error))
                    continue
                if digest == e["sha256"]:
                    ok("%s: %s at %s is the one pinned" % (e["name"], e["file"], ref[:12]))
                elif strict:
                    problem("%s: %s at the pinned %s is not the one pinned" % (e["name"], e["file"], ref[:12]))
                else:
                    # The program ships the pinned version: a newer text is
                    # only a note, to read when that component is updated.
                    note("%s: %s has changed upstream since the pinned commit (the pinned one is shipped)" % (e["name"], e["file"]))

    for rel, original in OWN.items():
        a = os.path.join(FOLDER, rel)
        b = os.path.join(ROOT, original)
        if not (os.path.isfile(a) and os.path.isfile(b)):
            problem("licenses/%s or %s is missing" % (rel, original))
            continue
        with open(a, "rb") as fa, open(b, "rb") as fb:
            if lf(fa.read()) != lf(fb.read()):
                problem("licenses/%s is not %s" % (rel, original))
            else:
                ok("licenses/%s is %s" % (rel, original))

    for rel in sorted(on_disk):
        if rel not in locked and rel not in OWN and rel not in WRITTEN:
            problem("licenses/%s is neither pinned in the lock nor one of the program's own files" % rel)

    if problems:
        print("\n%d problem(s)." % len(problems))
        sys.exit(1)
    print("\nEvery licence text agrees.")


if __name__ == "__main__":
    main()
