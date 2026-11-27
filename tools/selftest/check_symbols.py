#!/usr/bin/env python3
"""Cross-class call check without the Minecraft jars. javac's 'cannot find symbol' errors are mostly noise here (missing Minecraft
classes), but when the missing member is looked up on one of OUR classes that has no Minecraft supertype, it is a real bug (a method
or field that does not exist). Runs javac through attribution and flow (the default stops earlier). Usage: python3 tools/selftest/check_symbols.py   (needs a JDK with jdk.compiler)"""
import glob, os, re, subprocess, sys, tempfile

files = sorted(glob.glob("src/main/java/**/*.java", recursive=True))
project = {os.path.basename(f)[:-5] for f in files}
pure = set()
for f in files:
    s = open(f, encoding="utf-8").read()
    for m in re.finditer(r"\b(?:class|record|enum|interface)\s+(\w+)([^{;]*)", s):
        header = m.group(2)
        ext = re.findall(r"\b(?:extends|implements)\s+([^{]*)", header)
        names = re.findall(r"[A-Za-z_]\w*", " ".join(ext))
        names = [n for n in names if n not in ("extends", "implements")]
        if all(n in project or n in ("Comparable", "Serializable", "Runnable", "Record", "Enum") for n in names):
            pure.add(m.group(1))

out = subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-proc:none", "-XDshould-stop.ifError=FLOW", "-Xmaxerrs", "50000",
                      "-d", tempfile.mkdtemp()] + files, capture_output=True, text=True).stderr
bad = []
lines = out.splitlines()
for i, line in enumerate(lines):
    if "error: cannot find symbol" in line:
        window = lines[i + 1:i + 6]      # javac echoes the source line and a caret first
        symbol = next((w.strip() for w in window if w.strip().startswith("symbol:")), "")
        location = next((w.strip() for w in window if w.strip().startswith("location:")), "")
        m = re.search(r"(?:of type|class|interface|enum)\s+([\w.]+)", location)
        # Only missing METHODS and lowercase FIELDS are real bugs. A missing class or an uppercase name is just a Minecraft type we
        # do not have here, and would flood the output.
        real = re.match(r"symbol:\s+method\s", symbol) or re.match(r"symbol:\s+variable\s+[a-z]", symbol)
        if real and m and m.group(1).split(".")[-1] in pure:
            bad.append((line.split(": error")[0].replace("src/main/java/com/clonewars/streamend/", ""), symbol, location))
for i, line in enumerate(lines):
    m = re.search(r"error: (?:method|constructor) (\w+) in (?:class|record|enum|interface) (\w+) cannot be applied", line)
    if m and m.group(2) in pure:
        bad.append((line.split(": error")[0].replace("src/main/java/com/clonewars/streamend/", ""), "wrong arguments for " + m.group(1), "class " + m.group(2)))
    m = re.search(r"error: no suitable (?:method|constructor) found for (\w+)\(", line)
    if m:
        block = " ".join(lines[i + 1:i + 6])
        owners = set(re.findall(r"(?:method|constructor) (\w+)\.", block))
        if owners & pure:
            bad.append((line.split(": error")[0].replace("src/main/java/com/clonewars/streamend/", ""), "no suitable method " + m.group(1), ", ".join(sorted(owners & pure))))
for b in bad:
    print("MISSING MEMBER:", b[0], "|", b[1], "|", b[2])
print("symbol check:", ("FOUND %d" % len(bad)) if bad else "no missing members on project-only classes", "(%d plain classes checked)" % len(pure))
sys.exit(1 if bad else 0)
