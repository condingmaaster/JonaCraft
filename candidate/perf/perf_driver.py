#!/usr/bin/env python3
"""Drives a headless dedicated server (:candidate:runServer) through a scenario script and collects results.

Usage: perf_driver.py <worktree> <script.txt> <result.txt> [--untouched-config]

The server must be prepared in <worktree>/candidate/run (eula.txt, server.properties); see
docs/design/PERFORMANCE.md. The measuring hooks are off by default and only woven in at startup when asked for, so
before starting the driver sets diagnostics.hooks=true in candidate/run/config/jonacraft/core.properties (other
keys, such as profile, are kept). --untouched-config leaves that file alone (to check a default start).
Directives in the script:
  wait <s>              pause
  mark <label>          marker in the result file
  window <label> <s>    perf start, wait s, tick query, perf report (one measured window)
  genwait <timeout> [poll]  poll the perf report every <poll> s (default 5) until no new chunk was decorated for 15 s
Any other line is sent to the server console as a command.
"""
import re
import subprocess
import sys
import threading
import time
from pathlib import Path

worktree, script, result = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
untouched = "--untouched-config" in sys.argv[4:]


def enable_hooks(run):
    """Sets diagnostics.hooks=true in the server's core.properties, keeping every other line."""
    config = run / "config" / "jonacraft" / "core.properties"
    lines = config.read_text().splitlines() if config.is_file() else []
    lines = [l for l in lines if not l.strip().startswith("diagnostics.hooks")]
    lines.append("diagnostics.hooks=true")
    config.parent.mkdir(parents=True, exist_ok=True)
    config.write_text("\n".join(lines) + "\n")


if not untouched:
    enable_hooks(worktree / "candidate" / "run")
log_lines = []
lock = threading.Lock()
done = threading.Event()

proc = subprocess.Popen(["./gradlew", "--no-daemon", ":candidate:runServer"], cwd=worktree,
                        stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, bufsize=1)
(result.parent / (result.stem + ".pid")).write_text(str(proc.pid))


def reader():
    for line in proc.stdout:
        with lock:
            log_lines.append(line.rstrip("\n"))
        if "Done (" in line:
            done.set()


threading.Thread(target=reader, daemon=True).start()
out = open(result, "w")


def note(text):
    out.write(text + "\n")
    out.flush()


def send(cmd):
    try:
        proc.stdin.write(cmd + "\n")
        proc.stdin.flush()
    except (BrokenPipeError, ValueError):
        # Server already gone: keep going so the log is still written below.
        note("send failed (server gone): " + cmd)


def capture_since(n):
    with lock:
        return log_lines[n:]


if not done.wait(900):
    note("server did not start")
    proc.kill()
    sys.exit(1)
note("server started")
time.sleep(5)

for raw in script.read_text().splitlines():
    line = raw.strip()
    if not line:
        continue
    word, _, rest = line.partition(" ")
    if word == "wait":
        time.sleep(float(rest))
    elif word == "mark":
        note(f"=== {rest} @ {time.strftime('%H:%M:%S')}")
    elif word == "window":
        label, seconds = rest.rsplit(" ", 1)
        with lock:
            start = len(log_lines)
        send("jonacraft perf start")
        time.sleep(float(seconds))
        send("tick query")
        send("jonacraft perf report")
        time.sleep(3)
        note(f"--- window {label}")
        for l in capture_since(start):
            if "perf" in l or "tick" in l.lower() or "P50" in l or "Percentile" in l:
                note(l)
    elif word == "genwait":
        parts = rest.split()
        deadline = time.time() + float(parts[0])
        poll = float(parts[1]) if len(parts) > 1 else 5.0
        last, stable_since = -1, time.time()
        t0 = time.time()
        while time.time() < deadline:
            with lock:
                start = len(log_lines)
            send("jonacraft perf report")
            time.sleep(poll)
            count = last
            for l in capture_since(start):
                m = re.search(r"worldgen decorate: chunks=(\d+)", l)
                if m:
                    count = int(m.group(1))
            if count != last:
                last, stable_since = count, time.time()
            elif last > 0 and time.time() - stable_since >= 15:
                break
        note(f"genwait: decorated={last} wall={stable_since - t0:.1f}s (until last new chunk, {poll:g} s polling)")
    else:
        with lock:
            start = len(log_lines)
        send(line)
        time.sleep(0.05)
        if line.startswith(("jonacraft perf", "tick query")):
            # A digest walks every block of up to 256 chunks on the server thread: allow it some seconds.
            time.sleep(20 if "digest" in line else 4)
            for l in capture_since(start):
                if "perf" in l or "tick" in l.lower() or "P50" in l or "digest" in l:
                    note(l)

try:
    proc.wait(timeout=120)
except subprocess.TimeoutExpired:
    # Note: this pid is the Gradle wrapper; the forked game JVM may survive it. Check for it by hand and stop
    # it by its own pid before the next run (port 25631, world lock).
    note("server did not stop in time; killing wrapper pid " + str(proc.pid) + " - check for a leftover game JVM")
    proc.kill()
with lock:
    errors = [l for l in log_lines if "ERROR" in l or "Exception" in l]
note(f"error/exception lines: {len(errors)}")
for l in errors[:40]:
    note("  " + l)
(result.parent / (result.stem + ".log")).write_text("\n".join(log_lines) + "\n")
out.close()
