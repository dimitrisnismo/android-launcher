#!/usr/bin/env bash
# Installs the freshly built APK on the emulator, drives the launcher the way a thumb would and
# saves screenshots plus the log. It never fails the build by itself: what it saw is written to
# ci-out/smoke/result.txt so the results can be read afterwards.
set -u

PKG=com.dimitrisnismo.thumb
APK=ci-out/thumb-launcher.apk
OUT=ci-out/smoke
mkdir -p "$OUT"
: > "$OUT/result.txt"

note() { echo "$*" | tee -a "$OUT/result.txt"; }
shot() { adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || note "screenshot $1 failed"; }
tap() { adb shell input tap "$1" "$2"; sleep 1.2; }
# Brings the launcher to the front the way the Home button does, which also resets it.
go_home() { adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$PKG/.LauncherActivity" > /dev/null 2>&1; }
top_activity() { adb shell dumpsys activity activities 2>/dev/null | tr -d '\r' | grep -m1 -E 'topResumedActivity|mResumedActivity' || true; }

adb logcat -c || true
adb shell settings put secure immersive_mode_confirmations confirmed || true

if ! adb install -r "$APK" > "$OUT/install.txt" 2>&1; then
  note "install=failed"
  cat "$OUT/install.txt"
  exit 0
fi
note "install=ok"

adb shell am start -W -n "$PKG/.LauncherActivity" > "$OUT/start.txt" 2>&1 || true
sleep 6
shot 01-first-start

# The launcher logs where its parts are, in pixels. Everything below taps by those numbers.
LINE="$(adb logcat -d -s ThumbLauncher:I | tr -d '\r' | grep 'metrics ' | tail -1)"
note "metrics_line=${LINE:-missing}"
val() { echo "$LINE" | tr ' ' '\n' | sed -n "s/^$1=//p" | tail -1; }
SW_L=$(val switchLeft); SW_T=$(val switchTop); SW_W=$(val switchW); SW_H=$(val switchH)
HX=$(val handleX); HY=$(val handleY); ADDX=$(val addX); SHIFT=$(val shift)
CW=$(val cellW); CH=$(val cellH); GAP=$(val gap); SIDE=$(val side); DOCK=$(val dockTop)
AX0=$(val artX0); AY0=$(val artY0); UNIT=$(val artUnit)

if [ -z "${SW_L:-}" ] || [ -z "${UNIT:-}" ]; then
  note "metrics=missing"
  adb logcat -d > "$OUT/logcat.txt" 2>&1 || true
  exit 0
fi

# Artboard point to screen pixels.
ax() { echo $(( AX0 + $1 * UNIT / 1000 )); }
ay() { echo $(( AY0 + $1 * UNIT / 1000 )); }
seg() { echo $(( SW_L + SW_W * (2 * $1 + 1) / 6 )); }
SW_Y=$(( SW_T + SW_H / 2 ))

# The first start offers to become the home app; say "not now" with Back.
adb shell input keyevent KEYCODE_BACK; sleep 1.2
shot 02-cloud

tap "$(seg 1)" "$SW_Y"; shot 03-fan
# Spin the wheel: drag along the outer arc.
adb shell input swipe "$(ax 110)" "$(ay 640)" "$(ax 200)" "$(ay 480)" 400; sleep 1.5
shot 04-fan-spun
tap "$(seg 2)" "$SW_Y"; shot 05-column
adb shell input swipe "$(ax 200)" "$(ay 500)" "$(ax 200)" "$(ay 780)" 300; sleep 1.5
shot 06-column-scrolled
# First letter on the strip.
tap "$(ax 392)" "$(ay 850)"; shot 07-column-letter
tap "$(seg 0)" "$SW_Y"
# Drag the cloud towards the thumb.
adb shell input swipe "$(ax 120)" "$(ay 420)" "$(ax 220)" "$(ay 560)" 400; sleep 1.2
shot 08-cloud-dragged
go_home; sleep 1

# Widgets: pull the dock down, then hold the battery tile and move it one row down.
tap "$HX" "$HY"; shot 09-dock-pulled
BX=$(( SIDE + 2 * (CW + GAP) + CW / 2 ))
BY=$(( DOCK + CH / 2 + SHIFT ))
adb shell input draganddrop "$BX" "$BY" "$BX" "$(( BY + 2 * (CH + GAP) ))" 1500; sleep 1.5
shot 10-widget-moved
# Add-widget picker.
tap "$ADDX" "$(( HY + SHIFT ))"; shot 11-widget-picker
adb shell input keyevent KEYCODE_BACK; sleep 1
tap "$HX" "$(( HY + SHIFT ))"; shot 12-dock-closed

# Search from the cloud's search bubble, type, and open the best match.
tap "$(ax 336)" "$(ay 594)"; sleep 1
adb shell input text "set"; sleep 1.5
shot 13-search
adb shell input keyevent KEYCODE_ENTER; sleep 3
note "after_search=$(top_activity)"
shot 14-after-search
go_home; sleep 2

# Open the most used app by tapping the biggest bubble.
tap "$(ax 249)" "$(ay 600)"; sleep 3
note "after_tap=$(top_activity)"
shot 15-app-opened
go_home; sleep 2

# Long press on an app: its menu. Long press on empty space: the launcher's menu.
adb shell input swipe "$(ax 306)" "$(ay 513)" "$(ax 306)" "$(ay 513)" 900; sleep 1.2
shot 16-app-menu
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input swipe "$(ax 330)" "$(ay 800)" "$(ax 330)" "$(ay 800)" 900; sleep 1.2
shot 17-options-menu
adb shell input keyevent KEYCODE_BACK; sleep 1
shot 18-end

# ---- a real widget from another app: add it, move it, remove it ----------------------------
W=$(val w); H=$(val h); ROWS=$(val rows)

# Finds something on screen by its text and taps the middle of it.
tap_text() {
  adb shell uiautomator dump /sdcard/window.xml > /dev/null 2>&1 || return 1
  local b
  b=$(adb shell cat /sdcard/window.xml 2>/dev/null | tr '>' '\n' | grep -i "text=\"$1\"" | head -1 \
      | sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p')
  [ -z "$b" ] && return 1
  # shellcheck disable=SC2086
  set -- $b
  tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
}
# What the launcher last logged about its dock, e.g. "dock clock@0,0:2x2 app@2,0:2x2".
dock_line() { adb logcat -d -s ThumbLauncher:I | tr -d '\r' | grep ': dock' | tail -1 | sed 's/.*: dock/dock/'; }
# Middle of the hosted widget, in screen pixels, with the dock pulled down.
app_centre() {
  local cell c r w h
  cell=$(dock_line | tr ' ' '\n' | grep '^app@' | tail -1)
  [ -z "$cell" ] && return 1
  c=$(echo "$cell" | sed 's/app@\([0-9]*\),.*/\1/'); r=$(echo "$cell" | sed 's/app@[0-9]*,\([0-9]*\):.*/\1/')
  w=$(echo "$cell" | sed 's/.*:\([0-9]*\)x.*/\1/'); h=$(echo "$cell" | sed 's/.*x\([0-9]*\)$/\1/')
  echo "$(( SIDE + c * (CW + GAP) + (w * CW + (w - 1) * GAP) / 2 )) $(( DOCK + r * (CH + GAP) + (h * CH + (h - 1) * GAP) / 2 + SHIFT )) $r $h"
}

tap "$HX" "$HY"
tap "$ADDX" "$(( HY + SHIFT ))"
PICKED=""
for name in "Digital" "Analog" "Chrome search"; do
  if tap_text "$name"; then PICKED="$name"; break; fi
  adb shell input swipe "$(( W / 2 ))" "$(( H * 80 / 100 ))" "$(( W / 2 ))" "$(( H * 62 / 100 ))" 300; sleep 1
  if tap_text "$name"; then PICKED="$name"; break; fi
done
note "widget_picked=${PICKED:-none}"
sleep 2
shot 19-widget-permission
# Android asks once whether this launcher may create widgets.
tap_text "Create" || tap_text "Allow" || tap_text "OK" || true
sleep 3
shot 20-widget-added
note "after_add=$(dock_line)"

if C=$(app_centre); then
  # shellcheck disable=SC2086
  set -- $C
  if [ $(( $3 + $4 )) -lt "$ROWS" ]; then TO=$(( $2 + CH + GAP )); else TO=$(( $2 - CH - GAP )); fi
  adb shell input draganddrop "$1" "$2" "$1" "$TO" 1500; sleep 1.5
  shot 21-real-widget-moved
  note "after_move=$(dock_line)"
  if C=$(app_centre); then
    # shellcheck disable=SC2086
    set -- $C
    GRID_BOTTOM=$(( DOCK + ROWS * CH + (ROWS - 1) * GAP ))
    adb shell input draganddrop "$1" "$2" "$(( W / 2 ))" "$(( GRID_BOTTOM + SIDE * 17 / 20 + SHIFT ))" 1500; sleep 1.5
    shot 22-real-widget-removed
    note "after_remove=$(dock_line)"
  fi
else
  note "real_widget=not_added"
fi
tap "$HX" "$(( HY + SHIFT ))"
shot 23-dock-closed-again

# ---- the other hand: everything mirrors ------------------------------------------------------
adb shell input swipe "$(ax 330)" "$(ay 800)" "$(ax 330)" "$(ay 800)" 900; sleep 1.2
if tap_text "Use with the left hand"; then
  sleep 1.5
  shot 24-left-cloud
  tap "$(seg 1)" "$SW_Y"; shot 25-left-fan
  tap "$(seg 2)" "$SW_Y"; shot 26-left-column
  tap "$(seg 0)" "$SW_Y"
  LX=$(( W - $(ax 330) ))
  adb shell input swipe "$LX" "$(ay 800)" "$LX" "$(ay 800)" 900; sleep 1.2
  tap_text "Use with the right hand" && note "left_hand=switched_and_back" || note "left_hand=stuck_on_left"
  sleep 1
else
  note "left_hand=menu_not_found"
  adb shell input keyevent KEYCODE_BACK; sleep 1
fi
shot 27-end

adb logcat -d > "$OUT/logcat.txt" 2>&1 || true
grep -n -A 25 -E "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt" > "$OUT/crashes.txt" || true
if grep -q "Process: $PKG" "$OUT/crashes.txt" 2>/dev/null || grep -q "ANR in $PKG" "$OUT/crashes.txt" 2>/dev/null; then
  note "crash=yes"
else
  note "crash=no"
fi
adb shell pidof "$PKG" > /dev/null 2>&1 && note "process=alive" || note "process=gone"
grep -E "ThumbLauncher|ThumbApps|ThumbDock|ThumbClock|ThumbBattery" "$OUT/logcat.txt" | tail -200 > "$OUT/own-log.txt" || true
# The full log is large; the app's own lines and any crashes are what matter.
tail -c 400000 "$OUT/logcat.txt" > "$OUT/logcat-tail.txt" && rm "$OUT/logcat.txt"
exit 0
