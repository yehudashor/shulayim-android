#!/usr/bin/env python3
"""כלי בדיקה מפורש לאמולטור בלבד. אינו ניגש למכשיר פיזי."""
from __future__ import annotations

import argparse
import json
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path


class Emulator:
    def __init__(self, adb: str, serial: str):
        if not re.fullmatch(r"emulator-\d+", serial):
            raise ValueError("נדרש מזהה אמולטור מפורש")
        self.adb = adb
        self.serial = serial
        self._verified = False

    def command(self, *args: str, timeout: int = 30, binary: bool = False):
        result = subprocess.run(
            [self.adb, "-s", self.serial, *args],
            capture_output=True,
            timeout=timeout,
            text=not binary,
            check=False,
        )
        if result.returncode:
            error = result.stderr.decode(errors="replace") if binary else result.stderr
            raise RuntimeError(f"פקודת אמולטור נכשלה: {error.strip()}")
        return result.stdout if binary else result.stdout.strip()

    def verify(self) -> dict:
        qemu = self.command("shell", "getprop", "ro.kernel.qemu")
        if qemu != "1":
            raise RuntimeError("המכשיר אינו מזוהה כאמולטור; הפעולה נעצרה")
        self._verified = True
        return {
            "serial": self.serial,
            "is_emulator": True,
            "boot_completed": self.command("shell", "getprop", "sys.boot_completed"),
            "api": self.command("shell", "getprop", "ro.build.version.sdk"),
            "fingerprint": self.command("shell", "getprop", "ro.build.fingerprint"),
            "screen": self.command("shell", "wm", "size"),
            "density": self.command("shell", "wm", "density"),
        }

    def require_verified(self):
        if not self._verified:
            self.verify()

    def nodes(self) -> list[dict]:
        self.require_verified()
        self.command("shell", "uiautomator", "dump", "/sdcard/shulayim-window.xml")
        document = self.command("shell", "cat", "/sdcard/shulayim-window.xml")
        document = document[document.index("<?xml") :]
        return [dict(node.attrib) for node in ET.fromstring(document).iter("node")]

    def find(self, text: str, *, exact: bool = True, attempts: int = 8) -> dict:
        for attempt in range(attempts):
            for node in self.nodes():
                values = [node.get("text", ""), node.get("content-desc", "")]
                if any(value == text if exact else text in value for value in values):
                    return node
            if attempt + 1 < attempts:
                time.sleep(0.7)
        raise AssertionError(f"רכיב לא נמצא: {text!r}")

    def tap_text(self, text: str, *, exact: bool = True):
        node = self.find(text, exact=exact)
        bounds = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
        if not bounds:
            raise AssertionError("לרכיב אין גבולות מסך תקינים")
        x1, y1, x2, y2 = map(int, bounds.groups())
        if x2 <= x1 or y2 <= y1:
            raise AssertionError("הרכיב אינו בעל שטח לחיצה")
        self.command("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))

    def screenshot(self, path: Path):
        self.require_verified()
        data = self.command("exec-out", "screencap", "-p", binary=True)
        if not data.startswith(b"\x89PNG\r\n\x1a\n"):
            raise AssertionError("הצילום שהתקבל אינו תמונה תקינה")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)

    def capture(self, directory: Path, name: str) -> dict:
        directory.mkdir(parents=True, exist_ok=True)
        status = self.verify()
        node_list = self.nodes()
        self.screenshot(directory / f"{name}.png")
        (directory / f"{name}.json").write_text(
            json.dumps({"device": status, "nodes": node_list}, ensure_ascii=False, indent=2),
            encoding="utf-8",
        )
        return status


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", required=True)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--capture", type=Path)
    parser.add_argument("--name", default="מצב_אמולטור")
    options = parser.parse_args()
    emulator = Emulator(options.adb, options.serial)
    result = (
        emulator.capture(options.capture, options.name)
        if options.capture
        else emulator.verify()
    )
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
