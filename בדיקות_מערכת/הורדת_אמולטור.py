#!/usr/bin/env python3
"""הורדת מנוע ותמונת מערכת רשמיים לתיקיית הכנה, ללא שינוי SDK."""
from __future__ import annotations

import argparse
import hashlib
import json
import time
import urllib.request
import xml.etree.ElementTree as ET
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path


def tag(element):
    return element.tag.split("}")[-1]


def child(element, name):
    return next((entry for entry in element if tag(entry) == name), None)


def fetch_xml(url):
    with urllib.request.urlopen(url, timeout=45) as response:
        return ET.fromstring(response.read())


def select_package(document, path, base_url, host=None):
    choices = []
    for package in document.iter():
        if tag(package) != "remotePackage" or package.get("path") != path:
            continue
        channel = child(package, "channelRef")
        if channel is not None and channel.get("ref") != "channel-0":
            continue
        revision_element = child(package, "revision")
        revision = tuple(int(entry.text or "0") for entry in revision_element)
        for archive in package.iter():
            if tag(archive) != "archive":
                continue
            os_element = child(archive, "host-os")
            if host and (os_element is None or os_element.text != host):
                continue
            complete = child(archive, "complete")
            if complete is None:
                continue
            checksum = child(complete, "checksum")
            algorithm = checksum.get("type", "sha1")
            choices.append((revision, {
                "package": path,
                "revision": ".".join(map(str, revision)),
                "url": base_url + child(complete, "url").text,
                "size": int(child(complete, "size").text),
                "checksum_algorithm": algorithm,
                "checksum": checksum.text,
            }))
    if not choices:
        raise ValueError(f"חבילה רשמית יציבה לא נמצאה: {path}")
    return max(choices, key=lambda item: item[0])[1]


def digest(path, algorithm):
    value = hashlib.new(algorithm)
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            value.update(chunk)
    return value.hexdigest()


def download(receipt, staging):
    target = staging / receipt["url"].rsplit("/", 1)[1]
    if not (target.exists() and target.stat().st_size == receipt["size"] and
            digest(target, receipt["checksum_algorithm"]) == receipt["checksum"]):
        temporary = target.with_suffix(target.suffix + ".part")
        for attempt in range(3):
            offset = temporary.stat().st_size if temporary.exists() else 0
            if offset == receipt["size"]:
                break
            request = urllib.request.Request(receipt["url"])
            if 0 < offset < receipt["size"]:
                request.add_header("Range", f"bytes={offset}-")
            try:
                with urllib.request.urlopen(request, timeout=90) as response:
                    resumed = response.status == 206
                    if resumed and not response.headers.get("Content-Range", "").startswith(f"bytes {offset}-"):
                        raise ValueError("שרת ההורדה החזיר טווח שאינו תואם לבקשה")
                    if not resumed:
                        offset = 0
                    last_report = offset
                    with temporary.open("ab" if resumed else "wb") as handle:
                        for chunk in iter(lambda: response.read(1024 * 1024), b""):
                            handle.write(chunk)
                            offset += len(chunk)
                            if offset - last_report >= 64 * 1024 * 1024:
                                print(json.dumps({"package": receipt["package"], "bytes_downloaded": offset, "total": receipt["size"]}), flush=True)
                                last_report = offset
                break
            except (OSError, TimeoutError):
                if attempt == 2:
                    raise
                time.sleep(2 * (attempt + 1))
        if temporary.stat().st_size != receipt["size"]:
            raise ValueError("גודל הארכיון אינו תואם לקטלוג הרשמי")
        if digest(temporary, receipt["checksum_algorithm"]) != receipt["checksum"]:
            raise ValueError("גיבוב הארכיון אינו תואם לקטלוג הרשמי")
        temporary.replace(target)
    return {**receipt, "file": str(target), "verified": True}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--staging", type=Path, required=True)
    options = parser.parse_args()
    options.staging.mkdir(parents=True, exist_ok=True)
    repository = "https://dl.google.com/android/repository/"
    image_repository = repository + "sys-img/android/"
    engine = select_package(fetch_xml(repository + "repository2-1.xml"), "emulator", repository, "linux")
    system = select_package(fetch_xml(image_repository + "sys-img2-1.xml"),
                            "system-images;android-35;default;x86_64", image_repository)
    results = []
    with ThreadPoolExecutor(max_workers=2) as executor:
        jobs = [executor.submit(download, item, options.staging) for item in [engine, system]]
        for job in as_completed(jobs):
            result = job.result()
            results.append(result)
            print(json.dumps({"package": result["package"], "verified": True, "size": result["size"]}), flush=True)
    (options.staging / "מקורות_והוכחת_הורדה.json").write_text(
        json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
    print("הורדות האמולטור ותמונת המערכת אומתו", flush=True)


if __name__ == "__main__":
    main()
