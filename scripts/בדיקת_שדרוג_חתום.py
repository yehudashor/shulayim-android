#!/usr/bin/env python3
"""Verify two real signed release builds through Android installation and UI Automator."""
from __future__ import annotations

import argparse
import importlib.util
import json
import re
import shlex
import subprocess
import time
from pathlib import Path
from xml.etree import ElementTree

spec = importlib.util.spec_from_file_location('release', Path(__file__).with_name('הפצה.py'))
release = importlib.util.module_from_spec(spec)
spec.loader.exec_module(release)
APP_ID = release.APP_ID
QUOTE = 'מקור בדיקת שדרוג 7391.\nהשורה השנייה נשארת כפי שנכתבה.'
NOTE = 'release_upgrade_note_7391'


def parse_installed_package(package_dump: str, uid_listing: str) -> dict:
    # PackageManager's documented -U output is the UID source. The diagnostic
    # dumpsys field named userId is not present on every Android release.
    # AOSP: services/core/java/com/android/server/pm/PackageManagerShellCommand.java
    uids = re.findall(r'^package:' + re.escape(APP_ID) + r'[ \t]+uid:(\d+)[ \t]*$', uid_listing, re.MULTILINE)
    if len(uids) != 1:
        raise AssertionError('Expected exactly one installed package UID for the application')
    fields = {'uid': int(uids[0]), 'androidUserId': 0}
    for key, pattern in {
        'versionCode': r'\bversionCode=(\d+)',
        'firstInstallTime': r'\bfirstInstallTime=([^\r\n]+)',
    }.items():
        values = set(value.strip() for value in re.findall(pattern, package_dump))
        if len(values) != 1 or not next(iter(values), ''):
            raise AssertionError(f'Installed package metadata missing or ambiguous: {key}')
        fields[key] = values.pop()
    fields['versionCode'] = int(fields['versionCode'])
    return fields


def verify_installation_continuity(before: dict, after: dict, expected_version: int) -> None:
    if after['versionCode'] != expected_version:
        raise AssertionError('The newer signed APK was not installed')
    if any(before[key] != after[key] for key in ['uid', 'androidUserId', 'firstInstallTime']):
        raise AssertionError('Installation identity changed during the supposed in-place update')


class Device:
    def __init__(self, directory: Path):
        self.directory = directory
        directory.mkdir(parents=True, exist_ok=True)
        self.last_tree = None

    def adb(self, *args: str, timeout: int = 60, check: bool = True) -> str:
        result = subprocess.run(['adb', *map(str, args)], capture_output=True, text=True, timeout=timeout)
        if check and result.returncode:
            raise RuntimeError(f'Android command failed: {result.stderr.strip()} {result.stdout.strip()}')
        return result.stdout.strip()

    def shell(self, *args: str, **kwargs) -> str:
        return self.adb('shell', shlex.join(list(map(str, args))), **kwargs)

    def ensure_emulator(self):
        hardware = self.shell('getprop', 'ro.hardware')
        fingerprint = self.shell('getprop', 'ro.build.fingerprint')
        if hardware not in {'ranchu', 'goldfish'} and 'generic' not in fingerprint:
            raise RuntimeError('This data-writing check is restricted to an emulator')
        if self.shell('pm', 'path', APP_ID, check=False):
            raise RuntimeError('Expected a clean emulator; an existing installation will not be removed')
        if self.shell('am', 'get-current-user') != '0':
            raise RuntimeError('The clean emulator must use Android user 0 for this installation check')
        self.shell('settings', 'put', 'system', 'font_scale', '1.0')
        self.shell('input', 'keyevent', 'KEYCODE_WAKEUP')
        self.shell('wm', 'dismiss-keyguard')
        self.adb('logcat', '-c')

    def tree(self):
        self.shell('uiautomator', 'dump', '--compressed', '/sdcard/shulayim-release-window.xml', timeout=25)
        xml = self.shell('cat', '/sdcard/shulayim-release-window.xml')
        tree = ElementTree.fromstring(xml)
        (self.directory / 'המסך_האחרון.xml').write_text(xml, encoding='utf-8')
        self.last_tree = tree
        return tree

    def wait_node(self, predicate, label: str, scroll: bool = False):
        deadline = time.monotonic() + 55
        attempts = 0
        while time.monotonic() < deadline:
            try:
                tree = self.tree()
                for node in tree.iter('node'):
                    if node.get('package') == APP_ID and predicate(node):
                        return node
            except (ElementTree.ParseError, RuntimeError, subprocess.TimeoutExpired):
                pass
            attempts += 1
            if scroll and attempts % 2 == 0:
                size = re.findall(r'(\d+)x(\d+)', self.shell('wm', 'size'))[-1]
                width, height = map(int, size)
                self.shell('input', 'swipe', str(width // 2), str(height * 7 // 10), str(width // 2), str(height * 3 // 10), '400')
            time.sleep(0.8)
        raise AssertionError(f'Visible Android UI element was not found: {label}')

    @staticmethod
    def resource_id(node) -> str:
        return node.get('resource-id', '').split('/')[-1]

    def tag(self, tag: str, scroll: bool = False):
        return self.wait_node(lambda node: self.resource_id(node) == tag, tag, scroll)

    def text(self, value: str, scroll: bool = False):
        expected = ' '.join(value.split())
        return self.wait_node(lambda node: expected in ' '.join((node.get('text', '') + ' ' + node.get('content-desc', '')).split()), value, scroll)

    def tap(self, node):
        if node.get('enabled') == 'false':
            raise AssertionError('The target UI action is disabled')
        bounds = list(map(int, re.findall(r'\d+', node.get('bounds', ''))))
        if len(bounds) != 4 or bounds[0] >= bounds[2] or bounds[1] >= bounds[3]:
            raise AssertionError('The target UI action has no visible bounds')
        self.shell('input', 'tap', str((bounds[0] + bounds[2]) // 2), str((bounds[1] + bounds[3]) // 2))

    def capture(self, name: str):
        result = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=30, check=True)
        if not result.stdout.startswith(b'\x89PNG\r\n\x1a\n'):
            raise AssertionError('Android did not return a PNG screenshot')
        (self.directory / f'{name}.png').write_bytes(result.stdout)
        self.tree()
        (self.directory / f'{name}.xml').write_bytes(ElementTree.tostring(self.last_tree, encoding='utf-8'))

    def installed(self, stage: str) -> dict:
        output = self.shell('dumpsys', 'package', APP_ID)
        (self.directory / f'{stage}_נתוני_חבילה.txt').write_text(output, encoding='utf-8')
        uid_listing = self.shell('pm', 'list', 'packages', '-U', '--user', '0', APP_ID)
        (self.directory / f'{stage}_זהות_חבילה.txt').write_text(uid_listing, encoding='utf-8')
        return parse_installed_package(output, uid_listing)

    def restart_and_open_saved_point(self, stage: str):
        self.shell('am', 'force-stop', APP_ID)
        self.shell('am', 'start', '-W', '-n', f'{APP_ID}/.MainActivity', '-a', 'android.intent.action.MAIN', '-c', 'android.intent.category.LAUNCHER')
        self.tap(self.tag('nav_notebooks'))
        book = self.wait_node(lambda node: self.resource_id(node).startswith('notebook_'), 'saved collection')
        self.tap(book)
        self.tag('clip_list')
        self.tap(self.text('פתיחה ועריכה', scroll=True))
        self.text(QUOTE)
        self.capture(f'{stage}_המקור_נשמר')
        self.text(NOTE, scroll=True)
        self.capture(f'{stage}_ההערה_נשמרה')

    def collect_logs(self) -> tuple[str, str]:
        complete = self.adb('logcat', '-b', 'all', '-d', '-v', 'threadtime', check=False)
        crashes = self.adb('logcat', '-b', 'crash', '-d', '-v', 'threadtime', check=False)
        (self.directory / 'יומן_מערכת.txt').write_text(complete, encoding='utf-8')
        (self.directory / 'יומן_קריסות.txt').write_text(crashes, encoding='utf-8')
        return complete, crashes


def validate_apk(apk: Path, metadata: dict) -> str:
    badging = release.command([release.android_tool('aapt'), 'dump', 'badging', str(apk)])
    release.verify_badging(badging, metadata)
    certificate = (Path(__file__).parent / 'תעודת_חתימה.sha256').read_text()
    signature = release.command([release.android_tool('apksigner'), 'verify', '--verbose', '--print-certs', str(apk)])
    return release.verify_certificate(signature, certificate)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--previous-apk', type=Path, required=True)
    parser.add_argument('--release-apk', type=Path, required=True)
    parser.add_argument('--metadata', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    metadata = release.read_json(args.metadata)
    device = Device(args.output)
    report = {'schemaVersion': 1, 'status': 'failed', 'applicationId': APP_ID, 'sourceCommit': metadata['sourceCommit'],
              'fromVersionCode': 1, 'toVersionCode': metadata['versionCode'], 'releaseApkSha256': release.checksum(args.release_apk),
              'syntheticQuote': QUOTE, 'syntheticNote': NOTE, 'automation': 'Android UI Automator'}
    try:
        device.ensure_emulator()
        validate_apk(args.previous_apk, {'versionCode': 1, 'versionName': '0.0.1'})
        report['certificateSha256'] = validate_apk(args.release_apk, metadata)
        if metadata['versionCode'] <= 1:
            raise AssertionError('The candidate must be newer than the baseline build')
        device.adb('install', '--no-streaming', str(args.previous_apk), timeout=180)
        before = device.installed('01_לפני_השדרוג')
        if before['versionCode'] != 1:
            raise AssertionError('The real baseline APK was not installed')
        device.shell('am', 'start', '-W', '-n', f'{APP_ID}/.MainActivity', '-a', 'android.intent.action.SEND', '-t', 'text/plain',
                     '--es', 'android.intent.extra.TEXT', QUOTE, '--es', 'android.intent.extra.SUBJECT', 'מקור סינתטי לבדיקת שדרוג')
        device.text(QUOTE)
        device.tap(device.tag('note_input', scroll=True))
        device.shell('input', 'text', NOTE)
        device.shell('input', 'keyevent', 'KEYCODE_BACK')
        device.text(NOTE)
        device.tap(device.tag('save_clip', scroll=True))
        device.tag('clip_list')
        device.restart_and_open_saved_point('01_לפני_השדרוג')
        device.shell('am', 'force-stop', APP_ID)
        device.adb('install', '--no-streaming', '-r', str(args.release_apk), timeout=180)
        after = device.installed('02_אחרי_השדרוג')
        verify_installation_continuity(before, after, metadata['versionCode'])
        device.restart_and_open_saved_point('02_אחרי_השדרוג')
        complete, crashes = device.collect_logs()
        if APP_ID in crashes or re.search(r'ANR in\s+' + re.escape(APP_ID), complete):
            raise AssertionError('The application produced a crash or ANR during the release journey')
        report.update({'status': 'passed', 'originalInstallation': before, 'updatedInstallation': after,
                       'checks': ['same-signing-certificate', 'real-version-increase', 'synthetic-share', 'saved-note',
                                  'process-restart-persistence', 'install-r-without-data-clear', 'visible-content-after-upgrade', 'no-recorded-crash-or-anr']})
        print('Signed release installation, UI persistence, process restart, and in-place upgrade passed.')
    except Exception as error:
        report['error'] = str(error)
        try:
            device.capture('99_מסך_בעת_כשל')
        except Exception:
            pass
        raise
    finally:
        try:
            device.collect_logs()
        finally:
            release.write_json(args.output / 'אימות_שדרוג_חתום.json', report)


if __name__ == '__main__':
    main()
