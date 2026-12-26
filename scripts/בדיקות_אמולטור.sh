#!/usr/bin/env bash
set -euo pipefail

report_dir="build/בדיקות_אמולטור"
mkdir -p "$report_dir/צילומי_מסך"
python3 - <<'PY'
import subprocess
hardware = subprocess.check_output(['adb', 'shell', 'getprop', 'ro.hardware'], text=True).strip()
fingerprint = subprocess.check_output(['adb', 'shell', 'getprop', 'ro.build.fingerprint'], text=True).strip()
if hardware not in {'ranchu', 'goldfish'} and 'generic' not in fingerprint:
    raise SystemExit('The connected runtime does not satisfy the emulator-only test guard')
print(f'Emulator-only test guard satisfied: hardware={hardware}')
PY
test_status=0
./gradlew --no-daemon :app:connectedDebugAndroidTest || test_status=$?

adb pull /sdcard/Download/shulayim-test-screenshots/. "$report_dir/צילומי_מסך/" > "$report_dir/איסוף_צילומים.txt" 2>&1 || \
  adb pull /sdcard/Android/data/io.github.yehudashor.shulayim/files/screenshots/. "$report_dir/צילומי_מסך/" >> "$report_dir/איסוף_צילומים.txt" 2>&1 || true
adb logcat -d -v threadtime > "$report_dir/logcat.txt" || true

if [ "$test_status" -ne 0 ]; then
  exit "$test_status"
fi

python3 - <<'PY'
from pathlib import Path
from xml.etree import ElementTree
folder = Path('app/build/outputs/androidTest-results/connected')
reports = list(folder.rglob('TEST-*.xml'))
tests = failures = errors = skipped = 0
for report in reports:
    suite = ElementTree.parse(report).getroot()
    tests += int(suite.get('tests', 0))
    failures += int(suite.get('failures', 0))
    errors += int(suite.get('errors', 0))
    skipped += int(suite.get('skipped', 0))
if tests < 11 or failures or errors or skipped:
    raise SystemExit(f'Instrumentation gate failed: tests={tests}, failures={failures}, errors={errors}, skipped={skipped}')
if not list(Path('build/בדיקות_אמולטור/צילומי_מסך').rglob('*.png')):
    raise SystemExit('Instrumentation passed but no native screenshots were collected')
print(f'Instrumentation tests executed: {tests}; failures: {failures}; errors: {errors}; skipped: {skipped}')
PY
