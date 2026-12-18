# Thumb Launcher

An Android home screen built around one rule: the thumb reaches the middle of the screen, two
thirds at most. Everything you tap sits inside that reach; what sits above it is only for looking.

It looks and behaves like the home screen of any Android phone: your wallpaper, a clock on it,
ordinary icons with their names, a sheet of every app, the phone's own colours. What is different
is where things are: around the thumb.

## What is on the screen

- **Home screen.** One screen, shared out: rows of apps standing on a bar along the bottom, and
  your widgets taking all the room above them. **Settings › Home screen** decides who gets more
  (Widgets, Both, Apps); on a Pixel 7 that is 12, 16 or 20 apps under 6, 6 or 4 rows of widgets.
  The bar has a round button that brings the widgets down (hold it for the home screen's menu),
  **Search**, and **Apps**.
  - The apps are the ones you put there, topped up with the ones you use most. Every app keeps
    its place: nothing moves unless you move it. Hold one and drag it onto another's place and
    the two swap. An app you add takes the place of the one that makes room for it; when one
    leaves (removed, hidden, uninstalled, put in a folder), what comes instead stands where it
    stood.
  - Strokes, anywhere on the screen: up for all apps, which come up with the finger (let go
    half way and they go back), down for notifications. Every stroke shows what it will do while
    the finger is down, and does it when it lets go; going back calls it off. Sideways does
    nothing until you give it something to do. Holding an empty spot shows the home screen's
    menu: wallpaper, shortcuts, widgets, the launcher's settings. Each of these, and a double
    tap, can be changed in the settings.
- **Apps.** They open with the Apps button or a swipe up, in the layout you chose, with tabs in
  the bar: All, Social, Media, Games, Work, Money, Tools, More. Apps are sorted into tabs
  automatically; "Move to tab" in an app's menu fixes a wrong one. Swipe sideways to go to the
  next tab or the one before; Back, a short pull down on the bar, or pulling the apps themselves
  down closes them.
  - **Grid** (the one it comes with; it was the Cloud): a sheet that comes up over the home screen, with
    every app and its name in rows of four, from A to Z. It scrolls; the rail of letters on the
    thumb's side jumps along it. A tab with only a few apps gets a sheet only as tall as its
    rows, so they sit right above the bar. On the home screen the apps stand in rows of four or
    five, the first place in the lowest row on the thumb's side. Coming from the cluster of
    eleven, every app keeps its row and goes to the column it was nearest to.
  - **Fan**: two arcs of favourites (three on the home screen, unless the widgets get the room)
    and a wheel holding every app from A to Z. Spin the wheel, or
    slide along the letters on its rim to jump.
  - **Column**: one row per app, most used at the bottom. The strip of letters on the thumb's
    side filters the list.
- **Hold an app** for its menu: add to home or remove from it, add to a folder, move to another
  tab, hide, the app's own shortcuts, app info, uninstall. On the home screen, keep holding and
  drag to carry it to another place instead. An app removed from the home screen stays off it,
  however much it is used, until you add it again.
- **Shortcuts** sit among the apps and are pinned, foldered, hidden and searched like them. One
  gets there in three ways: another app asks ("Add to home screen" in a browser, a chat, a map)
  and you confirm at the bottom of the screen; **Add a shortcut** in the settings lists what apps
  offer to make (a direct dial, one setting, a route); or **Pin a shortcut** in an app's menu
  keeps one of the shortcuts that app shows on a long press. A new shortcut takes the place of
  the app that makes room for it, so nothing else moves; carry it wherever you want it. Hold it
  to remove it. Android gives shortcuts only to the phone's home app, so all of this works once
  Thumb Launcher is that.
- **Folders.** "Add to folder" makes one in the app's place. Tap it and it opens just above the
  bar, most used app nearest the thumb. Tap its name to rename or delete it; swipe down to
  close it.
- **Widget dock** (at the top, above the thumb's reach). A 4-column grid as tall as the room
  above the apps; at rest only the widgets themselves show, standing on the wallpaper. The round
  button of the bar brings the whole dock down to just above the bar, where each widget gets a card and the apps step
  aside: hold a widget to move it, it snaps to the grid and the others make room; drop it on
  **Remove** to take it out. **Add widget** and **Close** appear under them.
- **Launcher settings** (hold an empty spot, or tap the launcher's own icon among the apps):
  layout, hand, all apps always on the home screen or behind the button, wallpaper and how dark
  it is, tabs, gestures, hidden apps.
- **Colours** are the phone's own on Android 12 and later (the palette it draws from the
  wallpaper), a neutral dark set before that.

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
        HomeGrid          the Grid's home screen; SheetGrid: its sheet of every app
        FanMath, ColumnMath  the other two layouts
        Shelf             what the user arranged: what is on the home screen to stay and what was
                          taken off it, folders, hidden apps, tab choices
        Keys              the ids of shortcuts (an app's is its component and profile)
        Library           what belongs on the home screen and in each tab, and (settle) which
                          place each thing has: the one it had
        Categories        which tab an app falls into by itself
        Bar, Strip        the bottom bar and its scrolling tabs
        FolderGrid        an open folder's card
        Swipe, Bloom      gestures, and the timing of the menu's opening
        GridPlanner       widget snapping: who moves where, with the least movement
        Ranker, Initials  app order and first letters (any alphabet)
      LauncherActivity    saved settings, lists, menus, app launching, widget hosting
      HomeView            the layers, back to front, and the opening of the menu
      Backdrop            the light veil and the soft shadows over the wallpaper
      AppsView, BarUi     the app zone: home screen, apps, bar, tabs, gestures, carrying an app
      Ui, IconShadows     the palette (the phone's own when it has one), text and icons on a wallpaper
      FolderView          an open folder
      SettingsSheet       the launcher's settings
      DockLayer           the widget grid, its pills, moving and removing widgets
      WidgetFrame         the card around a widget: tap goes through, hold lifts it
      AppRepo, Store      installed apps and pinned shortcuts, icons, ranking; everything saved
      Shortcuts           adding and removing shortcuts; PinActivity answers "Add to home screen"
      SearchDialog        search that sits on top of the keyboard
      ClockTile, BatteryTile  the two built-in widgets
    app/src/test/         unit tests for core/
    ci/smoke.sh           the emulator check
    ci/pinhelper/         a tiny app the check uses to ask for a shortcut, as a browser would, and
                          to send touches with a touch screen's timing (a flick needs them)
    ci/filler/            two dozen stand-in apps, so the check has a list long enough to scroll
    ci/fixtures/          APKs of earlier versions, for the check of an update over each

The app zone is designed on a 412 x 915 artboard with the thumb's hinge at (432, 725) and a reach
of 440. `Metrics` scales that about the hinge to fit the real screen and mirrors it for the left
hand, so the Fan and the Column work in artboard units throughout. The Grid and its sheet are
laid out in plain dp. `Metrics` also shares the screen out between the apps and the widgets.

## Not in this version

- Dragging an app onto another to make a folder, or out of the apps onto the home screen; both
  are done from an app's menu.
- Icon packs, notification dots, resizing widgets, several home pages, a light theme.
- Shortcuts from apps that still answer the way they did before Android 8, and an app's request
  to add its own widget ("Add widget to home screen" inside an app); widgets are added from the
  launcher's own list.
- Locking the screen with a gesture (Android only allows it through accessibility or device-admin
  access).
