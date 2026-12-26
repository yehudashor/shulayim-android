#!/usr/bin/env bash
set -euo pipefail

report_dir="build/בדיקות_אמולטור"
mkdir -p "$report_dir/צילומי_מסך"
test_status=0
./gradlew --no-daemon :app:connectedDebugAndroidTest || test_status=$?

adb pull /sdcard/Android/data/io.github.yehudashor.shulayim/files/screenshots/. "$report_dir/צילומי_מסך/" >/dev/null 2>&1 || true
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
if tests - skipped < 1 or failures or errors:
    raise SystemExit(f'Instrumentation gate failed: tests={tests}, failures={failures}, errors={errors}, skipped={skipped}')
print(f'Instrumentation tests executed: {tests}; failures: {failures}; errors: {errors}; skipped: {skipped}')
PY
