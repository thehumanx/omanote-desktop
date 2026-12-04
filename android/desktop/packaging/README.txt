omanote for Linux

Install:  ./install.sh   (no root needed; installs for your user)
Run:      omanote, or open it from your app menu
Data:     ~/.local/share/omanote

On Hyprland with a fractional scale, add to ~/.config/hypr/hyprland.conf for sharp text:
  xwayland { force_zero_scaling = true }

Icons: omanote.ico (Windows) and omanote.icns (macOS) are made from omanote.png by
  python3 make-icons.py   (in this folder; needs vips)
