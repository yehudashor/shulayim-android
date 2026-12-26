#!/usr/bin/env python3
"""הפעלת אמולטור ובקר בדיקות באותו מרחב תהליכים ורשת."""
from __future__ import annotations

import argparse
import fcntl
import importlib.util
import json
import os
from pathlib import Path
import signal
import select
import subprocess
import sys
import time


def emit(value):
    print(json.dumps(value, ensure_ascii=False), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--timeout", type=int, default=600)
    options = parser.parse_args()
    script_dir = Path(__file__).resolve().parent
    task_root = script_dir.parent.parent
    build_root = task_root / "תשתית_בנייה"
    avd_root = build_root / "avd" / "Shulayim_API35.avd"
    output_root = script_dir / "ראיות_אתחול"
    output_root.mkdir(parents=True, exist_ok=True)

    # A killed isolated executor can leave a PID lock whose numeric PID is reused
    # in the next executor. Only remove locks in our newly created AVD after
    # confirming that no process holds a kernel lock on either file.
    lock_handles = []
    try:
        for lock_path in avd_root.glob("*.lock"):
            if not lock_path.is_file():
                raise RuntimeError(f"Unexpected lock directory: {lock_path.name}")
            handle = lock_path.open("r+b")
            lock_handles.append((lock_path, handle))
            fcntl.lockf(handle, fcntl.LOCK_EX | fcntl.LOCK_NB)
            fcntl.flock(handle, fcntl.LOCK_EX | fcntl.LOCK_NB)
        for lock_path, _ in lock_handles:
            lock_path.unlink()
    finally:
        for _, handle in lock_handles:
            handle.close()

    module_spec = importlib.util.spec_from_file_location("emulator_controller", script_dir / "בקר_אמולטור.py")
    controller = importlib.util.module_from_spec(module_spec)
    module_spec.loader.exec_module(controller)
    device = controller.Emulator(str(build_root / "sdk/platform-tools/adb"), "emulator-5582")
    emulator = subprocess.Popen(["bash", str(script_dir / "הפעלת_אמולטור.sh")], stdin=subprocess.DEVNULL, start_new_session=True)
    started = time.monotonic()
    emit({"event": "starting", "pid": emulator.pid, "serial": device.serial})
    try:
        previous_report = -30
        while time.monotonic() - started < options.timeout:
            if emulator.poll() is not None:
                raise RuntimeError(f"Emulator exited: {emulator.returncode}")
            try:
                boot = device.command("shell", "getprop", "sys.boot_completed", timeout=8)
            except (RuntimeError, subprocess.TimeoutExpired) as error:
                boot = str(error)
            elapsed = int(time.monotonic() - started)
            if boot == "1":
                verified = device.verify()
                verified["observed_after_seconds"] = elapsed
                (output_root / "אימות_אתחול.json").write_text(json.dumps(verified, ensure_ascii=False, indent=2), encoding="utf-8")
                device.screenshot(output_root / "01_מסך_מערכת_לאחר_אתחול.png")
                emit({"event": "boot_completed", **verified})
                break
            if elapsed - previous_report >= 30:
                emit({"event": "booting", "elapsed_seconds": elapsed, "boot_completed": boot})
                previous_report = elapsed
            if select.select([sys.stdin], [], [], 0)[0]:
                try:
                    request = json.loads(sys.stdin.readline())
                    if request.get("action") == "probe":
                        result = subprocess.run(["ps", "-eo", "pid,comm,etime,pcpu"], capture_output=True, text=True, timeout=10)
                        emit({"event": "host_probe", "processes": result.stdout})
                    elif request.get("action") == "stop":
                        return
                    else:
                        emit({"event": "not_ready", "boot_completed": boot})
                except (json.JSONDecodeError, ValueError) as error:
                    emit({"event": "command_error", "error": str(error)})
            time.sleep(5)
        else:
            raise TimeoutError(f"Boot did not complete in {options.timeout} seconds")

        emit({"event": "ready_for_commands", "commands": ["status", "adb", "nodes", "capture", "tap", "stop"]})
        for line in sys.stdin:
            try:
                request = json.loads(line)
                action = request["action"]
                if action == "stop":
                    emit({"event": "stopping"})
                    break
                if action == "status":
                    result = device.verify()
                elif action == "adb":
                    args = request["args"]
                    if not isinstance(args, list) or not all(isinstance(arg, str) for arg in args):
                        raise ValueError("args must be a list of strings")
                    result = device.command(*args, timeout=min(int(request.get("timeout", 60)), 180))
                elif action == "nodes":
                    result = device.nodes()
                elif action == "tap":
                    result = device.tap_text(request["text"], exact=request.get("exact", True))
                elif action == "capture":
                    name = request["name"]
                    if not name or "/" in name or "\\" in name or name in {".", ".."}:
                        raise ValueError("capture name must be a plain filename stem")
                    result = device.capture(script_dir / "ראיות_מוצר", name)
                else:
                    raise ValueError("Unknown action")
                emit({"event": "result", "action": action, "result": result})
            except Exception as error:
                emit({"event": "command_error", "error": str(error)})
    finally:
        if emulator.poll() is None:
            os.killpg(emulator.pid, signal.SIGTERM)
            try:
                emulator.wait(timeout=15)
            except subprocess.TimeoutExpired:
                os.killpg(emulator.pid, signal.SIGKILL)
                emulator.wait(timeout=5)


if __name__ == "__main__":
    main()
