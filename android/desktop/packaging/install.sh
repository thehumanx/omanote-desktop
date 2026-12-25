#!/bin/sh
# Installs omanote for this user: the app in ~/.local/share/omanote-app, an `omanote` command in
# ~/.local/bin and a menu entry. Run it again to update; delete those three to remove it.
set -e
here="$(cd "$(dirname "$0")" && pwd)"
app="$HOME/.local/share/omanote-app"
rm -rf "$app" && mkdir -p "$app"
# With their dates: the start-up cache (lib/app/app.aot) is only used while they match.
cp -rp "$here/bin" "$here/lib" "$app/"
mkdir -p "$HOME/.local/bin" "$HOME/.local/share/applications" "$HOME/.local/share/icons/hicolor/512x512/apps"
# Java draws only a window's first size under tiling Wayland compositors (Hyprland, sway) unless
# told the window manager doesn't reparent; harmless everywhere else.
cat > "$HOME/.local/bin/omanote" <<EOS
#!/bin/sh
export _JAVA_AWT_WM_NONREPARENTING=1
exec "$app/bin/omanote" "\$@"
EOS
chmod +x "$HOME/.local/bin/omanote"
cp "$here/omanote.png" "$HOME/.local/share/icons/hicolor/512x512/apps/omanote.png"
sed "s|@BIN@|$HOME/.local/bin/omanote|" "$here/omanote.desktop" > "$HOME/.local/share/applications/omanote.desktop"
command -v update-desktop-database >/dev/null && update-desktop-database "$HOME/.local/share/applications" || true
echo "omanote is installed. Open it from your app menu, or run: omanote"
