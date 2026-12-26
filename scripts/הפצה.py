#!/usr/bin/env python3
"""Release metadata, APK verification, and idempotent GitHub publication."""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import tempfile
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import quote

APP_ID = "io.github.yehudashor.shulayim"
REPOSITORY = "yehudashor/shulayim-android"
VERSION_BASE = 1000
ROOT = Path(__file__).resolve().parents[1]
FORBIDDEN_PERMISSIONS = {
    "android.permission.INTERNET",
    "android.permission.RECORD_AUDIO",
    "android.permission.READ_CONTACTS",
    "android.permission.READ_SMS",
    "android.permission.READ_EXTERNAL_STORAGE",
    "android.permission.WRITE_EXTERNAL_STORAGE",
    "android.permission.MANAGE_EXTERNAL_STORAGE",
}


def read_json(path: Path) -> dict:
    value = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(value, dict):
        raise ValueError("Expected a JSON object")
    return value


def write_json(path: Path, value: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def checksum(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def command(args: list[str]) -> str:
    result = subprocess.run(args, capture_output=True, text=True, check=False)
    if result.returncode:
        # No credentials are passed as command-line arguments by this script.
        raise RuntimeError(f"{args[0]} failed with code {result.returncode}: {result.stderr.strip()}")
    return result.stdout


def github_json(endpoint: str) -> dict | None:
    result = subprocess.run(["gh", "api", endpoint], capture_output=True, text=True, check=False)
    if result.returncode:
        if "HTTP 404" in result.stderr:
            return None
        raise RuntimeError(f"GitHub read failed: {result.stderr.strip()}")
    value = json.loads(result.stdout)
    if not isinstance(value, dict):
        raise ValueError("Unexpected GitHub response")
    return value


def release_for_tag(tag: str) -> dict | None:
    # The REST /releases/tags endpoint cannot find an unpublished pending tag.
    # The CLI also queries GraphQL for drafts and therefore supports retries.
    result = subprocess.run([
        "gh", "release", "view", tag, "--repo", REPOSITORY,
        "--json", "isDraft,isPrerelease,targetCommitish,url",
    ], capture_output=True, text=True, check=False)
    if result.returncode:
        if result.stderr.strip().lower() == "release not found":
            return None
        raise RuntimeError(f"GitHub release lookup failed: {result.stderr.strip()}")
    value = json.loads(result.stdout)
    return {
        "draft": value["isDraft"],
        "prerelease": value["isPrerelease"],
        "target_commitish": value["targetCommitish"],
        "html_url": value["url"],
    }


def release_metadata(run_number: int, sha: str, run_id: str, base_version: str) -> dict:
    if not 1 <= run_number < 2_100_000_000 - VERSION_BASE:
        raise ValueError("Invalid workflow run number")
    if not re.fullmatch(r"[0-9a-f]{40}", sha):
        raise ValueError("A complete commit SHA is required")
    if not re.fullmatch(r"[0-9]+", run_id):
        raise ValueError("Invalid workflow run ID")
    version = re.fullmatch(r"(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)", base_version)
    if version is None:
        raise ValueError("version.properties must contain a three-part numeric versionName")
    name = f"{version[1]}.{version[2]}.{run_number}"
    return {
        "schemaVersion": 1,
        "applicationId": APP_ID,
        "versionCode": VERSION_BASE + run_number,
        "versionName": name,
        "tag": f"v{name}",
        "sourceRepository": REPOSITORY,
        "sourceCommit": sha,
        "workflowRunNumber": run_number,
        "workflowRunUrl": f"https://github.com/{REPOSITORY}/actions/runs/{run_id}",
        "createdAt": datetime.now(timezone.utc).isoformat(),
    }


def should_release(metadata: dict, latest: dict | None) -> tuple[bool, str]:
    if latest is None:
        return True, "first-release"
    code = re.search(r"<!-- shulayim-version-code:(\d+) -->", latest.get("body") or "")
    if code is None:
        raise ValueError("Latest release lacks the verified version-code marker; refusing to guess")
    if int(code[1]) >= metadata["versionCode"]:
        return False, "already-published-or-newer-release-exists"
    return True, "newer-version"


def github_outputs(path: Path | None, values: dict) -> None:
    if path is None:
        return
    with path.open("a", encoding="utf-8") as stream:
        for key, value in values.items():
            text = str(value)
            if "\n" in text or "\r" in text:
                raise ValueError("Invalid multiline workflow output")
            stream.write(f"{key}={text}\n")


def metadata_command(args: argparse.Namespace) -> None:
    properties = dict(
        line.split("=", 1) for line in (ROOT / "version.properties").read_text().splitlines()
        if line.strip() and not line.lstrip().startswith("#")
    )
    result = release_metadata(args.run_number, args.sha, args.run_id, properties["versionName"])
    latest = github_json(f"repos/{REPOSITORY}/releases/latest") if args.check_latest else None
    publish, reason = should_release(result, latest)
    write_json(args.output, result)
    github_outputs(args.github_output, {
        "version_code": result["versionCode"],
        "version_name": result["versionName"],
        "tag": result["tag"],
        "should_release": str(publish).lower(),
        "release_reason": reason,
    })
    print(json.dumps({"versionCode": result["versionCode"], "versionName": result["versionName"], "shouldRelease": publish, "reason": reason}))


def android_tool(name: str) -> str:
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if sdk:
        pinned = Path(sdk) / "build-tools" / "35.0.0" / name
        if pinned.is_file():
            return str(pinned)
        candidates = [p for p in (Path(sdk) / "build-tools").glob(f"*/{name}") if p.is_file()]
        candidates.sort(key=lambda p: tuple(int(v) for v in re.findall(r"\d+", p.parent.name)))
        if candidates:
            return str(candidates[-1])
    found = shutil.which(name)
    if found:
        return found
    raise FileNotFoundError(f"Android build tool unavailable: {name}")


def parse_package(badging: str) -> dict[str, str]:
    line = next((line for line in badging.splitlines() if line.startswith("package: ")), None)
    if line is None:
        raise ValueError("APK does not expose package metadata")
    return dict(re.findall(r"([A-Za-z][A-Za-z0-9]*)='([^']*)'", line))


def verify_badging(badging: str, metadata: dict) -> None:
    package = parse_package(badging)
    expected = {"name": APP_ID, "versionCode": str(metadata["versionCode"]), "versionName": metadata["versionName"]}
    if any(package.get(key) != value for key, value in expected.items()):
        raise ValueError("APK package/version differs from the intended release")
    if re.search(r"^application-debuggable(?:\s|$)", badging, re.MULTILINE):
        raise ValueError("A debuggable APK must not be published")
    permissions = set(re.findall(r"^uses-permission(?:-sdk-\d+)?: name='([^']+)'", badging, re.MULTILINE))
    if permissions & FORBIDDEN_PERMISSIONS:
        raise ValueError("APK asks for permissions outside the local-only product contract")


def verify_certificate(output: str, expected: str) -> str:
    expected = expected.strip().replace(":", "").lower()
    if not re.fullmatch(r"[0-9a-f]{64}", expected):
        raise ValueError("Expected certificate fingerprint must contain 64 hexadecimal digits")
    actual = {
        digest.replace(":", "").lower()
        for digest in re.findall(r"Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F:]+)", output)
    }
    if actual != {expected}:
        raise ValueError("APK signing certificate differs from the permanent release certificate")
    return expected


def obtainium_config() -> dict:
    return {"id": APP_ID, "url": f"https://github.com/{REPOSITORY}", "author": "yehudashor", "name": "שוליים"}


def obtainium_link() -> str:
    app_link = "obtainium://app/" + quote(json.dumps(obtainium_config(), ensure_ascii=False, separators=(",", ":")), safe="")
    return "https://apps.obtainium.imranr.dev/redirect?r=" + quote(app_link, safe="")


def verify_runtime_report(report: dict, metadata: dict, apk_sha256: str, certificate: str) -> None:
    expected = {
        "status": "passed", "applicationId": APP_ID, "sourceCommit": metadata["sourceCommit"],
        "fromVersionCode": 1, "toVersionCode": metadata["versionCode"],
        "releaseApkSha256": apk_sha256, "certificateSha256": certificate,
    }
    if any(report.get(key) != value for key, value in expected.items()):
        raise ValueError("The signed runtime/upgrade evidence does not match this release APK")


def verify_command(args: argparse.Namespace) -> None:
    metadata = read_json(args.metadata)
    if metadata["sourceRepository"] != REPOSITORY or metadata["applicationId"] != APP_ID:
        raise ValueError("Release metadata belongs to another application")
    signature = command([android_tool("apksigner"), "verify", "--verbose", "--print-certs", str(args.apk)])
    fingerprint = verify_certificate(signature, args.certificate.read_text())
    badging = command([android_tool("aapt"), "dump", "badging", str(args.apk)])
    verify_badging(badging, metadata)
    runtime_report = read_json(args.runtime_report)
    verify_runtime_report(runtime_report, metadata, checksum(args.apk), fingerprint)
    args.output.mkdir(parents=True, exist_ok=True)
    # Stable ASCII asset names avoid GitHub's documented filename rewriting.
    # The release title, descriptions, and user delivery retain Hebrew names.
    apk_name = f"shulayim-{metadata['versionName']}-universal.apk"
    target = args.output / apk_name
    shutil.copyfile(args.apk, target)
    metadata.update({
        "apkFile": apk_name,
        "apkSha256": checksum(target),
        "apkBytes": target.stat().st_size,
        "certificateSha256": fingerprint,
        "signatureVerified": True,
        "releaseRuntimeVerified": True,
        "upgradeFromVersionCode": runtime_report["fromVersionCode"],
        "debuggable": False,
    })
    write_json(args.output / "shulayim-release.json", metadata)
    write_json(args.output / "obtainium-shulayim.json", obtainium_config())
    checksummed = [target, args.output / "shulayim-release.json", args.output / "obtainium-shulayim.json"]
    (args.output / "SHA256SUMS").write_text(
        "".join(f"{checksum(path)}  {path.name}\n" for path in checksummed), encoding="utf-8"
    )
    notes = f"""# שוליים — גרסה {metadata['versionName']}

אפליקציית אנדרואיד ילידית לצבירת קטעי מקור, להצמדת הערות ולהרכבת תגובה אחת.

## התקנה ועדכון

- קובץ ההתקנה: `{apk_name}`.
- [הוספה לאובטיניום]({obtainium_link()}).
- קובץ ההתקנה כולל את אותה חתימה קבועה שמשמשת לגרסאות הבאות.

## הקוד והבדיקות

- [קוד המקור המדויק](https://github.com/{REPOSITORY}/commit/{metadata['sourceCommit']}).
- [ריצת הבנייה והבדיקות]({metadata['workflowRunUrl']}).
- לפני הפרסום עברו בדיקות יחידה, בדיקות אחסון, בדיקת `Lint` ובדיקות ממשק באמולטור באותה ריצה.
- קובץ ההפצה החתום הותקן באמולטור ונבדקו שמירת מקור והערה, סגירת תהליך ושדרוג בהתקנה מעל קדם־גרסה חתומה, ללא מחיקת נתונים.
- מספר הגרסה הפנימי: `{metadata['versionCode']}`.
- טביעת אצבע ציבורית של תעודת החתימה: `{fingerprint}`.
- סכום ביקורת של קובץ ההתקנה, מסוג `SHA-256`: `{metadata['apkSha256']}`.

האפליקציה פועלת מקומית. תוכן הציטוטים וההערות נשמר במכשיר, ושיתוף נעשה בעקבות פעולה מפורשת.

<!-- shulayim-version-code:{metadata['versionCode']} -->
"""
    (args.output / "הערות_גרסה.md").write_text(notes, encoding="utf-8")
    print(json.dumps({"apkFile": apk_name, "apkBytes": metadata["apkBytes"], "apkSha256": metadata["apkSha256"], "certificateSha256": fingerprint}, ensure_ascii=False))


def publish_command(args: argparse.Namespace) -> None:
    metadata = read_json(args.directory / "shulayim-release.json")
    if metadata.get("sourceRepository") != REPOSITORY or metadata.get("applicationId") != APP_ID:
        raise ValueError("Release identity mismatch")
    if not re.fullmatch(r"v\d+\.\d+\.\d+", metadata["tag"]):
        raise ValueError("Invalid release tag")
    if not re.fullmatch(r"[0-9a-f]{40}", metadata["sourceCommit"]):
        raise ValueError("Invalid release commit")
    if metadata.get("signatureVerified") is not True or metadata.get("releaseRuntimeVerified") is not True or metadata.get("debuggable") is not False:
        raise ValueError("The release APK has not passed verification")
    apk = args.directory / metadata["apkFile"]
    if apk.parent.resolve() != args.directory.resolve() or checksum(apk) != metadata["apkSha256"]:
        raise ValueError("APK changed after verification")
    tag = metadata["tag"]
    existing = release_for_tag(tag)
    if existing is None:
        latest = github_json(f"repos/{REPOSITORY}/releases/latest")
        if not should_release(metadata, latest)[0]:
            print("A newer version was already published; leaving it unchanged.")
            return
        command(["gh", "release", "create", tag, "--repo", REPOSITORY, "--target", metadata["sourceCommit"],
                 "--title", f"שוליים · {metadata['versionName']}", "--notes-file", str(args.directory / "הערות_גרסה.md"), "--draft"])
        existing = release_for_tag(tag)
        if existing is None:
            raise RuntimeError("Release creation was not confirmed")
    if existing.get("target_commitish") != metadata["sourceCommit"]:
        raise ValueError("The tag already belongs to a different source commit")
    files = [apk, args.directory / "shulayim-release.json", args.directory / "SHA256SUMS", args.directory / "obtainium-shulayim.json"]
    if existing.get("draft"):
        command(["gh", "release", "upload", tag, "--repo", REPOSITORY, "--clobber", *map(str, files)])
    # Check the server bytes before turning the draft into a discoverable release.
    with tempfile.TemporaryDirectory(prefix="shulayim-release-verify-") as temporary:
        for path in files:
            command(["gh", "release", "download", tag, "--repo", REPOSITORY, "--pattern", path.name, "--dir", temporary])
            if checksum(Path(temporary) / path.name) != checksum(path):
                raise ValueError(f"Uploaded asset differs from the verified local file: {path.name}")
    if existing.get("draft"):
        latest = github_json(f"repos/{REPOSITORY}/releases/latest")
        if not should_release(metadata, latest)[0]:
            raise RuntimeError("A newer release appeared; the older draft was not published")
        command(["gh", "release", "edit", tag, "--repo", REPOSITORY, "--draft=false", "--latest"])
    confirmed = release_for_tag(tag)
    if not confirmed or confirmed.get("draft") or confirmed.get("prerelease"):
        raise RuntimeError("The stable release was not confirmed")
    github_outputs(args.github_output, {"release_url": confirmed["html_url"]})
    print(json.dumps({"published": True, "tag": tag, "url": confirmed["html_url"], "verifiedAssetCount": len(files)}))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    meta = commands.add_parser("metadata")
    meta.add_argument("--run-number", type=int, required=True)
    meta.add_argument("--run-id", required=True)
    meta.add_argument("--sha", required=True)
    meta.add_argument("--output", type=Path, required=True)
    meta.add_argument("--github-output", type=Path)
    meta.add_argument("--check-latest", action="store_true")
    meta.set_defaults(run=metadata_command)
    verify = commands.add_parser("verify")
    verify.add_argument("--metadata", type=Path, required=True)
    verify.add_argument("--apk", type=Path, required=True)
    verify.add_argument("--runtime-report", type=Path, required=True)
    verify.add_argument("--certificate", type=Path, default=ROOT / "scripts" / "תעודת_חתימה.sha256")
    verify.add_argument("--output", type=Path, required=True)
    verify.set_defaults(run=verify_command)
    publish = commands.add_parser("publish")
    publish.add_argument("--directory", type=Path, required=True)
    publish.add_argument("--github-output", type=Path)
    publish.set_defaults(run=publish_command)
    args = parser.parse_args()
    args.run(args)


if __name__ == "__main__":
    main()
