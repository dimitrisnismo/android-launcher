# Thumb Launcher

An Android home screen built around one rule: the thumb reaches the middle of the screen, two
thirds at most. Everything you tap sits inside that reach; what sits above it is only for looking.

## What is on the screen

- **Home screen.** Your wallpaper, the widgets at the top, a few apps around the thumb, and a bar
  along the bottom: a gear (the launcher's settings), **Search**, and **Apps**.
  - The few apps are the ones you pinned, topped up with the ones you use most. A pin sits in
    front of the most used apps; "Move farther away" past the last pin puts it behind them, at
    the far end of the home screen.
  - Four swipes lead away from it, anywhere on the screen: up for all apps, down for
    notifications, left to bring the widgets down to the thumb, right to search. Each can be
    changed in the settings, along with a double tap and a hold on empty space.
- **Apps menu.** Opens with the Apps button or a swipe up, and grows out from the thumb. It shows
  every app in the layout you chose, with tabs in the bar: All, Social, Media, Games, Work, Money,
  Tools, More. Apps are sorted into tabs automatically; "Move to tab" in an app's menu fixes a
  wrong one. Swipe sideways to go to the next tab or the one before; a short pull down on the
  bar, or Back, closes the menu.
  - **Cloud**: a bubble per app. The more an app is used, the bigger its bubble and the closer it
    sits to the thumb. Drag the cloud to bring far bubbles in.
  - **Fan**: two arcs of favourites and a wheel holding every app from A to Z. Spin the wheel, or
    slide along the letters on its rim to jump.
  - **Column**: one row per app, most used at the bottom. The strip of letters on the thumb's
    side filters the list.
- **Hold an app** for its menu: pin to home (and move it closer to the thumb or farther), add to a
  folder, move to another tab, hide, the app's own shortcuts, app info, uninstall.
- **Shortcuts** sit among the apps and are pinned, foldered, hidden and searched like them. One
  gets there in three ways: another app asks ("Add to home screen" in a browser, a chat, a map)
  and you confirm at the bottom of the screen; **Add a shortcut** in the settings lists what apps
  offer to make (a direct dial, one setting, a route); or **Pin a shortcut** in an app's menu
  keeps one of the shortcuts that app shows on a long press. A new shortcut takes the last place
  on the home screen, so nothing that is already there moves; "Move closer to the thumb" in its
  menu brings it in front. Hold it to remove it. Android gives shortcuts only to the phone's home
  app, so all of this works once Thumb Launcher is that.
- **Folders.** "Add to folder" makes one in the app's place. Tap it and it opens just above the
  bar, most used app nearest the thumb. Tap its name to rename or delete it; swipe down to
  close it.
- **Widget dock** (above the reach line). A 4-column grid. Hold a widget to move it: it snaps to
  the grid and the others make room. Drop it on **Remove** to take it out. The **Widgets** handle
  pulls the whole dock down into reach; **Add widget** appears there.
- **Launcher settings** (the gear): layout, hand, all apps always on the home screen or behind the
  button, wallpaper and how dark it is, tabs, gestures, hidden apps.

App order follows how often each app is opened from the launcher. It is refreshed once a day, so
things do not move while you are using them.

## Getting the APK

Every push to `main` runs `.github/workflows/build.yml`, which builds the app, runs the logic
tests and publishes `thumb-launcher.apk` under **Releases > latest**. On the phone: download it,
open it, allow installing from that source, then open *Thumb Launcher* and choose it as the home
app. Switching back is in Settings, under Apps, Default apps, Home app.

Put `[smoke]` in a commit message (or run the workflow by hand) to also install the APK on an
emulator and drive it; screenshots and logs land on the `ci-output` branch.

## Code map

    app/src/main/java/com/dimitrisnismo/thumb/
      core/               Pure logic, no Android, covered by unit tests
        Metrics           where everything sits on a given screen, for either hand
        CloudSlots        bubble places; FanMath, ColumnMath: the other two layouts
        Shelf             what the user arranged: pins, folders, hidden apps, tab choices
        Keys              the ids of shortcuts (an app's is its component and profile)
        Library           what the home screen and each tab of the menu show
        Categories        which tab an app falls into by itself
        Bar, Strip        the bottom bar and its scrolling tabs
        FolderGrid        an open folder's card
        Swipe, Bloom      gestures, and the timing of the menu's opening
        GridPlanner       widget snapping: who moves where, with the least movement
        Ranker, Initials  app order and first letters (any alphabet)
      LauncherActivity    saved settings, lists, menus, app launching, widget hosting
      HomeView            the layers, back to front, and the opening of the menu
      Backdrop            the veil over the wallpaper
      AppsView, BarUi     the app zone: home screen, menu, bar, tabs, gestures
      FolderView          an open folder
      SettingsSheet       the launcher's settings
      DockLayer           the widget grid, its handle, moving and removing widgets
      WidgetFrame         the card around a widget: tap goes through, hold lifts it
      AppRepo, Store      installed apps and pinned shortcuts, icons, ranking; everything saved
      Shortcuts           adding and removing shortcuts; PinActivity answers "Add to home screen"
      SearchDialog        search that sits on top of the keyboard
      ClockTile, BatteryTile  the two built-in widgets
    app/src/test/         unit tests for core/
    ci/smoke.sh           the emulator check
    ci/pinhelper/         a tiny app the check uses to ask for a shortcut, as a browser would
    ci/fixtures/          the first version's APK, for the check of an update over it

The app zone is designed on a 412 x 915 artboard with the thumb's hinge at (432, 725) and a reach
of 440. `Metrics` scales that about the hinge to fit the real screen and mirrors it for the left
hand, so layout code works in artboard units throughout.

## Not in this version

- Dragging apps to rearrange them or to make a folder; both are done from an app's menu.
- Icon packs, notification dots, resizing widgets, several home pages.
- Shortcuts from apps that still answer the way they did before Android 8, and an app's request
  to add its own widget ("Add widget to home screen" inside an app); widgets are added from the
  launcher's own list.
- Locking the screen with a gesture (Android only allows it through accessibility or device-admin
  access).
