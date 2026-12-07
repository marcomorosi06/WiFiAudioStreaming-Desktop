#!/usr/bin/env python3
"""
Prints the manifest of a folder: one line per file, "sha256  path", sorted by
path (and "link -> target" for a symbolic link). Two builds of the same tag
must give the same manifest: .github/workflows/release.yml compares the
manifests of the program as built twice, on each system, and of what each
installer installs (the .deb and the .rpm unpacked, the .dmg mounted).

Usage: scripts/tree-manifest.py FOLDER
"""
import hashlib
import os
import sys


def main():
    if len(sys.argv) != 2 or not os.path.isdir(sys.argv[1]):
        sys.exit("usage: tree-manifest.py FOLDER")
    root = sys.argv[1]
    lines = []
    for base, dirs, files in os.walk(root, followlinks=False):
        dirs.sort()
        for name in files + [d for d in dirs if os.path.islink(os.path.join(base, d))]:
            path = os.path.join(base, name)
            rel = os.path.relpath(path, root).replace(os.sep, "/")
            if os.path.islink(path):
                lines.append("link  %s -> %s" % (rel, os.readlink(path)))
                continue
            digest = hashlib.sha256()
            with open(path, "rb") as f:
                for chunk in iter(lambda: f.read(1 << 20), b""):
                    digest.update(chunk)
            lines.append("%s  %s" % (digest.hexdigest(), rel))
    for line in sorted(lines, key=lambda l: l.split("  ", 1)[1]):
        print(line)


if __name__ == "__main__":
    main()
