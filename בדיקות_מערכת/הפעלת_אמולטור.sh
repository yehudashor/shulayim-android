#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
TASK_ROOT="$(cd -- "$SCRIPT_DIR/../.." && pwd)"
source "$TASK_ROOT/תשתית_בנייה/סביבת_בנייה.sh"
export ANDROID_AVD_HOME="$BUILD_TOOLS_ROOT/avd"
export ANDROID_I_WANT_MY_TCG=yes
RUN_DIR="$BUILD_TOOLS_ROOT/הרצת_אמולטור"
mkdir -p "$RUN_DIR"
printf '%s\n' "$$" > "$RUN_DIR/process.pid"

exec "$ANDROID_HOME/emulator/emulator" \
  -avd Shulayim_API35 \
  -port 5582 \
  -accel off \
  -gpu software \
  -no-window \
  -no-audio \
  -no-snapshot \
  -no-boot-anim \
  -show-kernel \
  -memory 2048 \
  -cores 2 \
  -camera-back none \
  -camera-front none \
  -netdelay none \
  -netspeed full \
  > "$RUN_DIR/יומן_אמולטור.log" 2>&1
