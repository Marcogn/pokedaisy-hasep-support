#!/usr/bin/env python3
"""Fail if a RAM dump captured from a game (test-fixtures/README.md) is tracked by git."""
import re
import subprocess
import sys

DUMP = re.compile(r"(^|/)(mainram|ewram|iwram|wram|wramx|sram|hram)\.bin$")
ROOTS = ("test-fixtures/resources/fixtures/", "app/src/test/resources/fixtures/")

files = subprocess.run(["git", "ls-files", "-z"], capture_output=True, text=True, check=True).stdout.split("\0")
# The Hasep fork (docs/HASEP_FORK.md): its own dumps of Hasep (the fork's hack, new games and debug-menu battles), which
# HasepTest reads, stay tracked in a folder of their own.
FORK_HASEP = "test-fixtures/hasep/fixtures/"
bad = [f for f in files if f and not f.startswith(FORK_HASEP) and (f.startswith(ROOTS) or (DUMP.search(f) and "fixtures/" in f))]
if bad:
    print("Game RAM dumps must not be committed (test-fixtures/README.md):")
    print("\n".join("  " + f for f in bad[:20]))
    sys.exit(1)
