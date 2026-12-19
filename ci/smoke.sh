#!/usr/bin/env bash
# Installs the freshly built APK on the emulator, drives the launcher the way a thumb would and
# saves screenshots plus the log. It never fails the build by itself: what it saw is written to
# ci-out/smoke/result.txt so the results can be read afterwards. Each "name=value" line there is
# one thing that was checked against what the launcher itself logged or what Android reports.
set -u

PKG=com.dimitrisnismo.thumb
APK=ci-out/thumb-launcher.apk
OUT=ci-out/smoke
mkdir -p "$OUT"
: > "$OUT/result.txt"

note() { echo "$*" | tee -a "$OUT/result.txt"; }
shot() { adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || note "screenshot $1 failed"; }
tap() { adb shell input tap "$1" "$2"; sleep 1.2; }
hold() { adb shell input swipe "$1" "$2" "$1" "$2" 900; sleep 1.3; }
back() { adb shell input keyevent KEYCODE_BACK; sleep 1; }
# Brings the launcher to the front the way the Home button does, which also resets it.
go_home() { adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$PKG/.LauncherActivity" > /dev/null 2>&1; sleep 1.5; }
top_activity() { adb shell dumpsys activity activities 2>/dev/null | tr -d '\r' | grep -m1 -E 'topResumedActivity|mResumedActivity' | sed 's/^ *//' || true; }
# The launcher's own log lines, and the last one that matches.
own() { adb logcat -d -s ThumbLauncher:I | tr -d '\r'; }
last() { own | grep -- "$1" | tail -1 | sed 's/.*ThumbLauncher: //'; }
count() { own | grep -c -- "$1"; }

# Finds something on screen by its exact text and taps the middle of it.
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
# The same for the first text that matches a pattern (grep syntax).
tap_like() {
  adb shell uiautomator dump /sdcard/window.xml > /dev/null 2>&1 || return 1
  local b
  b=$(adb shell cat /sdcard/window.xml 2>/dev/null | tr '>' '\n' | grep "text=\"$1\"" | head -1 \
      | sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p')
  [ -z "$b" ] && return 1
  # shellcheck disable=SC2086
  set -- $b
  tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
}
# Picks a line of the menu that is open. If the line is not there, says so and closes the menu,
# so that the next step does not land on whatever was left open.
pick() {
  if tap_text "$1"; then sleep 0.8; return 0; fi
  note "menu_line_missing=$1"
  back
  return 1
}
# Every text on screen right now, one per line.
texts() {
  adb shell uiautomator dump /sdcard/window.xml > /dev/null 2>&1 || return 1
  adb shell cat /sdcard/window.xml 2>/dev/null | tr '>' '\n' | sed -n 's/.* text="\([^"]*\)".*/\1/p' | grep -v '^$'
}

# One value of the launcher's last "metrics" line, and all of them into variables.
LINE=""
val() { echo "$LINE" | tr ' ' '\n' | sed -n "s/^$1=//p" | tail -1; }
read_metrics() {
  LINE="$(last ': metrics ')"
  W=$(val w); H=$(val h); ROWS=$(val rows)
  BARY=$(val barY); FARX=$(val farX); SEARCHX=$(val searchX); APPSX=$(val appsX); TABSEARCHX=$(val tabSearchX)
  HX=$(val handleX); HY=$(val handleY); ADDX=$(val addX); SHIFT=$(val shift)
  CW=$(val cellW); CH=$(val cellH); GAP=$(val gap); SIDE=$(val side); DOCK=$(val dockTop)
  AX0=$(val artX0); AY0=$(val artY0); UNIT=$(val artUnit); LEFT=$(val left)
  # A spot of the home screen with nothing on it in any layout: far from the thumb, above the apps.
  if [ "${LEFT:-0}" = "1" ]; then EX=$(( W * 90 / 100 )); else EX=$(( W * 10 / 100 )); fi
  EY=$(( H * 45 / 100 ))
}
# The same for its "cloud" line: the places of the home screen's cluster and the sheet of all apps.
CLINE=""
cval() { echo "$CLINE" | tr ' ' '\n' | sed -n "s/^$1=//p" | tail -1; }
read_cloud() {
  CLINE="$(last ': cloud ')"
  PLACES=$(cval places)
  SHEETTOP=$(cval sheetTop); CELLX=$(cval cellX); CELLY=$(cval cellY); STEPX=$(cval stepX); STEPY=$(cval stepY)
  VIEWB=$(cval viewBottom); RAILX=$(cval railX); RAILF=$(cval railFirstY); RAILL=$(cval railLastY)
  LETTERS=$(cval letters); COUNT=$(cval count); MAXS=$(cval maxScroll)
}
# Screen pixels of the n-th place of the home screen (1 is the easiest), and of the n-th app of
# the sheet (0 is the first) while its rows are at their start.
px() { echo "$PLACES" | tr ';' '\n' | sed -n "${1}p" | cut -d, -f1; }
py() { echo "$PLACES" | tr ';' '\n' | sed -n "${1}p" | cut -d, -f2; }
cell_x() { echo $(( CELLX + ($1 % 4) * STEPX )); }
cell_y() { echo $(( CELLY + ($1 / 4) * STEPY )); }
# The home screen's entries, one per line, from its last "home" line; and which place holds the shortcut (marked *).
home_names() { last ': home ' | sed 's/^home //; s/ menu=.*//; s/^\[//; s/\]$//' | sed 's/\] \[/\n/g'; }
star_place() { home_names | grep -n '\*$' | head -1 | cut -d: -f1; }
# Android may stop a launcher at any moment to free memory. What it shows when it comes back must be
# what it showed before. "$1" names what is being checked.
cold_start() {
  local before lines
  before=$(last ': home ' | sed 's/ menu=.*//')
  lines=$(count ': home \[')
  adb shell am force-stop "$PKG"; sleep 1.5
  adb shell input keyevent KEYCODE_HOME; sleep 5
  if [ "$(count ': home \[')" -gt "$lines" ] && [ "$(last ': home ' | sed 's/ menu=.*//')" = "$before" ]; then
    note "restart_$1=same"
  else
    note "restart_$1=DIFFERENT before=[$before] after=[$(last ': home ' | sed 's/ menu=.*//')] lines=$lines->$(count ': home \[')"
  fi
}
# The settings sheet, the way a person gets to it: by the launcher's own icon among the apps (this
# is that tap), or by holding an empty spot of the home screen. Rows further down are found by scrolling.
open_settings() {
  adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$PKG/.LauncherActivity" > /dev/null 2>&1
  sleep 2
}
settings_by_hold() { hold "$EX" "$EY"; pick "Launcher settings"; sleep 0.6; }
in_sheet() {
  local i
  for i in 1 2 3 4 5 6 7; do
    tap_text "$1" && return 0
    adb shell input swipe "$MIDX" "$(( H * 84 / 100 ))" "$MIDX" "$(( H * 60 / 100 ))" 350; sleep 0.9
  done
  return 1
}
# Where the first slider on screen is: "left top right bottom".
seek_bounds() {
  adb shell uiautomator dump /sdcard/window.xml > /dev/null 2>&1 || return 1
  adb shell cat /sdcard/window.xml 2>/dev/null | tr '>' '\n' | grep 'class="android.widget.SeekBar"' | head -1 \
      | sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p'
}
# A finger that goes down, rests until the app under it lifts, carries it to another spot and lets go.
carry() {
  adb shell input motionevent DOWN "$1" "$2"; sleep 1.0
  adb shell input motionevent MOVE "$(( ($1 * 2 + $3) / 3 ))" "$(( ($2 * 2 + $4) / 3 ))"; sleep 0.15
  adb shell input motionevent MOVE "$(( ($1 + $3 * 2) / 3 ))" "$(( ($2 + $4 * 2) / 3 ))"; sleep 0.15
  adb shell input motionevent MOVE "$3" "$4"; sleep 0.5
  [ -n "${5:-}" ] && shot "$5"
  adb shell input motionevent UP "$3" "$4"; sleep 1.2
}
# How many places of the home screen hold something else in the second list than in the first.
changed_places() {
  local n=0 i=1 a b
  while :; do
    a=$(echo "$1" | sed -n "${i}p"); b=$(echo "$2" | sed -n "${i}p")
    [ -z "$a" ] && [ -z "$b" ] && break
    [ "$a" != "$b" ] && n=$(( n + 1 ))
    i=$(( i + 1 ))
  done
  echo "$n"
}
# The place (1 is the first) of the n-th entry of the second list that the first list did not have.
new_place() {
  local i=1 seen=0 b
  while :; do
    b=$(echo "$2" | sed -n "${i}p")
    [ -z "$b" ] && break
    if ! echo "$1" | grep -qxF -- "$b"; then
      seen=$(( seen + 1 ))
      if [ "$seen" = "$3" ]; then echo "$i"; return 0; fi
    fi
    i=$(( i + 1 ))
  done
  return 1
}
# A finger with real timing. "input swipe" waits for the app after every touch, so on this emulator
# its touches come too far apart to ever count as a flick; this sends them on a clock, as a touch
# screen does (see ci/pinhelper, Finger). Arguments: x1 y1 x2 y2 moveMs [restMs].
FINGER_APK=/data/local/tmp/thumb-finger.apk
finger() {
  adb shell "CLASSPATH=$FINGER_APK app_process /system/bin com.dimitrisnismo.thumb.pinhelper.Finger swipe $*" 2>&1 | tr -d '\r' | grep 'finger:' | tail -2 | tr '\n' ' '
}
# One stroke of that finger over the rows of the open sheet, and everything the launcher logged
# about its rows because of it: the speed at the lift, and where a fling (or the drag) left them.
# Arguments: a name for the result, y from, y to, moveMs [restMs].
flick() {
  local b
  b=$(count ': sheet ')
  note "$1 finger=$(finger "$MIDX" "$2" "$MIDX" "$3" "$4" "${5:-0}")"
  sleep 3.5
  note "$1 rows=$(own | grep ': sheet ' | tail -n +"$(( b + 1 ))" | sed 's/.*ThumbLauncher: //' | tr '\n' '|')"
}
crash_check() {
  adb logcat -d > "$OUT/$1-logcat.txt" 2>&1 || true
  grep -n -A 25 -E "FATAL EXCEPTION|ANR in $PKG" "$OUT/$1-logcat.txt" > "$OUT/$1-crashes.txt" || true
  if grep -q -E "Process: $PKG|ANR in $PKG" "$OUT/$1-crashes.txt" 2>/dev/null; then
    note "$1_crash=yes"
  else
    note "$1_crash=no"
  fi
  grep -E "ThumbLauncher|ThumbApps|ThumbDock" "$OUT/$1-logcat.txt" | tail -150 > "$OUT/$1-own-log.txt" || true
  rm -f "$OUT/$1-logcat.txt"
}

adb logcat -c || true
adb shell settings put secure immersive_mode_confirmations confirmed || true
# SMOKE_ONLY=flick runs only the part about flicking the list of apps (see the workflow).
ONLY="${SMOKE_ONLY:-}"

# ---- an update over the first version (0.1.1) keeps what that version had saved -------------------
OLD=ci/fixtures/thumb-launcher-0.1.1.apk
if [ -f "$OLD" ] && [ -z "$ONLY" ]; then
  if adb install -r "$OLD" > "$OUT/install-old.txt" 2>&1; then
    adb shell am start -W -n "$PKG/.LauncherActivity" > /dev/null 2>&1 || true
    sleep 6
    back    # its offer to become the home app: not now
    LINE="$(last ': metrics ')"
    SW_L=$(val switchLeft); SW_T=$(val switchTop); SW_W=$(val switchW); SW_H=$(val switchH)
    OHX=$(val handleX); OHY=$(val handleY); OSHIFT=$(val shift)
    OCW=$(val cellW); OCH=$(val cellH); OGAP=$(val gap); OSIDE=$(val side); ODOCK=$(val dockTop)
    if [ -n "${SW_L:-}" ] && [ -n "${OHX:-}" ]; then
      # That version chose its layout with a switch at the bottom: take the fan (the middle of three).
      # Then pull the widgets down and move the battery tile two rows lower.
      tap "$(( SW_L + SW_W / 2 ))" "$(( SW_T + SW_H / 2 ))"
      tap "$OHX" "$OHY"
      OBX=$(( OSIDE + 2 * (OCW + OGAP) + OCW / 2 ))
      OBY=$(( ODOCK + OCH / 2 + OSHIFT ))
      adb shell input draganddrop "$OBX" "$OBY" "$OBX" "$(( OBY + 2 * (OCH + OGAP) ))" 1500; sleep 1.5
      shot 00a-first-version
      tap "$OHX" "$(( OHY + OSHIFT ))"
      note "first_version=fan chosen, battery tile moved"
    else
      note "first_version=metrics_missing"
    fi
    sleep 2
    if adb install -r "$APK" > "$OUT/install-update.txt" 2>&1; then
      adb shell am start -W -n "$PKG/.LauncherActivity" > /dev/null 2>&1 || true
      sleep 6
      shot 00b-after-update
      note "update_dock=$(own | grep ': dock' | tail -1 | sed 's/.*: dock/dock/')"
      note "update_home=$(last ': home ')"
      back    # the welcome, new since that version: not now
      read_metrics
      if [ -n "${FARX:-}" ] && [ -n "${BARY:-}" ]; then
        # Changing one setting makes the launcher log all of them: the layout must still be the fan.
        MIDX=$(( W / 2 ))
        settings_by_hold
        tap_text "Left hand" && sleep 1.5
        shot 00c-after-update-settings
        note "update_settings=$(last ': setting ')"
        back
      else
        note "update_settings=launcher_did_not_start"
      fi
      adb shell pidof "$PKG" > /dev/null 2>&1 && note "update_process=alive" || note "update_process=gone"
    else
      note "update_install=failed"
    fi
    crash_check update
  else
    note "first_version_install=failed"
  fi
  adb shell am force-stop "$PKG" > /dev/null 2>&1 || true
  sleep 1.5
  adb logcat -c || true
fi

# ---- an update over the last version that was handed out (0.2.10): what its user will go through ----
# That version is set up first the way a phone has it: it is the home app, two apps are in a
# folder, an app's shortcut is on the home screen, and one app is pinned from its menu.
PREV=ci/fixtures/thumb-launcher-0.2.10.apk
if [ -f "$PREV" ] && [ -z "$ONLY" ]; then
  adb uninstall "$PKG" > /dev/null 2>&1 || true
  if adb install -r "$PREV" > "$OUT/install-prev.txt" 2>&1; then
    adb shell cmd package set-home-activity "$PKG/.LauncherActivity" > /dev/null 2>&1 || true
    adb shell input keyevent KEYCODE_HOME; sleep 6
    back    # its welcome: not now
    LINE="$(last ': metrics ')"
    PAX0=$(val artX0); PAY0=$(val artY0); PUNIT=$(val artUnit); PAPPSX=$(val appsX); PBARY=$(val barY)
    if [ -n "${PAX0:-}" ] && [ -n "${PUNIT:-}" ]; then
      pax() { echo $(( PAX0 + $1 * PUNIT / 1000 )); }
      pay() { echo $(( PAY0 + $1 * PUNIT / 1000 )); }
      note "last_version_first_home=$(last ': home ' | sed 's/ menu=.*//')"
      # Its third and fourth places go into a folder.
      hold "$(pax 192)" "$(pay 687)"
      if tap_text "Add to folder"; then
        sleep 1
        adb shell input text "Fun"; sleep 1
        tap_text "Create" || true
        sleep 1.5
        hold "$(pax 288)" "$(pay 687)"
        if tap_text "Add to folder"; then sleep 0.8; tap_like "[^\"]*Fun" || true; sleep 1.2; else back; fi
      else
        back
      fi
      # A shortcut of the app in its second place.
      hold "$(pax 306)" "$(pay 513)"
      if tap_text "Pin a shortcut"; then
        sleep 1
        texts > "$OUT/prev-shortcuts-texts.txt" 2>/dev/null || true
        POWN=$(sed -n '2p' "$OUT/prev-shortcuts-texts.txt")
        { [ -n "$POWN" ] && tap_text "$POWN"; } || back
        sleep 1.5
      else
        back
      fi
      # One app pinned from its menu of every app.
      tap "$PAPPSX" "$PBARY"; sleep 0.8
      hold "$(pax 132)" "$(pay 525)"
      tap_text "Pin to home" || back
      sleep 1
      adb shell input keyevent KEYCODE_HOME; sleep 1.5
      shot 00d-last-version
      PREV_HOME=$(last ': home ' | sed 's/ menu=.*//')
      note "last_version_home=${PREV_HOME}"
    else
      PREV_HOME=""
      note "last_version=metrics_missing"
    fi
    sleep 2
    if adb install -r "$APK" > "$OUT/install-update2.txt" 2>&1; then
      adb shell input keyevent KEYCODE_HOME; sleep 6
      shot 00e-updated-from-last-version
      texts > "$OUT/news-texts.txt" 2>/dev/null || true
      note "news=$(tr '\n' '|' < "$OUT/news-texts.txt" | cut -c1-200)"
      tap_text "Got it" || back
      sleep 1
      shot 00f-updated-home
      NEW_HOME=$(last ': home ' | sed 's/ menu=.*//')
      note "updated_home=${NEW_HOME}"
      # What stood in its eight places stands there still, in the same order; the new places come after.
      if [ -n "$PREV_HOME" ] && [ "${NEW_HOME#"$PREV_HOME"}" != "$NEW_HOME" ]; then
        note "updated_keeps_places=yes"
      else
        note "updated_keeps_places=NO"
      fi
      read_metrics
      read_cloud
      MIDX=$(( W / 2 ))
      if [ -n "${APPSX:-}" ] && [ -n "${CELLX:-}" ]; then
        # The folder it made opens where it stands, and so does the shortcut.
        UF=$(home_names | grep -n '^Fun:' | head -1 | cut -d: -f1)
        if [ -n "${UF:-}" ]; then
          tap "$(px "$UF")" "$(py "$UF")"; sleep 0.8
          note "updated_folder=$(last ': folder ') (place $UF)"
          shot 00g-updated-folder
          back
        else
          note "updated_folder=none_on_home"
        fi
        US=$(star_place)
        if [ -n "${US:-}" ]; then
          tap "$(px "$US")" "$(py "$US")"; sleep 3
          note "updated_shortcut_opens=$(top_activity) (place $US)"
          adb shell input keyevent KEYCODE_HOME; sleep 2
        else
          note "updated_shortcut=none_on_home"
        fi
        tap "$APPSX" "$BARY"; sleep 0.8
        shot 00h-updated-apps
        note "updated_menu=$(last ': cloud ' | tr ' ' '\n' | grep -E '^(count|maxScroll|letters)=' | tr '\n' ' ')"
        back
        # The settings carried over: nothing in them was touched, so they are as that version left them.
        settings_by_hold
        shot 00i-updated-settings
        tap_text "Left hand" && sleep 1.2
        note "updated_settings=$(last ': setting ')"
        tap_text "Right hand" && sleep 1.2
        back
        cold_start after_update
      else
        note "updated=launcher_did_not_start"
      fi
      adb shell pidof "$PKG" > /dev/null 2>&1 && note "update2_process=alive" || note "update2_process=gone"
    else
      note "update2_install=failed"
    fi
    crash_check update2
  else
    note "last_version_install=failed"
  fi
fi
# ---- an update over 0.3.14, the version in use now: the cluster of eleven becomes a grid ------------
# Each app of the cluster keeps its row and goes to the column it was nearest to; the place it
# lands on is HomeGrid.FROM_CLUSTER. Places are counted from 1 here.
PREV3=ci/fixtures/thumb-launcher-0.3.14.apk
if [ -f "$PREV3" ] && [ -z "$ONLY" ]; then
  adb uninstall "$PKG" > /dev/null 2>&1 || true
  if adb install -r "$PREV3" > "$OUT/install-prev3.txt" 2>&1; then
    adb shell cmd package set-home-activity "$PKG/.LauncherActivity" > /dev/null 2>&1 || true
    adb shell input keyevent KEYCODE_HOME; sleep 6
    back
    sleep 1
    shot 00j-0314-home
    OLD3=$(home_names)
    note "v0314_home=$(echo "$OLD3" | tr '\n' '|')"
    adb logcat -c || true
    if adb install -r "$APK" > "$OUT/install-update3.txt" 2>&1; then
      adb shell input keyevent KEYCODE_HOME; sleep 6
      texts > "$OUT/news3-texts.txt" 2>/dev/null || true
      note "news_0314=$(tr '\n' '|' < "$OUT/news3-texts.txt" | cut -c1-240)"
      shot 00k-0314-news
      tap_text "Got it" || back
      sleep 1
      shot 00l-0314-updated-home
      NEW3=$(home_names)
      note "v0314_updated_home=$(echo "$NEW3" | tr '\n' '|')"
      MAP="10 13 7 6 11 14 8 9 2 3 1"
      i=0; OK3=0; BAD3=""
      for to in $MAP; do
        i=$(( i + 1 ))
        was=$(echo "$OLD3" | sed -n "${i}p")
        [ -z "$was" ] && continue
        now=$(echo "$NEW3" | sed -n "${to}p")
        if [ "$was" = "$now" ]; then OK3=$(( OK3 + 1 )); else BAD3="$BAD3 $i:$was->$to:$now"; fi
      done
      note "v0314_places_kept=$OK3 of $(echo "$OLD3" | grep -c .)${BAD3:+ moved:$BAD3}"
      cold_start after_0314_update
    else
      note "update3_install=failed"
    fi
    crash_check update3
  else
    note "v0314_install=failed"
  fi
fi

# Back to a clean slate: everything below is what a first installation sees, the question about the
# home app included.
adb uninstall "$PKG" > /dev/null 2>&1 || true
sleep 1.5
adb logcat -c || true

# The emulator comes with every animation switched off. The launcher's own motions (the apps coming
# up, tabs sliding, widgets coming down) run at their real speed from here on, as on a phone.
adb shell settings put global animator_duration_scale 1 || true
note "animator_scale=$(adb shell settings get global animator_duration_scale 2>/dev/null | tr -d '\r')"

# An emulator has too few apps to scroll a list of them. Two dozen stand-ins make up the number.
FILLERS=$(ls ci/filler/build/outputs/apk/*/debug/*.apk 2>/dev/null | tr '\n' ' ')
if [ -n "$FILLERS" ]; then
  # shellcheck disable=SC2086
  if ! adb install-multi-package $FILLERS > "$OUT/install-fillers.txt" 2>&1; then
    for f in $FILLERS; do adb install -r "$f" >> "$OUT/install-fillers.txt" 2>&1 || true; done
  fi
  note "stand_in_apps=$(adb shell pm list packages 2>/dev/null | grep -c 'thumb.filler')"
else
  note "stand_in_apps=not_built"
fi

if ! adb install -r "$APK" > "$OUT/install.txt" 2>&1; then
  note "install=failed"
  cat "$OUT/install.txt"
  exit 0
fi
note "install=ok"
HELPER=ci/pinhelper/build/outputs/apk/debug/pinhelper-debug.apk
FINGER=""
if [ -f "$HELPER" ] && adb push "$HELPER" "$FINGER_APK" > /dev/null 2>&1; then FINGER=yes; fi

adb shell am start -W -n "$PKG/.LauncherActivity" > "$OUT/start.txt" 2>&1 || true
sleep 6
shot 01-first-start
texts > "$OUT/01-texts.txt" 2>/dev/null || true
grep -qi "Set as home" "$OUT/01-texts.txt" && note "welcome=shown" || note "welcome=missing"

# The launcher logs where its parts are, in pixels. Everything below taps by those numbers.
LINE="$(last ': metrics ')"
note "metrics_line=${LINE:-missing}"
read_metrics
read_cloud
note "cloud_line=${CLINE:-missing}"

if [ -z "${BARY:-}" ] || [ -z "${UNIT:-}" ] || [ -z "${PLACES:-}" ]; then
  note "metrics=missing"
  adb logcat -d > "$OUT/logcat.txt" 2>&1 || true
  exit 0
fi

# Artboard point to screen pixels (right hand): the Fan and the Column are laid out on it.
ax() { echo $(( AX0 + $1 * UNIT / 1000 )); }
ay() { echo $(( AY0 + $1 * UNIT / 1000 )); }
# Screen x of a tab, from the launcher's last "tabs" line; and the n-th tab there as "id@x".
tab_x() { last ': tabs ' | tr ' ' '\n' | sed -n "s/^$1@//p" | tail -1; }
nth_tab() { last ': tabs ' | tr ' ' '\n' | grep '@' | sed -n "${1}p"; }
MIDX=$(( W / 2 ))
# A cell of the widget dock that holds nothing at first: the last one of the first row.
FREEX=$(( SIDE + 3 * (CW + GAP) + CW / 2 )); FREEY=$(( DOCK + CH / 2 ))

# The first start shows the welcome with the offer to become the home app: accept it the way a person would.
if tap_text "Set as home"; then
  sleep 2
  shot 01b-home-app-question
  texts > "$OUT/role-texts.txt" 2>/dev/null || true
  tap_text "Thumb Launcher" || true
  sleep 0.6
  tap_text "Set as default" || true
  sleep 2
else
  back
fi
HOLDER=$(adb shell cmd role get-role-holders android.app.role.HOME 2>/dev/null | tr -d '\r' | tr '\n' ' ')
note "home_app_after_question=${HOLDER}"
case "$HOLDER" in
  *"$PKG"*) ;;
  *)
    # The question went another way on this system image; set it the way the system setting does.
    back
    adb shell cmd package set-home-activity "$PKG/.LauncherActivity" > "$OUT/set-home.txt" 2>&1 || true
    note "home_app=set_by_command"
    ;;
esac
adb shell input keyevent KEYCODE_HOME; sleep 2
note "home_key_goes_to=$(top_activity)"
# The screen opened from the icon and the one the system starts as Home must not both stay alive.
instances() { adb shell dumpsys activity activities 2>/dev/null | tr -d '\r' | grep -E 'Hist +#[0-9]+: ActivityRecord' | grep -c "$PKG/.LauncherActivity"; }
sleep 1
note "instances_after_home=$(instances) takeovers=$(count 'takes over')"
shot 02-home
note "home_line=$(last ': home ')"

if [ "$ONLY" = "flick" ]; then
  # Flicks of the list of apps, by a finger with real timing: several speeds, both ways, and what
  # the launcher logged about each lift and each fling.
  tap "$APPSX" "$BARY"; sleep 1
  read_cloud
  if [ -n "$FINGER" ]; then
    flick up_110 "$(( VIEWB - 200 ))" "$(( VIEWB - 700 ))" 110
    shot f1-after-flick-up
    flick down_110 "$(( VIEWB - 700 ))" "$(( VIEWB - 200 ))" 110
    tap "$RAILX" "$RAILF"
    flick up_60 "$(( VIEWB - 200 ))" "$(( VIEWB - 600 ))" 60
    tap "$RAILX" "$RAILF"
    flick up_250 "$(( VIEWB - 200 ))" "$(( VIEWB - 700 ))" 250
    tap "$RAILX" "$RAILF"
    flick up_slow_800 "$(( VIEWB - 200 ))" "$(( VIEWB - 500 ))" 800
    tap "$RAILX" "$RAILF"
    flick up_then_rest "$(( VIEWB - 200 ))" "$(( VIEWB - 700 ))" 300 500
    tap "$RAILX" "$RAILL"
    flick down_from_end_110 "$(( VIEWB - 800 ))" "$(( VIEWB - 300 ))" 110
    shot f2-after-flick-down-from-end
    tap "$RAILX" "$RAILF"
    # The same with the command every check used so far, for comparison.
    B=$(count ': sheet ')
    adb shell input swipe "$MIDX" "$(( VIEWB - 200 ))" "$MIDX" "$(( VIEWB - 700 ))" 110; sleep 3
    note "input_swipe_110 rows=$(own | grep ': sheet ' | tail -n +"$(( B + 1 ))" | sed 's/.*ThumbLauncher: //' | tr '\n' '|')"
  else
    note "finger=helper_not_built"
  fi
  adb logcat -d > "$OUT/logcat.txt" 2>&1 || true
  grep -E "ThumbLauncher|ThumbApps|ThumbDock" "$OUT/logcat.txt" | tail -300 > "$OUT/own-log.txt" || true
  grep -n -A 25 -E "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt" > "$OUT/crashes.txt" || true
  tail -400 "$OUT/logcat.txt" > "$OUT/logcat-tail.txt"; rm -f "$OUT/logcat.txt"
  exit 0
fi

# ---- the apps: by the button, by a swipe; their rows, their rail of letters, their tabs ------------
B=$(count 'menu open')
tap "$APPSX" "$BARY"; sleep 0.6
[ "$(count 'menu open')" -gt "$B" ] && note "menu_by_button=opened" || note "menu_by_button=NOT_opened"
read_cloud
note "sheet=$(echo "$CLINE" | tr ' ' '\n' | grep -E '^(sheetTop|count|maxScroll|letters|viewBottom)=' | tr '\n' ' ')"
shot 03-apps
note "tabs_line=$(last ': tabs ')"
# The first app of the sheet opens when tapped.
tap "$(cell_x 0)" "$(cell_y 0)"; sleep 3
note "first_app_of_sheet=$(top_activity)"
adb shell input keyevent KEYCODE_HOME; sleep 2
tap "$APPSX" "$BARY"; sleep 0.8
# Its rows follow the finger: one long drag up.
adb shell input swipe "$MIDX" "$(( VIEWB - 150 ))" "$MIDX" "$(( VIEWB - 750 ))" 900; sleep 1.2
note "rows_dragged=$(last ': sheet ')"
shot 03b-apps-scrolled
# The rail of first letters: its first letter brings the rows back to their start, its last to their end.
if [ "${LETTERS:-0}" -gt 1 ]; then
  tap "$RAILX" "$RAILF"
  note "rail_first_letter=$(last ': sheet ')"
  tap "$RAILX" "$RAILL"
  note "rail_last_letter=$(last ': sheet ')"
  shot 03c-apps-end
  # An app at the very end of the list opens where it is drawn: the last row's first app.
  SLINE=$(last ': sheet ')
  SCROLL=$(echo "$SLINE" | tr ' ' '\n' | sed -n 's/^scroll=//p')
  I=$(( (COUNT - 1) / 4 * 4 ))
  ENDY=$(( $(cell_y "$I") - ${SCROLL:-0} ))
  if [ -n "${SCROLL:-}" ] && [ "$SCROLL" -gt 0 ] && [ "$ENDY" -gt "$SHEETTOP" ] && [ "$ENDY" -lt "$VIEWB" ]; then
    tap "$(cell_x "$I")" "$ENDY"; sleep 3
    note "app_at_the_end=$(top_activity) (app $I of $COUNT, scrolled $SCROLL)"
    adb shell input keyevent KEYCODE_HOME; sleep 2
    tap "$APPSX" "$BARY"; sleep 0.8
  else
    note "app_at_the_end=not_in_view (y=$ENDY, $SLINE)"
  fi
  # A finger that slides along the rail is caught half way for the picture.
  adb shell input motionevent DOWN "$RAILX" "$RAILL"; sleep 0.3
  adb shell input motionevent MOVE "$RAILX" "$(( (RAILF + RAILL) / 2 ))"; sleep 0.5
  shot 03d-apps-rail
  adb shell input motionevent UP "$RAILX" "$(( (RAILF + RAILL) / 2 ))"; sleep 0.8
  note "rail_half_way=$(last ': sheet ')"
  tap "$RAILX" "$RAILF"
fi
# A flick carries the rows on by themselves, as in every list, the faster the farther; a finger
# that stops before it lifts leaves them where it stopped. Both need touches with real timing.
if [ -n "$FINGER" ]; then
  flick flick_up_fast "$(( VIEWB - 200 ))" "$(( VIEWB - 700 ))" 110
  shot 03e-apps-flicked
  flick flick_down_fast "$(( VIEWB - 700 ))" "$(( VIEWB - 200 ))" 110
  tap "$RAILX" "$RAILF"
  flick flick_up_gentle "$(( VIEWB - 200 ))" "$(( VIEWB - 700 ))" 250
  tap "$RAILX" "$RAILF"
  flick moved_then_rested "$(( VIEWB - 200 ))" "$(( VIEWB - 700 ))" 300 500
  tap "$RAILX" "$RAILF"
else
  note "finger=helper_not_built"
fi
# The second and third tabs (the first is "all"); the line is logged again after each pick.
T=$(nth_tab 2)
if [ -n "${T:-}" ]; then
  tap "${T#*@}" "$BARY"
  note "tab_2(${T%@*})=$(last ': home ' | sed 's/.* menu=/menu=/')"
  shot 04-tab-second
fi
T=$(nth_tab 3)
if [ -n "${T:-}" ]; then
  tap "${T#*@}" "$BARY"
  note "tab_3(${T%@*})=$(last ': home ' | sed 's/.* menu=/menu=/')"
  shot 05-tab-third
fi
ALLX=$(tab_x all); [ -n "${ALLX:-}" ] && tap "$ALLX" "$BARY"
B=$(count 'menu closed')
tap "$FARX" "$BARY"; sleep 0.6
[ "$(count 'menu closed')" -gt "$B" ] && note "menu_close_button=closed" || note "menu_close_button=NOT_closed"

B=$(count 'menu open')
adb shell input swipe "$MIDX" "$(( H * 80 / 100 ))" "$MIDX" "$(( H * 55 / 100 ))" 180; sleep 1.5
[ "$(count 'menu open')" -gt "$B" ] && note "swipe_up=opened_menu" || note "swipe_up=NOT_opened ($(last 'gesture '))"
shot 07-apps-by-swipe
# With the apps open: sideways turns the tab (left is the next one), and a short pull on the bar closes.
LX=$(( W * 75 / 100 )); RX=$(( W * 28 / 100 )); SY=$(( CELLY + STEPY * 2 ))
adb shell input swipe "$LX" "$SY" "$RX" "$SY" 160; sleep 1.2
note "menu_swipe_left=$(last ': home ' | sed 's/.* menu=/menu=/')"
shot 07b-tab-by-swipe
adb shell input swipe "$LX" "$SY" "$RX" "$SY" 160; sleep 1.2
note "menu_swipe_left_again=$(last ': home ' | sed 's/.* menu=/menu=/')"
# Right is set to go home (as it comes): over the open apps it closes them instead of turning back a tab.
B=$(count 'menu closed')
adb shell input swipe "$RX" "$SY" "$LX" "$SY" 160; sleep 1.2
note "menu_swipe_right_goes_home=$([ "$(count 'menu closed')" -gt "$B" ] && echo yes || echo NO) $(last 'gesture gRight')"
shot 07b2-right-went-home
tap "$APPSX" "$BARY"; sleep 0.8
# A drag that sets off upwards still moves the rows and turns nothing.
adb shell input swipe "$MIDX" "$(( VIEWB - 200 ))" "$(( MIDX + 60 ))" "$(( VIEWB - 520 ))" 500; sleep 1.2
note "menu_drag_up_keeps_tab=$(last ': home ' | sed 's/.* menu=/menu=/') / $(last ': sheet ')"
B=$(count 'menu closed')
adb shell input swipe "$MIDX" "$(( BARY - 25 ))" "$MIDX" "$(( BARY + 85 ))" 150; sleep 1.2
[ "$(count 'menu closed')" -gt "$B" ] && note "bar_pull_closes_menu=yes" || note "bar_pull_closes_menu=NO"
tap "$APPSX" "$BARY"; sleep 0.6
B=$(count 'menu closed')
back
[ "$(count 'menu closed')" -gt "$B" ] && note "back_closes_menu=yes" || note "back_closes_menu=NO"
# Pulled down by its handle, the sheet comes away: caught half way, then let go. (The finger goes
# down on the handle, where there is no app to hold: each step of this takes the emulator a while.)
tap "$APPSX" "$BARY"; sleep 0.6
B=$(count 'menu closed')
GRABY=$(( SHEETTOP + 30 ))
adb shell input motionevent DOWN "$MIDX" "$GRABY"; sleep 0.1
adb shell input motionevent MOVE "$MIDX" "$(( GRABY + 150 ))"; sleep 0.1
adb shell input motionevent MOVE "$MIDX" "$(( GRABY + 420 ))"; sleep 0.5
shot 07e-apps-pulled-down
adb shell input motionevent UP "$MIDX" "$(( GRABY + 420 ))"; sleep 1.2
[ "$(count 'menu closed')" -gt "$B" ] && note "pull_down_closes_menu=yes" || note "pull_down_closes_menu=NO"
# A short pull is not enough: it goes back up and stays open.
tap "$APPSX" "$BARY"; sleep 0.6
B=$(count 'menu closed')
adb shell input motionevent DOWN "$MIDX" "$GRABY"; sleep 0.1
adb shell input motionevent MOVE "$MIDX" "$(( GRABY + 60 ))"; sleep 0.1
adb shell input motionevent MOVE "$MIDX" "$(( GRABY + 120 ))"; sleep 0.8
adb shell input motionevent UP "$MIDX" "$(( GRABY + 120 ))"; sleep 1.2
[ "$(count 'menu closed')" -gt "$B" ] && note "short_pull_keeps_menu=NO_it_closed" || note "short_pull_keeps_menu=yes"
# The same pull in one quick stroke over the rows themselves, the way a thumb does it.
B=$(count 'menu closed')
adb shell input swipe "$MIDX" "$(( CELLY + STEPY ))" "$MIDX" "$(( CELLY + STEPY + 520 ))" 220; sleep 1.5
[ "$(count 'menu closed')" -gt "$B" ] && note "quick_pull_over_rows_closes=yes" || note "quick_pull_over_rows_closes=NO"
tap "$APPSX" "$BARY"; sleep 0.6
# A tap beside the sheet (above it, on an empty cell of the widget dock) puts it away.
B=$(count 'menu closed')
tap "$FREEX" "$FREEY"
[ "$(count 'menu closed')" -gt "$B" ] && note "tap_above_closes_menu=yes" || note "tap_above_closes_menu=NO"
adb shell input keyevent KEYCODE_HOME; sleep 1.5

# ---- sideways from the home screen: nothing, until the user gives it something to do ---------------
SY=$(( H * 62 / 100 ))
B=$(count 'gesture ')
BW=$(count ': widgets ')
adb shell input swipe "$LX" "$SY" "$RX" "$SY" 160; sleep 1.2
note "left_does_nothing=$([ "$(count 'gesture ')" -eq "$B" ] && [ "$(count ': widgets ')" -eq "$BW" ] && echo yes || echo "NO $(last 'gesture ')")"
adb shell input swipe "$RX" "$SY" "$LX" "$SY" 160; sleep 1.2
note "right_at_rest=$(last 'gesture gRight')"
# Right beside the widgets brought down: back to the home screen.
tap "$FARX" "$BARY"; sleep 1
adb shell input swipe "$RX" "$(( BARY - 300 ))" "$LX" "$(( BARY - 300 ))" 160; sleep 1.2
note "right_beside_widgets=$(last ': widgets ') / $(last 'gesture gRight')"
# From the very edge of the screen, where Android's Back gesture starts: the launcher gets the stroke.
EY2=$(( BARY - 300 ))
B=$(count 'stroke dir=')
adb shell input swipe 2 "$EY2" "$(( W / 2 ))" "$EY2" 200; sleep 1.2
adb shell input swipe "$(( W - 2 ))" "$EY2" "$(( W / 2 ))" "$EY2" 200; sleep 1.2
note "edge_strokes_reach_launcher=$(( $(count 'stroke dir=') - B )) of 2: $(own | grep 'stroke dir=' | tail -2 | sed 's/.*stroke //' | tr '\n' '|')"
note "edge_strokes_left_home=$(top_activity | grep -c LauncherActivity)"
# The widgets: the round button brings them all the way down, above the bar.
tap "$FARX" "$BARY"; sleep 1
note "button_widgets=$(last ': widgets ')"
shot 07c-widgets-down
# A stroke up beside them takes them back up.
adb shell input swipe "$MIDX" "$(( BARY - 30 ))" "$MIDX" "$(( BARY - 600 ))" 200; sleep 1.2
note "stroke_up_beside_widgets=$(last ': widgets ')"
# Held, the round button is the home screen's menu.
hold "$FARX" "$BARY"
texts > "$OUT/far-hold-texts.txt" 2>/dev/null || true
note "far_button_hold=$(last 'menu of the home screen') $(grep -c -i 'Launcher settings' "$OUT/far-hold-texts.txt")"
shot 07d-round-button-held
back
sleep 0.8
# The apps follow a finger that draws them up: caught half way, let go there, they go back.
B=$(count 'menu drawn back')
adb shell input motionevent DOWN "$MIDX" "$(( BARY - 40 ))"; sleep 0.1
adb shell input motionevent MOVE "$MIDX" "$(( BARY - 120 ))"; sleep 0.1
adb shell input motionevent MOVE "$MIDX" "$(( BARY - 200 ))"; sleep 0.6
shot 07e-apps-following-finger
adb shell input motionevent MOVE "$MIDX" "$(( BARY - 201 ))"; sleep 0.6
adb shell input motionevent UP "$MIDX" "$(( BARY - 201 ))"; sleep 1.2
[ "$(count 'menu drawn back')" -gt "$B" ] && note "short_draw_goes_back=yes" || note "short_draw_goes_back=NO $(last ': menu ')"
# A long one keeps them up.
B=$(count 'menu open')
adb shell input motionevent DOWN "$MIDX" "$(( BARY - 40 ))"; sleep 0.1
adb shell input motionevent MOVE "$MIDX" "$(( BARY - 300 ))"; sleep 0.1
adb shell input motionevent MOVE "$MIDX" "$(( BARY - 700 ))"; sleep 0.6
adb shell input motionevent UP "$MIDX" "$(( BARY - 700 ))"; sleep 1.2
[ "$(count 'menu open')" -gt "$B" ] && note "long_draw_opens=yes" || note "long_draw_opens=NO"
shot 07f-apps-drawn-open
adb shell input keyevent KEYCODE_HOME; sleep 1.5

# ---- swipe down: the notification shade --------------------------------------------------------
adb shell input swipe "$EX" "$EY" "$EX" "$(( EY + H * 12 / 100 ))" 180; sleep 2
SHADE=$(adb shell dumpsys statusbar 2>/dev/null | tr -d '\r' | grep -m2 -iE 'mExpandedVisible|mPanelExpanded|isShadeFullyExpanded|expandedFraction' | tr '\n' ' ' || true)
note "swipe_down=$(last 'gesture gDown') shade=${SHADE:-see screenshot 08}"
shot 08-notifications
adb shell cmd statusbar collapse > /dev/null 2>&1 || true
sleep 1.5

# ---- open an app, search ------------------------------------------------------------------------
tap "$(px 1)" "$(py 1)"; sleep 3
note "after_tap=$(top_activity)"
shot 09-app-opened
adb shell input keyevent KEYCODE_HOME; sleep 2
# A tap on the name under an icon opens it too.
tap "$(px 3)" "$(( $(py 3) + (STEPY * 46 / 88) ))"; sleep 3
note "after_tap_on_name=$(top_activity)"
adb shell input keyevent KEYCODE_HOME; sleep 2

tap "$SEARCHX" "$BARY"; sleep 1
adb shell input text "set"; sleep 1.5
shot 10-search
adb shell input keyevent KEYCODE_ENTER; sleep 3
note "after_search=$(top_activity)"
adb shell input keyevent KEYCODE_HOME; sleep 2

# ---- an app's menu; a folder: make it, fill it, open it, rename it, delete it -------------------
hold "$(px 2)" "$(py 2)"
texts > "$OUT/app-menu-texts.txt" 2>/dev/null || true
note "app_menu=$(tr '\n' '|' < "$OUT/app-menu-texts.txt" | cut -c1-400)"
shot 11-app-menu
if tap_text "Add to folder"; then
  sleep 1
  shot 12-folder-name
  adb shell input text "Fun"; sleep 1
  tap_text "Create" || note "folder_create_button=missing"
  sleep 1.5
  note "folder_made=$(last ': home ')"
  shot 13-home-with-folder
  # A second app joins it.
  hold "$(px 3)" "$(py 3)"
  if tap_text "Add to folder"; then
    sleep 0.8
    shot 14-pick-folder
    tap_like "[^\"]*Fun" || note "folder_in_list=missing"
    sleep 1.2
  fi
  note "folder_filled=$(last ': home ')"
  cold_start with_folder
  # Open it (it stands where its first app was).
  tap "$(px 2)" "$(py 2)"; sleep 0.8
  FLINE=$(last ': folder ')
  note "folder_open=${FLINE}"
  shot 15-folder-open
  fval() { echo "$FLINE" | tr ' ' '\n' | sed -n "s/^$1=//p" | tail -1; }
  FX=$(fval firstX); FY=$(fval firstY); TY=$(fval titleY)
  if [ -n "${FX:-}" ]; then
    # A swipe down over the folder puts it away; then open it again.
    B=$(count 'folder closed')
    adb shell input swipe "$MIDX" "$(( FY - 40 ))" "$MIDX" "$(( FY + 190 ))" 160; sleep 1
    if [ "$(count 'folder closed')" -gt "$B" ]; then
      note "folder_swipe_down=closed"
      tap "$(px 2)" "$(py 2)"; sleep 0.8
    else
      note "folder_swipe_down=NOT_closed"
    fi
    tap "$FX" "$FY"; sleep 3
    note "app_from_folder=$(top_activity)"
    adb shell input keyevent KEYCODE_HOME; sleep 2
    # Its name opens the folder's own menu.
    tap "$(px 2)" "$(py 2)"; sleep 0.8
    tap "$MIDX" "$TY"
    shot 16-folder-menu
    if tap_text "Rename"; then
      sleep 1
      adb shell input text "Play"; sleep 1
      tap_text "Save" || note "rename_save_button=missing"
      sleep 1.5
      note "folder_renamed=$(last ': home ')"
      shot 17-folder-renamed
    fi
    back
  fi
  # Hold the folder itself: delete it; its apps come back.
  hold "$(px 2)" "$(py 2)"
  shot 18-folder-hold-menu
  pick "Delete folder"
  note "folder_deleted=$(last ': home ')"
else
  note "add_to_folder=missing_from_menu"
  back
fi

# ---- apps added to the home screen from the sheet, carried, and removed: nothing else moves ----------
H0=$(home_names)
tap "$APPSX" "$BARY"; sleep 0.8
hold "$(cell_x 16)" "$(cell_y 16)"
shot 19-sheet-app-menu
if pick "Add to home"; then
  note "added=$(last ': home ')"
  # A second one, the next in the list.
  hold "$(cell_x 17)" "$(cell_y 17)"
  pick "Add to home"
  adb shell input keyevent KEYCODE_HOME; sleep 2
  H1=$(home_names)
  note "added_two=$(last ': home ')"
  # Each took the place of the app that made room for it; every other app is where it was.
  note "added_two_changed_places=$(changed_places "$H0" "$H1") (2 expected)"
  shot 20-added
  A1=$(new_place "$H0" "$H1" 1 || true); A2=$(new_place "$H0" "$H1" 2 || true)
  note "added_places=${A1:-none} ${A2:-none}"
  if [ -n "${A1:-}" ] && [ -n "${A2:-}" ]; then
    # What is on the home screen can be removed from it; that is all its menu says about the home screen.
    hold "$(px "$A2")" "$(py "$A2")"
    shot 20b-added-app-menu
    texts > "$OUT/pinned-menu-texts.txt" 2>/dev/null || true
    note "added_menu=$(tr '\n' '|' < "$OUT/pinned-menu-texts.txt" | cut -c1-300)"
    back
    cold_start with_added
    # Carried to the first place, it changes places with the app there; two places differ, no more.
    carry "$(px "$A2")" "$(py "$A2")" "$(px 1)" "$(py 1)"
    H2=$(home_names)
    note "added_carried_to_first=$(last ': home ' | sed 's/ menu=.*//')"
    note "added_carried_changed_places=$(changed_places "$H1" "$H2") (2 expected)"
    cold_start with_added_carried
    carry "$(px 1)" "$(py 1)" "$(px "$A2")" "$(py "$A2")"
    note "added_carried_back_changed_places=$(changed_places "$H1" "$(home_names)") (0 expected)"
    # Removed in the order they came, the two apps that had made room come back to their own places.
    hold "$(px "$A1")" "$(py "$A1")"
    pick "Remove from home"
    hold "$(px "$A2")" "$(py "$A2")"
    pick "Remove from home"
    note "removed=$(last ': home ')"
    note "removed_changed_places=$(changed_places "$H0" "$(home_names)") (0 expected)"
  fi
else
  adb shell input keyevent KEYCODE_HOME; sleep 2
fi
# One of the most used apps is removed from the home screen: the next most used comes in its place
# and nothing else moves. It stays away after a restart. Added again, it is back where it was.
H0=$(home_names)
GONE=$(echo "$H0" | sed -n '4p')
hold "$(px 4)" "$(py 4)"
if pick "Remove from home"; then
  H1=$(home_names)
  note "removed_most_used($GONE)=$(last ': home ' | sed 's/ menu=.*//')"
  note "removed_most_used_changed_places=$(changed_places "$H0" "$H1") (1 expected) still_there=$(echo "$H1" | grep -cxF -- "$GONE")"
  cold_start with_app_removed
  # In the sheet it is where it always is (the fourth of the list on this emulator: Camera).
  tap "$APPSX" "$BARY"; sleep 0.8
  hold "$(cell_x 3)" "$(cell_y 3)"
  texts > "$OUT/readd-texts.txt" 2>/dev/null || true
  if pick "Add to home"; then
    adb shell input keyevent KEYCODE_HOME; sleep 2
    note "added_again($(sed -n '1p' "$OUT/readd-texts.txt"))=$(last ': home ' | sed 's/ menu=.*//')"
    note "added_again_changed_places=$(changed_places "$H0" "$(home_names)") (0 expected)"
  else
    adb shell input keyevent KEYCODE_HOME; sleep 2
  fi
fi

# ---- an app moved to a tab of your choosing, and back to its own ------------------------------------
hold "$(px 2)" "$(py 2)"
if pick "Move to tab"; then
  shot 20c-pick-tab
  if tap_like "[^\"]*Games"; then
    sleep 1
    tap "$APPSX" "$BARY"; sleep 0.8
    note "moved_to_tab=$(last ': tabs ')"
    GX=$(tab_x games)
    if [ -n "${GX:-}" ]; then
      tap "$GX" "$BARY"; sleep 0.6
      note "games_tab=$(last ': home ' | sed 's/.*menu=/menu=/')"
      shot 20d-games-tab
    fi
    adb shell input keyevent KEYCODE_HOME; sleep 2
    cold_start with_tab_choice
    tap "$APPSX" "$BARY"; sleep 0.8
    note "tabs_after_restart=$(last ': tabs ')"
    adb shell input keyevent KEYCODE_HOME; sleep 2
    hold "$(px 2)" "$(py 2)"
    if pick "Move to tab"; then
      tap_like "[^\"]*Social" || back
      sleep 1
      tap "$APPSX" "$BARY"; sleep 0.8
      note "tab_put_back=$(last ': tabs ')"
      adb shell input keyevent KEYCODE_HOME; sleep 2
    fi
  else
    note "tab_list=no_games_line"
    back
  fi
fi

# ---- App info, and the web line of the search --------------------------------------------------------
hold "$(px 2)" "$(py 2)"
if pick "App info"; then
  sleep 2
  note "app_info_opens=$(top_activity)"
  adb shell input keyevent KEYCODE_HOME; sleep 2
fi
tap "$SEARCHX" "$BARY"; sleep 1
adb shell input text "zzqq"; sleep 1.5
shot 20e-search-nothing-found
if tap_like "Search the web[^\"]*"; then
  sleep 3
  note "web_search_opens=$(top_activity)"
else
  note "web_search_line=missing"
  back; back
fi
adb shell input keyevent KEYCODE_HOME; sleep 2

# ---- shortcuts: one of an app's own, one an app offers to make, one another app asks for -------------
# A new shortcut takes the place of the app that makes room for it, so that nothing else moves.
# (1) Pinned from the app's menu. Then carried to the first place and back again.
H0=$(home_names)
hold "$(px 2)" "$(py 2)"
if pick "Pin a shortcut"; then
  shot 20f-own-shortcuts
  texts > "$OUT/own-shortcuts-texts.txt" 2>/dev/null || true
  # The list's first line is its title; take the first shortcut under it, whatever the app calls it.
  OWN=$(sed -n '2p' "$OUT/own-shortcuts-texts.txt")
  if [ -n "$OWN" ] && tap_text "$OWN"; then
    sleep 1.5
    note "own_shortcut($OWN)=$(last ': home ')"
    shot 20g-own-shortcut-on-home
    cold_start with_own_shortcut
    S=$(star_place); note "shortcut_place=${S:-none}"
    HS=$(home_names)
    note "own_shortcut_changed_places=$(changed_places "$H0" "$HS") (1 expected)"
    # Carried to the first place and back, like any app.
    carry "$(px "${S:-11}")" "$(py "${S:-11}")" "$(px 1)" "$(py 1)"
    note "shortcut_carried_to_first=$(last ': home ' | sed 's/ menu=.*//') star=$(star_place)"
    cold_start with_shortcut_in_front
    carry "$(px 1)" "$(py 1)" "$(px "${S:-11}")" "$(py "${S:-11}")"
    note "shortcut_carried_back_changed_places=$(changed_places "$HS" "$(home_names)") (0 expected)"
    S=$(star_place)
    tap "$(px "${S:-11}")" "$(py "${S:-11}")"; sleep 3
    note "own_shortcut_opens=$(top_activity)"
    adb shell input keyevent KEYCODE_HOME; sleep 2
    hold "$(px "${S:-11}")" "$(py "${S:-11}")"
    shot 20h-shortcut-menu
    texts > "$OUT/shortcut-menu-texts.txt" 2>/dev/null || true
    note "shortcut_menu=$(tr '\n' '|' < "$OUT/shortcut-menu-texts.txt" | cut -c1-300)"
    pick "Remove shortcut"; sleep 1.5
    note "own_shortcut_removed=$(last ': home ')"
  else
    note "own_shortcut=none_offered ($(tr '\n' '|' < "$OUT/own-shortcuts-texts.txt" | cut -c1-200))"
    back
  fi
fi

# (2) One that an app makes on request, from the launcher's own list (here: a page of the Settings app).
open_settings
if in_sheet "Add a shortcut"; then
  sleep 1
  shot 20i-shortcut-makers
  texts > "$OUT/shortcut-makers-texts.txt" 2>/dev/null || true
  note "shortcut_makers=$(tr '\n' '|' < "$OUT/shortcut-makers-texts.txt" | cut -c1-400)"
  MAKER=""
  for i in 1 2 3 4 5 6; do
    if tap_text "Settings shortcut"; then MAKER=yes; break; fi
    adb shell input swipe "$MIDX" "$(( H * 80 / 100 ))" "$MIDX" "$(( H * 62 / 100 ))" 300; sleep 1
  done
  if [ -n "$MAKER" ]; then
    sleep 2.5
    shot 20j-settings-shortcut-screen
    texts > "$OUT/settings-shortcut-texts.txt" 2>/dev/null || true
    MADE=""
    for name in "Battery" "Display" "Storage" "Location" "Sound & vibration"; do
      if tap_text "$name"; then MADE="$name"; break; fi
    done
    sleep 2.5
    if [ -n "$MADE" ]; then
      note "made_shortcut($MADE)=$(last ': home ')"
      shot 20k-made-shortcut-on-home
      S=$(star_place)
      tap "$(px "${S:-11}")" "$(py "${S:-11}")"; sleep 3
      note "made_shortcut_opens=$(top_activity)"
      adb shell input keyevent KEYCODE_HOME; sleep 2
      hold "$(px "${S:-11}")" "$(py "${S:-11}")"
      pick "Remove shortcut"; sleep 1.5
      note "made_shortcut_removed=$(last ': home ')"
    else
      note "made_shortcut=nothing_to_pick ($(tr '\n' '|' < "$OUT/settings-shortcut-texts.txt" | cut -c1-300))"
      adb shell input keyevent KEYCODE_HOME; sleep 2
    fi
  else
    note "shortcut_maker=settings_not_listed"
    back
  fi
else
  note "add_shortcut_row=missing"
  back
fi
adb shell input keyevent KEYCODE_HOME; sleep 2

# (3) One that another app asks for, the way a browser does with "Add to home screen". A tiny helper
# app plays the browser. Uninstalling it afterwards must take its shortcut away with it.
HELPER=ci/pinhelper/build/outputs/apk/debug/pinhelper-debug.apk
if [ -f "$HELPER" ] && adb install -r "$HELPER" > "$OUT/install-helper.txt" 2>&1; then
  adb shell am start -n com.dimitrisnismo.thumb.pinhelper/.Ask > /dev/null 2>&1 || true
  sleep 3.5
  shot 20l-add-to-home-question
  texts > "$OUT/pin-question-texts.txt" 2>/dev/null || true
  note "pin_helper=$(adb logcat -d -s ThumbPinHelper:I | tr -d '\r' | grep -E 'supported=|asked=' | sed 's/.*ThumbPinHelper: //' | tr '\n' ' ')"
  note "pin_question=$(tr '\n' '|' < "$OUT/pin-question-texts.txt" | cut -c1-200)"
  if tap_text "Add"; then
    sleep 2
    adb shell input keyevent KEYCODE_HOME; sleep 2
    note "asked_shortcut=$(last ': home ')"
    shot 20m-asked-shortcut-on-home
    cold_start with_asked_shortcut
    S=$(star_place)
    tap "$(px "${S:-11}")" "$(py "${S:-11}")"; sleep 3
    note "asked_shortcut_opens=$(top_activity)"
    adb shell input keyevent KEYCODE_HOME; sleep 2
  else
    note "pin_question_add_button=missing"
    back
    adb shell input keyevent KEYCODE_HOME; sleep 2
  fi
  adb uninstall com.dimitrisnismo.thumb.pinhelper > /dev/null 2>&1 || true
  sleep 3
  note "after_helper_uninstalled=$(last ': home ')"
else
  note "pin_helper=not_built"
fi

# ---- an app carried to another place: hold it, drag it over another, let go ------------------------
BEFORE=$(last ': home ' | sed 's/ menu=.*//')
B=$(count 'carry started')
carry "$(px 1)" "$(py 1)" "$(px 5)" "$(py 5)" 20n-carrying
note "carry_started=$(( $(count 'carry started') - B ))"
note "carried_1_to_5=$(last ': home moved') before=[$BEFORE] after=[$(last ': home ' | sed 's/ menu=.*//')]"
shot 20o-carried
cold_start with_places_changed
# Held and let go without moving, the app only shows its menu; nothing moves.
B=$(count 'home moved')
hold "$(px 1)" "$(py 1)"
texts > "$OUT/held-texts.txt" 2>/dev/null || true
note "held_not_moved=moves:$(( $(count 'home moved') - B )) menu:$(grep -c 'App info' "$OUT/held-texts.txt")"
back
# Carried far from every place and let go, it goes back where it was.
B=$(count 'home moved')
carry "$(px 2)" "$(py 2)" "$EX" "$EY"
note "carried_to_nowhere=moves:$(( $(count 'home moved') - B ))"
# And back the way it came, so that the rest of the check finds things where it expects them.
carry "$(px 5)" "$(py 5)" "$(px 1)" "$(py 1)"
note "carried_back=$(last ': home ' | sed 's/ menu=.*//')"
note "carried_back_changed_places=$(changed_places "$(echo "$BEFORE" | sed 's/^home //; s/^\[//; s/\]$//' | sed 's/\] \[/\n/g')" "$(home_names)") (0 expected)"

# ---- hide an app, then show it again from the settings ---------------------------------------------
BEFORE=$(last ': home ')
hold "$(px 7)" "$(py 7)"
if pick "Hide"; then
  sleep 0.8
  note "hidden: before=$(echo "$BEFORE" | sed 's/ menu=.*//') after=$(last ': home ')"
  cold_start with_hidden_app
fi

# The launcher's own icon among the apps opens its settings.
B=$(count 'own icon')
open_settings
shot 21-settings
texts > "$OUT/settings-texts.txt" 2>/dev/null || true
note "own_icon_opens_settings=$(( $(count 'own icon') - B )) sheet=$(grep -c -i 'Launcher settings' "$OUT/settings-texts.txt")"
note "settings_top=$(tr '\n' '|' < "$OUT/settings-texts.txt" | cut -c1-300)"
if in_sheet "Hidden apps"; then
  sleep 1
  shot 22-hidden-apps
  texts > "$OUT/hidden-texts.txt" 2>/dev/null || true
  # The hidden app is the only row besides the title; tap the last text on screen.
  HID=$(grep -v "Hidden apps" "$OUT/hidden-texts.txt" | tail -1)
  [ -n "$HID" ] && tap_text "$HID" && sleep 1.2
  note "unhidden($HID)=$(last ': home ')"
else
  note "hidden_apps_row=missing"
  back
fi

# ---- holding an empty spot: the home screen's menu, as on any phone ---------------------------------
hold "$EX" "$EY"
texts > "$OUT/home-menu-texts.txt" 2>/dev/null || true
note "home_menu=$(last 'gesture gHold') $(tr '\n' '|' < "$OUT/home-menu-texts.txt" | cut -c1-200)"
shot 22b-home-menu
if pick "Widgets"; then
  sleep 0.8
  note "home_menu_widgets=$(last ': widgets ')"
  shot 22c-widgets-from-menu
  tap "$HX" "$(( HY + SHIFT ))"
  note "widgets_close_pill=$(last ': widgets ')"
fi
hold "$EX" "$EY"
if pick "Launcher settings"; then
  sleep 0.8
  texts > "$OUT/hold-texts.txt" 2>/dev/null || true
  note "home_menu_settings=sheet:$(grep -c -i 'Launcher settings' "$OUT/hold-texts.txt")"
  back
fi

# ---- the layouts, chosen in the settings -------------------------------------------------------------
open_settings
tap_text "Fan" && sleep 1
note "layout_fan=$(last 'setting layout')"
shot 23-settings-fan-behind
back
shot 24-home-fan
tap "$APPSX" "$BARY"; sleep 0.8
shot 25-menu-fan
# Spin the wheel: drag along the outer arc.
adb shell input swipe "$(ax 110)" "$(ay 640)" "$(ax 200)" "$(ay 480)" 400; sleep 1.5
shot 26-menu-fan-spun
adb shell input keyevent KEYCODE_HOME; sleep 2
# In the Fan too an app can be carried to another place: the first (the middle of the wide arc) to the fourth (its end).
F1X=$(ax 240); F1Y=$(ay 581)
BEFORE=$(last ': home ' | sed 's/ menu=.*//')
B=$(count 'home moved')
carry "$F1X" "$F1Y" "$(ax 358)" "$(ay 497)" 26b-fan-carrying
note "fan_carry=moves:$(( $(count 'home moved') - B )) before=[$BEFORE] after=[$(last ': home ' | sed 's/ menu=.*//')]"
# And back, so that the Fan is left as it was found.
carry "$(ax 358)" "$(ay 497)" "$F1X" "$F1Y"
note "fan_carry_back=$(last ': home ' | sed 's/ menu=.*//')"

open_settings
tap_text "Column" && sleep 1
note "layout_column=$(last 'setting layout')"
back
shot 27-home-column
tap "$APPSX" "$BARY"; sleep 0.8
adb shell input swipe "$(ax 200)" "$(ay 500)" "$(ax 200)" "$(ay 780)" 300; sleep 1.5
shot 28-menu-column-scrolled
# First letter on the strip.
tap "$(ax 392)" "$(ay 850)"; shot 29-menu-column-letter
adb shell input keyevent KEYCODE_HOME; sleep 2

# ---- the other hand: everything mirrors ------------------------------------------------------------
open_settings
tap_text "Left hand" && sleep 1.5
read_metrics
note "left_hand=left=${LEFT} farX=${FARX} appsX=${APPSX}"
back
shot 30-left-column
tap "$APPSX" "$BARY"; sleep 0.8
shot 31-left-menu-column
adb shell input keyevent KEYCODE_HOME; sleep 2
open_settings
tap_text "Grid" && sleep 1
back
read_cloud
shot 32-left-cloud
tap "$APPSX" "$BARY"; sleep 0.8
read_cloud
shot 32b-left-apps
note "left_sheet=railX=${RAILX} cellX=${CELLX}"
tap "$(cell_x 1)" "$(cell_y 1)"; sleep 3
note "left_app_from_sheet=$(top_activity)"
adb shell input keyevent KEYCODE_HOME; sleep 2
tap "$(px 1)" "$(py 1)"; sleep 3
note "left_app_from_home=$(top_activity)"
adb shell input keyevent KEYCODE_HOME; sleep 2
open_settings
tap_text "Right hand" && sleep 1.5
read_metrics
note "right_hand_again=left=${LEFT} farX=${FARX} appsX=${APPSX}"
back
read_cloud

# ---- home screen options: all apps always, plain background, a gesture of your own -----------------
open_settings
if in_sheet "Show all apps on the home screen"; then
  sleep 1
  note "always_on=$(last 'setting home')"
  back
  shot 33-always
  open_settings
  in_sheet "Show all apps on the home screen" && sleep 1
  note "always_off=$(last 'setting home')"
fi
if in_sheet "Show the reach line"; then
  sleep 1
  back
  shot 33b-reach-line
  open_settings
  in_sheet "Show the reach line" && sleep 1
fi
if in_sheet "Show the wallpaper"; then
  sleep 1
  note "wallpaper_off=$(last 'setting backdrop')"
  back
  shot 34-plain-background
  open_settings
  in_sheet "Show the wallpaper" && sleep 1
  note "wallpaper_on=$(last 'setting backdrop')"
fi
shot 35-settings-lower
# The slider answers a touch: far right is darkest, then back to about where it was.
SB=$(seek_bounds || true)
if [ -n "${SB:-}" ]; then
  # shellcheck disable=SC2086
  set -- $SB
  tap $(( $1 + ($3 - $1) * 9 / 10 )) $(( ($2 + $4) / 2 ))
  note "dim_by_touch=$(last 'setting backdrop')"
  shot 35a-darker
  tap $(( $1 + ($3 - $1) * 3 / 16 )) $(( ($2 + $4) / 2 ))
  note "dim_back=$(last 'setting backdrop')"
else
  note "dim_slider=not_found"
fi
if in_sheet "Change wallpaper"; then
  sleep 2
  note "change_wallpaper_opens=$(top_activity)"
  shot 35b-wallpaper-picker
  adb shell input keyevent KEYCODE_HOME; sleep 2
  open_settings
fi
adb shell input swipe "$MIDX" "$(( H * 84 / 100 ))" "$MIDX" "$(( H * 62 / 100 ))" 350; sleep 1
shot 35c-settings-gestures
if in_sheet "Double tap on empty space"; then
  sleep 1
  shot 36-gesture-picker
  tap_text "Search" && sleep 1
fi
back
cold_start with_gesture_choice
# Two taps on empty space, close together.
double_tap() { adb shell "cmd input tap $EX $EY; cmd input tap $EX $EY"; sleep 1.5; }
double_tap
note "double_tap=$(last 'gesture gDouble')"
shot 37-double-tap
back; back
adb shell input keyevent KEYCODE_HOME; sleep 2
# The same gesture for the quick settings, then holding empty space straight for the launcher's settings.
set_gesture() {
  open_settings
  if in_sheet "$1"; then
    sleep 1
    tap_text "$2" || back
    sleep 1
  fi
  back
}
set_gesture "Double tap on empty space" "Quick settings"
double_tap
note "double_tap_quick=$(last 'gesture gDouble')"
shot 37b-quick-settings
back; back
adb shell input keyevent KEYCODE_HOME; sleep 2
set_gesture "Hold on empty space" "Launcher settings"
hold "$EX" "$EY"
texts > "$OUT/hold-texts.txt" 2>/dev/null || true
note "hold_empty=$(last 'gesture gHold') sheet=$(grep -c -i 'Launcher settings' "$OUT/hold-texts.txt")"
shot 37c-hold-opens-settings
back
adb shell input keyevent KEYCODE_HOME; sleep 2
# Both back to what they come as: the menu for a hold, nothing for a double tap.
set_gesture "Hold on empty space" "Home screen menu"
set_gesture "Double tap on empty space" "Nothing"
adb shell input keyevent KEYCODE_HOME; sleep 2

# ---- widgets: bring the dock down, move a tile, add a real widget, move it, remove it --------------
B=$(count 'widgets down')
tap "$FARX" "$BARY"
[ "$(count 'widgets down')" -gt "$B" ] && note "widgets_button=down" || note "widgets_button=NOT_down"
shot 38-dock-pulled
BX=$(( SIDE + 2 * (CW + GAP) + CW / 2 ))
BY=$(( DOCK + CH / 2 + SHIFT ))
adb shell input draganddrop "$BX" "$BY" "$BX" "$(( BY + 2 * (CH + GAP) ))" 1500; sleep 1.5
shot 39-tile-moved

# What the launcher last logged about its dock, e.g. "dock clock@0,0:2x2 app@2,0:2x2".
dock_line() { own | grep ': dock' | tail -1 | sed 's/.*: dock/dock/'; }
note "tile_moved=$(dock_line)"
# Middle of the hosted widget, in screen pixels, with the dock pulled down.
app_centre() {
  local cell c r w h
  cell=$(dock_line | tr ' ' '\n' | grep '^app@' | tail -1)
  [ -z "$cell" ] && return 1
  c=$(echo "$cell" | sed 's/app@\([0-9]*\),.*/\1/'); r=$(echo "$cell" | sed 's/app@[0-9]*,\([0-9]*\):.*/\1/')
  w=$(echo "$cell" | sed 's/.*:\([0-9]*\)x.*/\1/'); h=$(echo "$cell" | sed 's/.*x\([0-9]*\)$/\1/')
  echo "$(( SIDE + c * (CW + GAP) + (w * CW + (w - 1) * GAP) / 2 )) $(( DOCK + r * (CH + GAP) + (h * CH + (h - 1) * GAP) / 2 + SHIFT )) $r $h"
}

tap "$ADDX" "$(( HY + SHIFT ))"
shot 40-widget-picker
PICKED=""
for name in "Digital" "Analog" "Chrome search"; do
  if tap_text "$name"; then PICKED="$name"; break; fi
  adb shell input swipe "$MIDX" "$(( H * 80 / 100 ))" "$MIDX" "$(( H * 62 / 100 ))" 300; sleep 1
  if tap_text "$name"; then PICKED="$name"; break; fi
done
note "widget_picked=${PICKED:-none}"
sleep 2
# Android asks once whether this launcher may create widgets.
tap_text "Create" || tap_text "Allow" || tap_text "OK" || true
sleep 2.5
shot 41-widget-setup
# Some widgets have a set-up screen of their own (the clock asks for a style).
tap_text "Solid" || tap_text "Transparent" || true
sleep 3
shot 42-widget-added
note "after_add=$(dock_line)"
# After a restart the widget must be back in its place, and drawn.
if dock_line | grep -q 'app@'; then
  DBEFORE=$(dock_line); DN=$(count ': dock')
  adb shell am force-stop "$PKG"; sleep 1.5
  adb shell input keyevent KEYCODE_HOME; sleep 6
  shot 42b-widget-after-restart
  if [ "$(count ': dock')" -gt "$DN" ] && [ "$(dock_line)" = "$DBEFORE" ]; then
    note "restart_with_widget=same"
  else
    note "restart_with_widget=DIFFERENT before=[$DBEFORE] after=[$(dock_line)]"
  fi
  tap "$FARX" "$BARY"; sleep 0.5
fi

if C=$(app_centre); then
  # shellcheck disable=SC2086
  set -- $C
  if [ $(( $3 + $4 )) -lt "$ROWS" ]; then TO=$(( $2 + CH + GAP )); else TO=$(( $2 - CH - GAP )); fi
  adb shell input draganddrop "$1" "$2" "$1" "$TO" 1500; sleep 1.5
  shot 43-real-widget-moved
  note "after_move=$(dock_line)"
  if C=$(app_centre); then
    # shellcheck disable=SC2086
    set -- $C
    GRID_BOTTOM=$(( DOCK + ROWS * CH + (ROWS - 1) * GAP ))
    adb shell input draganddrop "$1" "$2" "$MIDX" "$(( GRID_BOTTOM + SIDE * 17 / 20 + SHIFT ))" 1500; sleep 1.5
    shot 44-real-widget-removed
    note "after_remove=$(dock_line)"
  fi
else
  note "real_widget=not_added"
fi
adb shell input keyevent KEYCODE_HOME; sleep 2
shot 45-end
note "end_home=$(last ': home ')"
note "instances_at_end=$(instances) home_lines_logged=$(count ': home \[')"

# ---- the motions themselves, ten times slower, so that a screenshot catches each one half way -----
adb shell settings put global animator_duration_scale 10 || true
sleep 1
adb shell input tap "$APPSX" "$BARY"; sleep 0.8; shot 45b-motion-apps-coming-up; sleep 4
SX=$(tab_x social)
if [ -n "${SX:-}" ]; then
  adb shell input tap "$SX" "$BARY"; sleep 0.3; shot 45c-motion-tab-changing; sleep 3.5
fi
adb shell input tap "$FARX" "$BARY"; sleep 1.4; shot 45d-motion-apps-going-down; sleep 3.5
adb shell input tap "$FARX" "$BARY"; sleep 0.3; shot 45e-motion-widgets-coming-down; sleep 3.5
adb shell input tap "$HX" "$(( HY + SHIFT ))"; sleep 0.3; shot 45f-motion-widgets-going-up; sleep 3.5
adb shell settings put global animator_duration_scale 1 || true
sleep 1
adb shell input keyevent KEYCODE_HOME; sleep 2
note "after_motions=$(last ': home ') menu_open=$(count 'menu open') menu_closed=$(count 'menu closed')"

# ---- the same screens in Greek -----------------------------------------------------------------
adb shell cmd locale set-app-locales "$PKG" --user 0 --locales el-GR > "$OUT/locale.txt" 2>&1 || true
sleep 3
adb shell input keyevent KEYCODE_HOME; sleep 2.5
read_metrics
read_cloud
shot 46-greek-home
tap "$APPSX" "$BARY"; sleep 0.8
shot 47-greek-apps
note "greek_tabs=$(last ': tabs ')"
back
hold "$(px 2)" "$(py 2)"
shot 48-greek-app-menu
back
hold "$EX" "$EY"
shot 48b-greek-home-menu
back
adb shell input keyevent KEYCODE_HOME; sleep 2
open_settings
shot 49-greek-settings
adb shell input swipe "$MIDX" "$(( H * 84 / 100 ))" "$MIDX" "$(( H * 52 / 100 ))" 350; sleep 1
shot 50-greek-settings-lower
back
adb shell cmd locale set-app-locales "$PKG" --user 0 --locales "" > /dev/null 2>&1 || true
sleep 2

adb logcat -d > "$OUT/logcat.txt" 2>&1 || true
grep -n -A 25 -E "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt" > "$OUT/crashes.txt" || true
if grep -q "Process: $PKG" "$OUT/crashes.txt" 2>/dev/null || grep -q "ANR in $PKG" "$OUT/crashes.txt" 2>/dev/null; then
  note "crash=yes"
else
  note "crash=no"
fi
adb shell pidof "$PKG" > /dev/null 2>&1 && note "process=alive" || note "process=gone"
grep -E "ThumbLauncher|ThumbApps|ThumbDock|ThumbClock|ThumbBattery" "$OUT/logcat.txt" | tail -500 > "$OUT/own-log.txt" || true
# The full log is large; the app's own lines and any crashes are what matter.
tail -c 400000 "$OUT/logcat.txt" > "$OUT/logcat-tail.txt" && rm "$OUT/logcat.txt"
exit 0
