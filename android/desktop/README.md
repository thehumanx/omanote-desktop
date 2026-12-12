# omanote for desktop (first cut)

The Android app on the desktop: every screen comes from the shared `:ui` module (Compose
Multiplatform), so what the phone has, the desktop has. In a wide window the phone's column sits
centred over the full-window scene. Escape is the phone's back gesture.

On desktop: reminders are desktop notifications (with Done and Snooze) while the app is open; the
profile photo comes from a file; a touchscreen drags to scroll. Not on desktop: scanning a pairing
code (the laptop shows its code; the phone scans it) and sharing into omanote from other apps
(paste a link into the composer instead).

## How it differs from the phone

Same screens and data, a computer's ways (all behind `isDesktop` in `android/ui`; the phone is
untouched):

- **Sidebar** with every section and its count (an icon rail on narrower windows; the phone layout
  below 760 px). The pull-down row is off while it shows.
- **Menus open where you click** instead of drawers from the bottom; right-click a todo, note,
  event, page or bookmark for its actions. Your name in the sidebar opens the profile menu
  (theme, background, help, policies).
- **A frame with cards** (spec `2026-12-11-zen-shell-design`): the sidebar is the window's frame;
  the screen, a page beside it and the link panel sit on it as rounded cards (with a scene, a light
  wash instead of a fill). The sidebar folds to its icons by hand from a disc on its edge, shown
  only while the pointer is near it, and slides as it folds (`sideNavCollapsed` in the window prefs).
- **Tabs in the sidebar:** each page opened gets a tab under Open pages; bookmarks can be pinned
  under Pinned (a bookmark's menu → Pin to sidebar). Both are kept in the window prefs
  (`openPages`, `pinnedLinks`), on this computer only. Settings → Appearance → Sidebar shows the
  sections as a List or as Tiles.
- **Pages open beside the screen** (with room for 400 dp of page; otherwise over everything with
  their ✕); the sidebar and sections stay usable. The canvas's own Search hides beside the sidebar.
- **Links open in a panel** on the right (Open links in app), with a draggable divider.
- **Folders open beside the list** (with the sidebar showing): the folders stay on the left, the
  open one fills the right with its actions as buttons. A folder on Today opens there too.
- **Sheets** sit in the middle of the window. The background previewer has arrows, and a
  two-finger swipe on the touchpad steps through the backgrounds.
- **Words** say click, not tap; tips about swiping, pulling or sharing from other apps don't show.
- **Keyboard:** Esc goes back, Ctrl+N writes, Ctrl+K or Ctrl+F searches, Ctrl+, opens Settings,
  Ctrl+1–6 open Today, Todos, Notes, Bookmarks, Events and Pages.

## Install it (Linux)

`./gradlew :desktop:packageLinuxTarGz` makes `desktop/build/compose/binaries/main/tar/omanote-<version>-linux-x64.tar.gz`
(the app with its own Java runtime). Unpack it and run `./install.sh`: no root, installs for your
user, adds an `omanote` command and a menu entry. CI also builds a `.deb` (`desktop-packages` job).

## Run it from the repo

```bash
cd android && ./gradlew :desktop:run
```

Needs JDK 17. There is no installer yet.

## Where its data lives

`~/.local/share/omanote/` (or `$XDG_DATA_HOME/omanote`):

- `omanote.db`: the same database the phone uses.
- `images/`: pictures pages use.
- `omanote.settings.properties`, `omanote.ui.properties`: settings (theme, scene, tips).
- `sync-key.p12`: this computer's sync key, readable only by you. Don't copy it to another
  computer: a copied database with no key becomes a new device and has to pair again.

## Pair it with your phone

The phone needs the `omanote dev` build (`com.omanote.app.dev`). It installs next to the Play app
with its own, empty data, so your real notes are never touched:

```bash
cd android && ./gradlew :app:assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Then, with both on the same Wi-Fi:

1. On the laptop: Settings → Sync → Pair a device. A QR code shows.
2. On the phone (omanote dev): Settings → Sync → Pair a device → Scan a code, and scan it.
3. Both say "Paired with …". Keep both apps open: what you write on one shows on the other within
   a few seconds.

### Firewall

The desktop listens on fixed ports so a firewall can let the phone in: **47231/tcp** for sync,
**47232/tcp** for pairing, and **5353/udp** for finding devices (mDNS). With ufw:

```bash
sudo ufw allow 5353/udp
sudo ufw allow 47231:47232/tcp
```

If pairing hangs on "Pairing with …" on the phone, this is the usual cause.

## Sharp text on Hyprland

With a fractional scale, Hyprland stretches Java (XWayland) windows and the text blurs. Add this to
`~/.config/hypr/hyprland.conf`; the app then scales itself to your monitor:

```
xwayland {
    force_zero_scaling = true
}
```

`OMANOTE_SCALE=1.25 ./gradlew :desktop:run` overrides the scale.

## Tests

```bash
cd android && ./gradlew :desktop:test
```

`ScreenshotTest` renders each section in light and dark, and a wide window, to `desktop/build/screenshots/`.
