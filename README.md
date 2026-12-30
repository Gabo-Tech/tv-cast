# TV Cast — TV frame tools for Hezarfen Cast

This repository holds the "TV Cast" tools that extend
[Hezarfen Cast](https://github.com/yemredev/hezarfen-cast) 1.2.4.
Hezarfen Cast is free software under GPL-3.0. It mirrors the Linux desktop and
sound to a TV. These tools add a second mode: a full-size 1920x1080 **TV frame**
for the TV, with windows you can park on it and use with the mouse.

## What it adds

- **TV frame compositor** (`daemon/hezarfen_extend_compositor.py`):
  - Draws the windows that are parked on the TV onto a 1920x1080 frame, at 20 fps.
  - Hides those windows on the laptop screen. They stay hidden until you take
    them off the TV or the cast stops. Each window gets its old place, size and
    maximized state back.
  - Lays out one window as a full frame, or two or more in a grid. You can also
    choose side-by-side or stacked tiles.
  - Makes popup menus stay inside the TV frame.
- **Mouse on the TV**:
  - Press the button in the TV Parking panel to move the mouse to the TV.
  - The mouse does not leave the TV frame. Clicks on empty TV space do not reach
    the laptop.
  - Press **Esc** to send the mouse back to the laptop.
  - Menus and dialogs of TV windows work. Clicks go to the right TV window.
- **Window resizing on the TV**:
  - While the mouse is on the TV, drag any edge or corner of a TV window.
  - The new size is saved in the layout file and is kept across mouse sessions.
    It is reset when you choose a tile layout button or change the tile order.
  - A size hint shows the edge you will grab during a drag.
- **TV Parking panel** (`bin/tv-cast-parking`): a small always-on-top board.
  Drag cards or real app windows between "On the TV" and "On this laptop".
  Choose tile layouts, reorder tiles, and press the mouse button.
- **Control hub** (`bin/tv-cast-hub`): a small web server on port 8990 with a
  phone page and a JSON API. It can start mirror or extend mode, park and
  unpark windows, set the tile layout, and move the mouse.
- **Phone and tablet**:
  - `bin/tv-cast-gui`: a small desktop window for casting.
  - `bin/tvcast-mdns`: publishes `tvcast.local` on the local network.
  - `bin/tvcast-phone-setup`: installs the Android app over ADB when a phone is
    connected.
  - `android/`: source of the small Android remote app (a WebView plus a quick
    settings tile) and `android/build.sh` to build and sign it. It finds the
    laptop with mDNS (`_tvcast._tcp`).
- **`desktop/`**: launcher entries for the TV Cast window and the hub page.
- **`bin/tv-cast`**: command-line tool to cast the laptop screen to a Samsung
  DLNA TV through Hezarfen Cast.

## Files changed from Hezarfen Cast 1.2.4

| File | Status |
| :--- | :--- |
| `daemon/hezarfen_daemon.py` | Modified. Feeds raw frames into ffmpeg for the canvas backend, starts the compositor, restores hidden windows on startup, uses shared wallclock timestamps for audio and video. |
| `daemon/hezarfen_virtual_display.py` | Modified. The canvas window is always the full TV size, it is not kept below other windows, and its real rectangle is reported. |
| `daemon/hezarfen_extend_compositor.py` | New. The TV frame compositor. |

All other files are new tools written for this project.

## Requirements

- Linux with X11 (Hezarfen Cast needs X11 for this mode).
- Hezarfen Cast 1.2.4 installed.
- Python 3 with `python-xlib`, `Pillow` and GTK 3 (`python3-gi`).
- `ffmpeg`, `wmctrl`, `xdotool`, `xwininfo` (package `x11-utils`), `xrandr`
  (package `x11-xserver-utils`).
- For phone and tablet mirroring: `adb` and `scrcpy`.
- For the web hub and phone app: `avahi-utils` (for `tvcast.local`).

On Debian or Ubuntu:

```bash
sudo apt install python3-xlib python3-pil python3-gi gir1.2-gtk-3.0 ffmpeg wmctrl xdotool x11-utils x11-xserver-utils avahi-utils
```

## Install

1. Install Hezarfen Cast 1.2.4. If you used Hezarfen's `install.sh`, its files
   are in `~/.local/share/hezarfen-cast/`. A `.deb` package puts them in
   `/usr/lib/hezarfen-cast/`. The examples below use the user path; change it
   if your install is in `/usr/lib`.
2. Back up the two original daemon files, then copy the files here over them:

   ```bash
   DAEMON=~/.local/share/hezarfen-cast/daemon
   cp "$DAEMON/hezarfen_daemon.py" "$DAEMON/hezarfen_daemon.py.orig"
   cp "$DAEMON/hezarfen_virtual_display.py" "$DAEMON/hezarfen_virtual_display.py.orig"
   cp daemon/hezarfen_daemon.py daemon/hezarfen_virtual_display.py daemon/hezarfen_extend_compositor.py "$DAEMON/"
   ```

   The daemon imports the compositor from its own folder. If it is missing or
   its Python modules are missing, the daemon logs a warning and still runs.
3. Copy the tools to `~/.local/bin`:

   ```bash
   mkdir -p ~/.local/bin
   cp bin/* ~/.local/bin/
   chmod +x ~/.local/bin/tv-cast ~/.local/bin/tv-cast-gui ~/.local/bin/tv-cast-hub \
            ~/.local/bin/tv-cast-parking ~/.local/bin/tvcast-mdns ~/.local/bin/tvcast-phone-setup
   ```

4. Install the user services for the hub and the local name. The TV Parking
   panel uses the hub, so the hub must run before you open the panel.

   ```bash
   mkdir -p ~/.config/systemd/user
   cp systemd/*.service ~/.config/systemd/user/
   systemctl --user daemon-reload
   systemctl --user enable --now tvcast-hub.service tvcast-mdns.service
   ```

   The hub unit uses `DISPLAY=:0`. Change it or add `XAUTHORITY=...` if your
   desktop uses another display or X authority file. You can also skip the
   unit and run `tv-cast-hub` in a terminal.
5. Optional: install the desktop launchers.

   ```bash
   mkdir -p ~/.local/share/applications
   cp desktop/tv-cast.desktop desktop/tv-cast-remote.desktop ~/.local/share/applications/
   ```

   The remote launcher opens the hub page in Chrome in app mode. Set
   `BROWSER` to use another Chromium-based browser.
6. Restart Hezarfen Cast's daemon:

   ```bash
   systemctl --user restart hezarfen-daemon.service
   ```

## How to use

1. Start the TV stream in Extend mode:

   ```bash
   tv-cast start extend
   ```

   The TV shows the 1920x1080 TV frame. On the laptop, the frame window is
   called "Hezarfen 2nd Screen — TV background" and can be minimized.
2. Open the control hub at `http://tvcast.local:8990` (or
   `http://127.0.0.1:8990`). The hub must be running: the TV Parking panel
   talks to it. Then open the TV Parking panel in a terminal, or with the TV
   Cast Remote launcher:

   ```bash
   tv-cast-parking
   ```

3. Drag a window onto the TV area, or press **Show on TV**. It is now on the TV
   and disappears from the laptop screen.
4. Press **Mouse to TV** in the TV Parking panel. Move the mouse and drag
   window edges or corners to resize. Press **Esc** to bring the mouse back.
5. Press **Unpark** (or drag a card back down) to return a window to the
   laptop at its old place and size. Stop the cast with `tv-cast stop`.

The layout file is `~/.cache/hezarfen-cast-layout.json`. The parked window
list is in `~/.cache/hezarfen-cast-parked.json`. The compositor also reads
command files in `~/.cache/hezarfen-cast-park.json`,
`~/.cache/hezarfen-cast-unpark.json` and `~/.cache/hezarfen-cast-mouse.json`,
so other front ends can drive it.

## Settings

- `TV_IP`: TV address for `tv-cast` (skips discovery), for example
  `TV_IP=192.168.1.50 tv-cast start`.
- `TV_PHONE_SERIAL`, `TV_TABLET_SERIAL`: ADB serial or model text that marks
  your phone or tablet. Without them, the tools look for common Pixel model
  names.
- `TVCAST_APK`: path to the Android app package for `tvcast-phone-setup`.
  The default is `~/.local/share/tv-cast/tvcast.apk`.

## Android app

The source in `android/` is a single activity (`MainActivity.java`) and a
quick settings tile (`CastTileService.java`). The package is
`local.tvcast.remote`. It talks to the hub over the local network and finds
the laptop with mDNS (`_tvcast._tcp`).

To build and sign the app:

```bash
android/build.sh
```

The script needs the Android SDK (build-tools and a platform, `android-34` by
default) and a JDK. It reads the SDK path from `ANDROID_HOME` (default
`~/Android/Sdk`). The output is `android/build/tvcast.apk`. If you do not set
`KEYSTORE`, it makes a local debug key in `android/build/debug.keystore`. Use
your own release key for anything you share, and do not commit keys or APKs.

## License

GNU General Public License v3.0. See [LICENSE](LICENSE).
The modified Hezarfen Cast files stay under GPL-3.0-or-later, like the
original project. Hezarfen Cast is by jigerdev and contributors:
<https://github.com/yemredev/hezarfen-cast>.
