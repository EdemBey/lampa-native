#!/usr/bin/env python3
"""The legacy APK (minSdk 23) may call no java.* method newer than Android 6 that d8 left in place.

d8 rewrites most of them onto desugar_jdk_libs (classes2.dex) but not all: CompletableFuture, for one, it leaves
as it is, and Android 6 then fails on it only when the call runs. Lint can't tell which, so this reads the dex.
Usage: legacy-api.py <dexdump> <api-versions.xml> <classes.dex> <classes2.dex>. app/build.sh LEGACY=1 runs it.
"""
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

MIN = 23
# Their own code picks a platform class by Android version: those calls never run on 6.
GUARDED = ("Lokhttp3/internal/platform/", "Lorg/chromium/")
# d8's stand-in for ExecutorService.close() (Java 19) asks ForkJoinPool.commonPool(); allowed while only a GUARDED class
# (Chromium's ChromeThreadPoolExecutor) calls it, checked below. d8 names the class it lands in by what else it merges
# there (…ExternalSyntheticBackport0, …ExternalSyntheticRecord0): any synthetic class.
CLOSE = re.compile(r"(L[^;]+\$\$ExternalSynthetic[A-Za-z]+\d+);\.m:\(Ljava/util/concurrent/ExecutorService;\)V")

dexdump, versions, app, lib = sys.argv[1:]
since = {}
supers = {}
for c in ET.parse(versions).getroot().iter("class"):
    cs = int(c.get("since", "1"))
    since[c.get("name")] = (cs, {m.get("name"): int(m.get("since", cs)) for m in c.iter("method")})
    supers[c.get("name")] = [e.get("name") for e in c if e.tag in ("extends", "implements")]


def method_since(c, m, seen=()):
    """A method's API level, looked up through its class's parents (String.codePoints is CharSequence's, API 24)."""
    if c in since and m in since[c][1]:
        return since[c][1][m]
    for p in supers.get(c, []):
        if p not in seen:
            s = method_since(p, m, seen + (c,))
            if s is not None:
                return s
    return None


own = set(re.findall(r"Class descriptor\s+: 'L([^;]+);'", subprocess.run([dexdump, lib], capture_output=True, text=True, errors="replace").stdout))
bad = set()
cls = ""
dump = subprocess.run([dexdump, "-d", app], capture_output=True, text=True, errors="replace").stdout.splitlines()
closers = set()
for line in dump:
    m = re.search(r"Class descriptor\s+: '([^']+)'", line)
    if m:
        cls = m.group(1)
    elif CLOSE.search(line) and not cls.startswith(GUARDED):
        closers.add(cls)
for line in dump:
    m = re.search(r"Class descriptor\s+: '([^']+)'", line)
    if m:
        cls = m.group(1)
        continue
    if cls.startswith(GUARDED) or "$$ExternalSynthetic" in cls and not closers and "ForkJoinPool;.commonPool" in line:
        continue
    for c, name, sig in re.findall(r"L((?:java|javax)/[^;]+);\.([^:]+):(\([^ ]*)", line):
        if c in own or c not in since:
            continue
        s = method_since(c, name + sig) or since[c][0]
        if s > MIN:
            bad.add(f"{cls} calls {c}.{name}{sig} (API {s})")
if bad:
    print("The legacy APK calls Java APIs Android 6 lacks and desugar_jdk_libs doesn't add:", *sorted(bad), sep="\n  ")
    sys.exit(1)
