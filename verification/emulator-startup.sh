#!/usr/bin/env bash
set -euo pipefail
apk=$1
package=$2
export PATH="$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
# Run only on a fresh disposable hosted runner.
test "${GITHUB_ACTIONS:-}" = true
sudo setfacl -m "u:$(id -un):rw" /dev/kvm || sudo chown "$(id -u):$(id -g)" /dev/kvm
export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
img="system-images;android-36;google_apis;x86_64"
sdkmanager --install 'emulator' 'platform-tools' "$img" > /tmp/android-install.log 2>&1 || { tail -c 1200 /tmp/android-install.log; exit 1; }
echo no | avdmanager create avd --force --name camera --package "$img" --device pixel_6 --path "$ANDROID_AVD_HOME/camera.avd"
test -e "$ANDROID_AVD_HOME/camera.avd/config.ini"
printf 'avd.ini.encoding=UTF-8\npath=%s/camera.avd\ntarget=android-36\n' "$ANDROID_AVD_HOME" > "$ANDROID_AVD_HOME/camera.ini"
emulator -list-avds
adb start-server
emulator @camera -no-window -no-snapshot -no-audio -no-boot-anim -gpu swiftshader_indirect -camera-back emulated -camera-front emulated -cores 2 -memory 3072 > /tmp/emulator.log 2>&1 &
emulator_pid=$!
finish() {
  rc=$?
  set +e
  trap - EXIT
  if ((rc)); then
    tail -25 /tmp/emulator.log
    timeout 10 adb logcat -b crash -d | tail -130
    timeout 10 adb logcat -d | grep -E -i 'CameraService|CameraDevice|AndroidRuntime|hdrcam|mediapipe|UnsatisfiedLink|NoClassDef|FATAL EXCEPTION|Abort message|Fatal signal|libc *:|Exception in|Finder *:|PreviewTracker' | tail -110
  fi
  timeout 5 adb emu kill || true
  exit "$rc"
}
trap finish EXIT
for i in {1..100}; do
  kill -0 "$emulator_pid" || exit 1
  if timeout 3 adb shell getprop sys.boot_completed 2>/dev/null | grep -q 1; then break; fi
  sleep 2
done
adb shell getprop sys.boot_completed | grep -q 1
adb shell input keyevent 224
adb shell wm dismiss-keyguard
adb shell settings put system screen_off_timeout 600000
sleep 6
adb shell getprop ro.product.cpu.abilist
adb shell wm size 1080x2340
adb shell wm density 440
adb install "$apk"
adb logcat -c
start() { adb shell am start -W -n "$package/com.hdrcam.app.MainActivity"; }
start
sleep 4
for n in {1..10}; do
  adb shell uiautomator dump /sdcard/window.xml || true
  adb exec-out cat /sdcard/window.xml >/tmp/dialog.xml || true
  if python3 - >/tmp/target <<'PY'
from xml.etree import ElementTree as ET
import re
for node in ET.parse('/tmp/dialog.xml').iter('node'):
 if node.get('resource-id','').endswith(('permission_allow_foreground_only_button','permission_allow_button')):
  l,t,r,b=map(int,re.findall('[0-9]+',node.get('bounds')))
  print((l+r)//2,(t+b)//2)
  break
else:
 raise SystemExit("Waiting for foreground camera permission option")
PY
  then break; fi
  adb shell dumpsys window | grep -m 2 -E 'mCurrentFocus|mFocusedApp' || true
  sleep 3
done
read -r x y </tmp/target
echo "Granting CAMERA permission using the system dialog"
adb shell input tap "$x" "$y"
check_camera() {
  # A working fallback alone should not hide a regression on this supported image.
  for i in {1..30}; do
    sleep 2
    adb shell pidof "$package" >/dev/null
    adb logcat -d -s PreviewTracker > /tmp/tracker
    if grep -q 'Face landmark inference ready' /tmp/tracker; then break; fi
  done
  grep 'Face landmark inference ready' /tmp/tracker
  sleep 5
  adb shell pidof "$package"
  adb shell dumpsys activity activities > /tmp/activities
  grep -E "(topResumedActivity|mResumedActivity).* $package/" /tmp/activities
  adb shell dumpsys media.camera >/tmp/camera
  grep -E -i 'active camera clients|client package|client name|camera device.*open|com.hdrcam' /tmp/camera | head -25 || true
  adb logcat -b crash -d >/tmp/crashes
  if grep -F "$package" /tmp/crashes; then exit 1; fi
}
check_camera
adb shell am force-stop "$package"
adb logcat -c
start
check_camera
