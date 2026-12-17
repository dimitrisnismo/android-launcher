# Thumb Launcher

An Android home screen built around one rule: the thumb reaches the middle of the screen, two
thirds at most. Everything you tap sits inside that reach; what sits above it is only for looking.

## What is on the screen

- **App zone** (inside the reach line). Three layouts, switched with the control at the bottom:
  - **Cloud**: a bubble per app. The more an app is used, the bigger its bubble and the closer it
    sits to the thumb. Drag the cloud to bring far bubbles in.
  - **Fan**: three arcs around the thumb. Tools (search, notifications, settings, menu), the six
    most used apps, and a wheel holding every app from A to Z. Spin the wheel, or slide along the
    letters on its rim to jump.
  - **Column**: one row per app, most used at the bottom. The strip of letters on the thumb's side
    filters the list.
- **Widget dock** (above the reach line). A 4-column grid. Hold a widget to move it: it snaps to
  the grid and the others make room. Drop it on **Remove** to take it out. The **Widgets** handle
  pulls the whole dock down into reach; **Add widget** appears there.
- Hold an app for its menu (app info, uninstall). Hold empty space for the launcher's menu: add a
  widget, switch hands, hide the reach line, re-sort by use, set as home app.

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
        GridPlanner       widget snapping: who moves where, with the least movement
        Ranker, Initials  app order and first letters (any alphabet)
      LauncherActivity    settings, app launching, widget hosting, menus
      HomeView            the two layers and the scrim between them
      AppsView            draws the three layouts and handles their gestures
      DockLayer           the widget grid, its handle, moving and removing widgets
      WidgetFrame         the card around a widget: tap goes through, hold lifts it
      AppRepo             installed apps, icons, ranking
      SearchDialog        search that sits on top of the keyboard
      ClockTile, BatteryTile  the two built-in widgets
    app/src/test/         unit tests for core/
    ci/smoke.sh           the emulator check

The app zone is designed on a 412 x 915 artboard with the thumb's hinge at (432, 725) and a reach
of 440. `Metrics` scales that about the hinge to fit the real screen and mirrors it for the left
hand, so layout code works in artboard units throughout.

## Not in this version

- Locking the screen from the Fan (Android only allows it through device-admin or accessibility
  access); the fourth tool opens the launcher's menu instead.
- Resizing widgets, app shortcuts, notification dots, folders, wallpapers.
