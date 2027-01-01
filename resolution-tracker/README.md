# Resolution tracker

Track three daily goals: training, Bible reading and 8 hours of sleep.

- `server/`: small sync server (Python 3.9+, no dependencies)
- `gnome-extension/`: top-bar widget for GNOME 45 or newer
- `android/`: app with a home-screen widget and a daily reminder (Android 10 or newer)

The widget and the app keep their own copy of the data, so both work offline.
They sync when the server is reachable. If both change the same item, the newest
edit wins. A day is "perfect" when all three goals are met. An unfinished today
does not break your streak. Log sleep on the day you wake up.

## 1. Server

On a machine your phone can reach (your GNOME desktop is fine):

```sh
./server/install.sh
```

This starts a systemd user service on port 8787 and prints your token and the
machine's addresses. To see the token again:

```sh
python3 server/server.py --show-token
```

If the machine has a firewall, allow port 8787, for example `sudo ufw allow 8787/tcp`.
To keep the server running while you are logged out, run `loginctl enable-linger`.

The connection is plain HTTP, so **do not open the port to the internet**. At home
the phone syncs over Wi-Fi. To sync from elsewhere, use a VPN such as Tailscale or WireGuard.

Your data is in `~/.local/share/resolution-tracker-server/tracker.db`. Include it in your backups.

## 2. GNOME widget

```sh
./gnome-extension/install.sh
```

Log out and back in, then run:

```sh
gnome-extensions enable resolution-tracker@klmguy.github.io
```

Click the check mark in the top bar, open **Settings** and enter the token. Change
the address only if the server runs on another machine.

## 3. Android app

Open `android/` in Android Studio and press Run, or build the APK with the Android
SDK and JDK 17 or newer:

```sh
cd android
./gradlew assembleDebug
# result: app/build/outputs/apk/debug/app-debug.apk
```

In the app, open **Settings** and enter the server's address (such as
`192.168.1.20:8787`) and the token. To add the widget, long-press the home screen
and choose Widgets.

Each computer signs debug builds with its own key. To install a build from a
different computer, sync, uninstall the old app, then install the new one.

## Tests

```sh
(cd server && python3 -m unittest)
(cd gnome-extension && node --test)
(cd android && ./gradlew testDebugUnitTest)
```
