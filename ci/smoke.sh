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
}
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
# The settings sheet. Rows further down are found by scrolling the sheet.
open_settings() { tap "$FARX" "$BARY"; sleep 0.8; }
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

adb logcat -c || true
adb shell settings put secure immersive_mode_confirmations confirmed || true

# ---- an update over the first version (0.1.1) keeps what that version had saved -------------------
OLD=ci/fixtures/thumb-launcher-0.1.1.apk
if [ -f "$OLD" ]; then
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
      back    # the welcome, new in this version: not now
      read_metrics
      if [ -n "${FARX:-}" ] && [ -n "${BARY:-}" ]; then
        # Changing one setting makes the launcher log all of them: the layout must still be the fan.
        tap "$FARX" "$BARY"; sleep 0.8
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
    adb logcat -d > "$OUT/update-logcat.txt" 2>&1 || true
    grep -n -A 25 -E "FATAL EXCEPTION|ANR in $PKG" "$OUT/update-logcat.txt" > "$OUT/update-crashes.txt" || true
    if grep -q -E "Process: $PKG|ANR in $PKG" "$OUT/update-crashes.txt" 2>/dev/null; then
      note "update_crash=yes"
    else
      note "update_crash=no"
    fi
    grep -E "ThumbLauncher|ThumbApps|ThumbDock" "$OUT/update-logcat.txt" | tail -150 > "$OUT/update-own-log.txt" || true
    rm -f "$OUT/update-logcat.txt"
  else
    note "first_version_install=failed"
  fi
  # Back to a clean slate: everything below is what a first installation sees.
  adb shell am force-stop "$PKG" > /dev/null 2>&1 || true
  adb shell pm clear "$PKG" > /dev/null 2>&1 || true
  sleep 1.5
  adb logcat -c || true
fi

# The emulator comes with every animation switched off. The launcher's own motions (the menu opening
# out, tabs sliding, widgets coming down) run at their real speed from here on, as on a phone.
adb shell settings put global animator_duration_scale 1 || true
note "animator_scale=$(adb shell settings get global animator_duration_scale 2>/dev/null | tr -d '\r')"

if ! adb install -r "$APK" > "$OUT/install.txt" 2>&1; then
  note "install=failed"
  cat "$OUT/install.txt"
  exit 0
fi
note "install=ok"

adb shell am start -W -n "$PKG/.LauncherActivity" > "$OUT/start.txt" 2>&1 || true
sleep 6
shot 01-first-start
texts > "$OUT/01-texts.txt" 2>/dev/null || true
grep -qi "Set as home" "$OUT/01-texts.txt" && note "welcome=shown" || note "welcome=missing"

# The launcher logs where its parts are, in pixels. Everything below taps by those numbers.
LINE="$(last ': metrics ')"
note "metrics_line=${LINE:-missing}"
read_metrics

if [ -z "${BARY:-}" ] || [ -z "${UNIT:-}" ]; then
  note "metrics=missing"
  adb logcat -d > "$OUT/logcat.txt" 2>&1 || true
  exit 0
fi

# Artboard point to screen pixels (right hand).
ax() { echo $(( AX0 + $1 * UNIT / 1000 )); }
ay() { echo $(( AY0 + $1 * UNIT / 1000 )); }
# Screen x of a tab, from the launcher's last "tabs" line; and the n-th tab there as "id@x".
tab_x() { last ': tabs ' | tr ' ' '\n' | sed -n "s/^$1@//p" | tail -1; }
nth_tab() { last ': tabs ' | tr ' ' '\n' | grep '@' | sed -n "${1}p"; }
MIDX=$(( W / 2 ))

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

# ---- the menu: by the button, by a swipe, and its tabs ----------------------------------------
B=$(count 'menu open')
tap "$APPSX" "$BARY"; sleep 0.6
[ "$(count 'menu open')" -gt "$B" ] && note "menu_by_button=opened" || note "menu_by_button=NOT_opened"
shot 03-menu-cloud
note "tabs_line=$(last ': tabs ')"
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
# Drag the cloud towards the thumb, back on "all".
ALLX=$(tab_x all); [ -n "${ALLX:-}" ] && tap "$ALLX" "$BARY"
adb shell input swipe "$(ax 120)" "$(ay 420)" "$(ax 220)" "$(ay 560)" 400; sleep 1.2
shot 06-menu-dragged
B=$(count 'menu closed')
tap "$FARX" "$BARY"; sleep 0.6
[ "$(count 'menu closed')" -gt "$B" ] && note "menu_close_button=closed" || note "menu_close_button=NOT_closed"

B=$(count 'menu open')
adb shell input swipe "$(ax 150)" "$(ay 700)" "$(ax 150)" "$(ay 460)" 180; sleep 1.5
[ "$(count 'menu open')" -gt "$B" ] && note "swipe_up=opened_menu" || note "swipe_up=NOT_opened ($(last 'gesture '))"
shot 07-menu-by-swipe
# With the apps open: sideways turns the tab (left is the next one), and a short pull on the bar closes.
LX=$(( W * 75 / 100 )); RX=$(( W * 28 / 100 )); SY=$(ay 520)
adb shell input swipe "$LX" "$SY" "$RX" "$SY" 160; sleep 1.2
note "menu_swipe_left=$(last ': home ' | sed 's/.* menu=/menu=/')"
shot 07b-tab-by-swipe
adb shell input swipe "$LX" "$SY" "$RX" "$SY" 160; sleep 1.2
note "menu_swipe_left_again=$(last ': home ' | sed 's/.* menu=/menu=/')"
adb shell input swipe "$RX" "$SY" "$LX" "$SY" 160; sleep 1.2
adb shell input swipe "$RX" "$SY" "$LX" "$SY" 160; sleep 1.2
note "menu_swipe_right_twice=$(last ': home ' | sed 's/.* menu=/menu=/')"
# A drag that sets off downwards still moves the cloud and turns nothing.
adb shell input swipe "$(ax 150)" "$(ay 430)" "$(ax 170)" "$(ay 600)" 400; sleep 1
note "menu_drag_down_keeps_tab=$(last ': home ' | sed 's/.* menu=/menu=/')"
B=$(count 'menu closed')
adb shell input swipe "$MIDX" "$(( BARY - 25 ))" "$MIDX" "$(( BARY + 85 ))" 150; sleep 1.2
[ "$(count 'menu closed')" -gt "$B" ] && note "bar_pull_closes_menu=yes" || note "bar_pull_closes_menu=NO"
tap "$APPSX" "$BARY"; sleep 0.6
B=$(count 'menu closed')
back
[ "$(count 'menu closed')" -gt "$B" ] && note "back_closes_menu=yes" || note "back_closes_menu=NO"

# ---- sideways from the home screen: the widgets come down (left), search opens (right) --------------
adb shell input swipe "$LX" "$(ay 560)" "$RX" "$(ay 560)" 160; sleep 1.5
note "swipe_left=$(last 'gesture gLeft') / $(last ': widgets ')"
shot 07c-swipe-left-widgets
# Any swipe beside the widgets sends them back up.
adb shell input swipe "$RX" "$(( H * 86 / 100 ))" "$LX" "$(( H * 86 / 100 ))" 160; sleep 1.2
note "swipe_beside_widgets=$(last ': widgets ')"
adb shell input swipe "$RX" "$(ay 560)" "$LX" "$(ay 560)" 160; sleep 1.5
note "swipe_right=$(last 'gesture gRight')"
shot 07d-swipe-right-search
back; back
adb shell input keyevent KEYCODE_HOME; sleep 1.5

# ---- swipe down: the notification shade --------------------------------------------------------
adb shell input swipe "$(ax 150)" "$(ay 470)" "$(ax 150)" "$(ay 720)" 180; sleep 2
SHADE=$(adb shell dumpsys statusbar 2>/dev/null | tr -d '\r' | grep -m2 -iE 'mExpandedVisible|mPanelExpanded|isShadeFullyExpanded|expandedFraction' | tr '\n' ' ' || true)
note "swipe_down=$(last 'gesture gDown') shade=${SHADE:-see screenshot 08}"
shot 08-notifications
adb shell cmd statusbar collapse > /dev/null 2>&1 || true
sleep 1.5

# ---- open an app, search ------------------------------------------------------------------------
tap "$(ax 249)" "$(ay 600)"; sleep 3
note "after_tap=$(top_activity)"
shot 09-app-opened
adb shell input keyevent KEYCODE_HOME; sleep 2

tap "$SEARCHX" "$BARY"; sleep 1
adb shell input text "set"; sleep 1.5
shot 10-search
adb shell input keyevent KEYCODE_ENTER; sleep 3
note "after_search=$(top_activity)"
adb shell input keyevent KEYCODE_HOME; sleep 2

# ---- an app's menu; a folder: make it, fill it, open it, rename it, delete it -------------------
hold "$(ax 306)" "$(ay 513)"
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
  hold "$(ax 192)" "$(ay 687)"
  if tap_text "Add to folder"; then
    sleep 0.8
    shot 14-pick-folder
    tap_like "[^\"]*Fun" || note "folder_in_list=missing"
    sleep 1.2
  fi
  note "folder_filled=$(last ': home ')"
  cold_start with_folder
  # Open it (it stands where its first app was).
  tap "$(ax 306)" "$(ay 513)"; sleep 0.8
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
      tap "$(ax 306)" "$(ay 513)"; sleep 0.8
    else
      note "folder_swipe_down=NOT_closed"
    fi
    tap "$FX" "$FY"; sleep 3
    note "app_from_folder=$(top_activity)"
    adb shell input keyevent KEYCODE_HOME; sleep 2
    # Its name opens the folder's own menu.
    tap "$(ax 306)" "$(ay 513)"; sleep 0.8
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
  hold "$(ax 306)" "$(ay 513)"
  shot 18-folder-hold-menu
  pick "Delete folder"
  note "folder_deleted=$(last ': home ')"
else
  note "add_to_folder=missing_from_menu"
  back
fi

# ---- pin an app from the menu to the home screen, then unpin it ------------------------------------
tap "$APPSX" "$BARY"; sleep 0.8
hold "$(ax 132)" "$(ay 525)"
shot 19-menu-app-menu
if pick "Pin to home"; then
  note "pinned=$(last ': home ')"
  # A second one from the same place (another app sits there now), then swap the two.
  hold "$(ax 132)" "$(ay 525)"
  pick "Pin to home"
  adb shell input keyevent KEYCODE_HOME; sleep 2
  note "pinned_two=$(last ': home ')"
  shot 20-pinned
  hold "$(ax 306)" "$(ay 513)"
  shot 20b-pinned-app-menu
  texts > "$OUT/pinned-menu-texts.txt" 2>/dev/null || true
  note "pinned_menu=$(tr '\n' '|' < "$OUT/pinned-menu-texts.txt" | cut -c1-300)"
  pick "Move closer to the thumb"
  note "moved_closer=$(last ': home ')"
  cold_start with_pins
  hold "$(ax 249)" "$(ay 600)"
  pick "Unpin from home"
  hold "$(ax 249)" "$(ay 600)"
  pick "Unpin from home"
  note "unpinned=$(last ': home ')"
else
  adb shell input keyevent KEYCODE_HOME; sleep 2
fi

# ---- an app moved to a tab of your choosing, and back to its own ------------------------------------
hold "$(ax 306)" "$(ay 513)"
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
    hold "$(ax 306)" "$(ay 513)"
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
hold "$(ax 306)" "$(ay 513)"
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
# A new shortcut takes the last place of the home screen, so that nothing already there moves.
# (1) Pinned from the app's menu. Then one step closer (in front of everything) and back again.
hold "$(ax 306)" "$(ay 513)"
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
    hold "$(ax 336)" "$(ay 594)"
    pick "Move closer to the thumb"; sleep 1
    note "shortcut_moved_closer=$(last ': home ')"
    cold_start with_shortcut_in_front
    hold "$(ax 249)" "$(ay 600)"
    pick "Move farther away"; sleep 1
    note "shortcut_moved_back=$(last ': home ')"
    tap "$(ax 336)" "$(ay 594)"; sleep 3
    note "own_shortcut_opens=$(top_activity)"
    adb shell input keyevent KEYCODE_HOME; sleep 2
    hold "$(ax 336)" "$(ay 594)"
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
      tap "$(ax 336)" "$(ay 594)"; sleep 3
      note "made_shortcut_opens=$(top_activity)"
      adb shell input keyevent KEYCODE_HOME; sleep 2
      hold "$(ax 336)" "$(ay 594)"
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
    tap "$(ax 336)" "$(ay 594)"; sleep 3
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

# ---- hide an app, then show it again from the settings ---------------------------------------------
BEFORE=$(last ': home ')
hold "$(ax 99)" "$(ay 669)"
if pick "Hide"; then
  sleep 0.8
  note "hidden: before=$(echo "$BEFORE" | sed 's/ menu=.*//') after=$(last ': home ')"
  cold_start with_hidden_app
fi

open_settings
shot 21-settings
texts > "$OUT/settings-texts.txt" 2>/dev/null || true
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
tap_text "Cloud" && sleep 1
back
shot 32-left-cloud
open_settings
tap_text "Right hand" && sleep 1.5
read_metrics
note "right_hand_again=left=${LEFT} farX=${FARX} appsX=${APPSX}"
back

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
  tap $(( $1 + ($3 - $1) * 3 / 8 )) $(( ($2 + $4) / 2 ))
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
double_tap() { adb shell "cmd input tap $(ax 60) $(ay 780); cmd input tap $(ax 60) $(ay 780)"; sleep 1.5; }
double_tap
note "double_tap=$(last 'gesture gDouble')"
shot 37-double-tap
back; back
adb shell input keyevent KEYCODE_HOME; sleep 2
# The same gesture for the quick settings, then holding empty space for the launcher's settings.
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
hold "$(ax 60)" "$(ay 780)"
texts > "$OUT/hold-texts.txt" 2>/dev/null || true
note "hold_empty=$(last 'gesture gHold') sheet=$(grep -c -i 'Launcher settings' "$OUT/hold-texts.txt")"
shot 37c-hold-opens-settings
back
adb shell input keyevent KEYCODE_HOME; sleep 2
# Both back to nothing, as they come.
set_gesture "Hold on empty space" "Nothing"
set_gesture "Double tap on empty space" "Nothing"
adb shell input keyevent KEYCODE_HOME; sleep 2

# ---- widgets: pull the dock down, move a tile, add a real widget, move it, remove it --------------
tap "$HX" "$HY"; shot 38-dock-pulled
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
  tap "$HX" "$HY"; sleep 0.5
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
adb shell input tap "$APPSX" "$BARY"; sleep 0.8; shot 45b-motion-menu-opening; sleep 4
SX=$(tab_x social)
if [ -n "${SX:-}" ]; then
  adb shell input tap "$SX" "$BARY"; sleep 0.3; shot 45c-motion-tab-changing; sleep 3.5
fi
adb shell input tap "$FARX" "$BARY"; sleep 0.3; shot 45d-motion-menu-closing; sleep 3.5
adb shell input tap "$HX" "$HY"; sleep 0.3; shot 45e-motion-widgets-coming-down; sleep 3.5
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
shot 46-greek-home
tap "$APPSX" "$BARY"; sleep 0.8
shot 47-greek-menu
note "greek_tabs=$(last ': tabs ')"
hold "$(ax 306)" "$(ay 513)"
shot 48-greek-app-menu
back
adb shell input keyevent KEYCODE_HOME; sleep 2
tap "$FARX" "$BARY"; sleep 0.8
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
grep -E "ThumbLauncher|ThumbApps|ThumbDock|ThumbClock|ThumbBattery" "$OUT/logcat.txt" | tail -400 > "$OUT/own-log.txt" || true
# The full log is large; the app's own lines and any crashes are what matter.
tail -c 400000 "$OUT/logcat.txt" > "$OUT/logcat-tail.txt" && rm "$OUT/logcat.txt"
exit 0
