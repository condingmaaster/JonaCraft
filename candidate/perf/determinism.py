#!/usr/bin/env python3
"""Two fresh Highlands worlds of one seed, generated and compared block by block: one command.

Usage: determinism.py <worktree> <outdir> [--structures true|false] [--port 25681] [--seed 12345]

For each of two runs: writes <worktree>/candidate/run/server.properties (Highlands, the seed, the port,
max-tick-time=-1, generate-structures as given, default true) and eula.txt, deletes only
<worktree>/candidate/run/world, runs perf_driver.py with the determinism script of scenarios.py (the 256-chunk
reference region, perf digest, /jonacraft_terra blockdump, crystals, streams and streamcheck of region A) and
copies the dump and the server log to <outdir>/run1 and run2. Then blockdiff.py compares them and prints the
differing chunks and blocks, with "mod blocks differing: N" (jonacraft_* states) apart from vanilla blocks.
The run directory is git-ignored; delete it yourself afterwards.
"""
import re
import shutil
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent


def option(args, name, default):
    if name in args:
        i = args.index(name)
        return args[i + 1]
    return default


def prepare(run, port, seed, structures):
    run.mkdir(parents=True, exist_ok=True)
    (run / "eula.txt").write_text("eula=true\n")
    props = {
        "server-port": port, "max-tick-time": "-1", "online-mode": "false", "level-seed": seed,
        "level-type": "jonacraft_terra\\:highlands", "generate-structures": structures,
        "view-distance": "8", "simulation-distance": "8", "spawn-animals": "true", "motd": "determinism",
    }
    (run / "server.properties").write_text("".join(f"{k}={v}\n" for k, v in props.items()))
    world = run / "world"
    if world.exists():
        shutil.rmtree(world)


def summary(log):
    keep = re.compile(r"blockdump:|crystals:|streams:|streams summary|streams cost|streams profile|streamcheck|"
                      r"perf digest:|ERROR|Exception")
    lines = log.read_text(errors="replace").splitlines()
    # The perf report repeats the decorate line every few seconds; only the last one is the final figure.
    decorate = [l for l in lines if "worldgen decorate" in l]
    return [l for l in lines if keep.search(l)] + decorate[-1:]


def main():
    args = sys.argv[1:]
    worktree, out = Path(args[0]).resolve(), Path(args[1]).resolve()
    structures = option(args, "--structures", "true")
    port = option(args, "--port", "25681")
    seed = option(args, "--seed", "12345")
    run = worktree / "candidate" / "run"
    out.mkdir(parents=True, exist_ok=True)
    subprocess.run([sys.executable, str(HERE / "scenarios.py"), str(out)], check=True)
    failed = []
    for n in (1, 2):
        target = out / f"run{n}"
        target.mkdir(exist_ok=True)
        names = ("blockdump.bin.gz", "blockdump-palette.txt")
        for name in names:
            # Never compare a dump left over from an earlier call.
            (target / name).unlink(missing_ok=True)
        prepare(run, port, seed, structures)
        code = subprocess.run([sys.executable, str(HERE / "perf_driver.py"), str(worktree),
                               str(out / "determinism.txt"), str(target / "result.txt")], check=False).returncode
        dump = run / "world" / "jonacraft"
        for name in names:
            if (dump / name).is_file():
                shutil.copy2(dump / name, target / name)
        missing = [name for name in names if not (target / name).is_file()]
        if code != 0 or missing:
            failed.append(f"run {n}: driver exit code {code}, missing {', '.join(missing) or 'nothing'}")
        log = target / "result.log"
        lines = summary(log) if log.is_file() else ["(no server log)"]
        (target / "summary.txt").write_text("\n".join(lines) + "\n")
        print(f"--- run {n} (generate-structures={structures})")
        for line in lines:
            print("  " + line[-400:])
    if failed:
        print("--- comparison skipped, a run failed:")
        for line in failed:
            print("  " + line)
        sys.exit(1)
    print("--- comparison")
    subprocess.run([sys.executable, str(HERE / "blockdiff.py"), str(out / "run1"), str(out / "run2"),
                    "--detail", str(out / "blockdiff-detail.txt")], check=False)


if __name__ == "__main__":
    main()
