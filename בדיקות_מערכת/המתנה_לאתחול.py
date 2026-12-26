#!/usr/bin/env python3
"""המתנה מוגבלת לאתחול אנדרואיד ושמירת הראיה שהתקבלה בפועל."""
from __future__ import annotations

import argparse
import importlib.util
import json
import subprocess
import time
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", required=True)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--timeout", type=int, default=600)
    args = parser.parse_args()
    if not args.serial.startswith("emulator-"):
        raise ValueError("בדיקה זו מיועדת לאמולטור בלבד")
    started = time.monotonic()
    last_report = -30
    state = ""
    while time.monotonic() - started < args.timeout:
        try:
            result = subprocess.run(
                [args.adb, "-s", args.serial, "shell", "getprop", "sys.boot_completed"],
                timeout=8, capture_output=True, text=True,
            )
            state = result.stdout.strip()
            if result.returncode == 0 and state == "1":
                module_path = Path(__file__).with_name("בקר_אמולטור.py")
                spec = importlib.util.spec_from_file_location("emulator_controller", module_path)
                module = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(module)
                device = module.Emulator(args.adb, args.serial)
                verified = device.verify()
                verified["observed_after_seconds"] = round(time.monotonic() - started, 1)
                args.output.mkdir(parents=True, exist_ok=True)
                (args.output / "אימות_אתחול.json").write_text(
                    json.dumps(verified, ensure_ascii=False, indent=2), encoding="utf-8")
                device.screenshot(args.output / "01_מסך_מערכת_לאחר_אתחול.png")
                print(json.dumps(verified, ensure_ascii=False), flush=True)
                return
        except subprocess.TimeoutExpired:
            state = "query_timeout"
        elapsed = int(time.monotonic() - started)
        if elapsed - last_report >= 30:
            print(json.dumps({"elapsed_seconds": elapsed, "boot_completed": state}), flush=True)
            last_report = elapsed
        time.sleep(5)
    raise SystemExit(f"האתחול לא הושלם במסגרת {args.timeout} שניות; המצב האחרון: {state!r}")


if __name__ == "__main__":
    main()
