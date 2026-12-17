# Signing key

Android only installs an update over an app when both are signed with the same key. So every
build of this launcher is signed with one fixed key, `thumb.keystore`, which lives here as text
(`thumb.keystore.b64`) and is decoded by the build.

The key and its password (`thumb-launcher`, alias `thumb`) are in the repository on purpose: it is
a private repository and the app is only ever installed by hand. Anyone who can read the
repository could sign an APK that Android would accept as an update of this launcher, so keep the
repository private. If the launcher is ever published, make a new key and keep it out of git.

To build on a computer instead of on GitHub:

    base64 -d signing/thumb.keystore.b64 > signing/thumb.keystore
    gradle assembleRelease
