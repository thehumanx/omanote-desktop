# omanote for Windows, macOS and Linux

omanote is a canvas for your thoughts: one page for each day, where your todos, notes, links,
events and pages land in the order you save them. It keeps everything on your devices, and your
phone and computer sync over your Wi-Fi.

## Download

Get the latest version from **[omanote.com/download](https://omanote.com/download)**, or from the
[releases](https://github.com/thehumanx/omanote-desktop/releases/latest) here:

| | File |
|---|---|
| Windows 10 and 11 | `omanote-windows-x64.msi` |
| Mac with an Apple chip | `omanote-macos-arm64.dmg` |
| Mac with Intel | `omanote-macos-x64.dmg` |
| Linux (any) | `omanote-linux-x64.AppImage` |
| Ubuntu and Debian | `omanote-linux-amd64.deb` |

The app isn't signed by Apple or Microsoft yet, so the first time you open it your computer warns
you once. The [guide](https://omanote.com/guide/desktop) says what to do. Once installed, omanote
updates itself: every update is checked against its signature before it installs.

On Linux, links open beside omanote through the system's WebKitGTK, which plays video with the
system's GStreamer plugins. The `.deb` brings them in. With the AppImage, if a video says it can't
play, install them: on Arch, `gst-plugins-good gst-plugins-bad gst-libav`; on Ubuntu and Debian,
`gstreamer1.0-plugins-good gstreamer1.0-plugins-bad gstreamer1.0-libav`.

The Android app is at [omanote.com](https://omanote.com).

## This repository

This is where the installers are built. It is not open source; see [NOTICE](NOTICE). Issues and
pull requests aren't monitored here; write to omanote@iambishistha.com.
