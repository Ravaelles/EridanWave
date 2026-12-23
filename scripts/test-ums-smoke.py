#!/usr/bin/env python3
"""Acceptance test for ums-smoke.sh terminal behavior (owner order).

The smoke gate must pause for a keypress only on a real terminal:
- plain pipe/non-tty: exits immediately, never prompts (agent runs)
- real PTY: prompts "Press any key", waits, releases on a keypress
- PTY with UMS_SMOKE_NO_PAUSE=1: exits immediately, no prompt

Driving the unknown-arg path exercises pause_at_end and the arg
parser without launching any game. Run: python3 scripts/test-ums-smoke.py
"""
import os
import pty
import select
import subprocess
import sys
import time

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def run_pty(env_extra, send_key, timeout=10):
    master, slave = pty.openpty()
    env = dict(os.environ)
    for k in ("UMS_SMOKE_ONLY", "UMS_SMOKE_ATTEMPT", "UMS_SMOKE_OUTDIR", "UMS_SMOKE_NO_PAUSE"):
        env.pop(k, None)
    env.update(env_extra)
    p = subprocess.Popen(
        ["bash", "scripts/ums-smoke.sh", "--bogus"], cwd=REPO,
        stdin=slave, stdout=slave, stderr=slave, env=env, close_fds=True)
    os.close(slave)
    out = b""
    sent = False
    waiting = False
    deadline = time.time() + timeout
    while time.time() < deadline:
        if p.poll() is not None:
            try:
                while True:
                    r, _, _ = select.select([master], [], [], 0.2)
                    if not r:
                        break
                    chunk = os.read(master, 4096)
                    if not chunk:
                        break
                    out += chunk
            except OSError:
                pass
            break
        r, _, _ = select.select([master], [], [], 0.2)
        if r:
            try:
                out += os.read(master, 4096)
            except OSError:
                pass
        if send_key and not sent and b"Press any key" in out:
            # The pause must actually be waiting, not already exited:
            # a printed prompt nobody reads must not pass as a pause.
            waiting = p.poll() is None
            os.write(master, b"x")
            sent = True
    else:
        p.kill()
    rc = p.wait(timeout=5)
    os.close(master)
    return rc, out.decode(errors="replace"), sent, waiting


def main():
    failures = []

    # non-tty: immediate exit 2, no prompt, no hang
    r = subprocess.run(["bash", "scripts/ums-smoke.sh", "--bogus"], cwd=REPO,
                       stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=15)
    if r.returncode != 2 or "Press any key" in (r.stdout + r.stderr):
        failures.append(f"non-tty: rc={r.returncode} out={r.stdout + r.stderr!r}")

    # real PTY: prompts, waits for the key, then exits 2
    rc, out, sent, waiting = run_pty({}, send_key=True)
    if rc != 2 or not sent or not waiting or "Press any key" not in out:
        failures.append(f"pty pause: rc={rc} sent={sent} waiting={waiting} out={out!r}")

    # PTY + opt-out: immediate exit 2, no prompt
    rc, out, sent, waiting = run_pty({"UMS_SMOKE_NO_PAUSE": "1"}, send_key=False)
    if rc != 2 or "Press any key" in out:
        failures.append(f"pty opt-out: rc={rc} out={out!r}")

    if failures:
        print("FAIL:")
        for f in failures:
            print(" -", f)
        return 1
    print("ums-smoke terminal behavior OK (non-tty immediate, PTY waits for key, opt-out immediate)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
