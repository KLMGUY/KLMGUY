# Resolution tracker

Track three daily goals: training, Bible reading and 8 hours of sleep.

- `server/`: small sync server (Python 3.9+, no dependencies)
- `gnome-extension/`: top-bar widget for GNOME 45 or newer
- `android/`: app with a home-screen widget and a daily reminder (Android 10 or newer)

The widget and the app keep their own copy of the data, so both work offline.
They sync when the server is reachable. If both change the same item, the newest
edit wins. A day is "perfect" when all three goals are met. An unfinished today
does not break your streak.
The calendar shows the whole year: the greener the day, the more goals you met. Click or
tap a day to see or change it. Log sleep on the day you wake up.

## 1. Server

Run it on **one** machine that your phone and desktop can both reach.

### On a NAS with Docker (such as UGREEN)

1. Create a folder on the NAS, for example `docker/resolution-tracker`, and copy
   `server/server.py` and `server/docker-compose.yml` into it.
2. In the NAS's Docker app, create a project from that folder and its
   `docker-compose.yml`, then start it. Over SSH, run `sudo docker compose up -d` in the folder.
3. Open the container's log. The first line is your token.

The server's address is the NAS's address with port 8787, such as `192.168.1.20:8787`.
Reserve that address for the NAS in your router so it does not change. Your data is in
the `data` folder next to `docker-compose.yml`.

### On a Linux computer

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

Your data is in `~/.local/share/resolution-tracker-server/tracker.db`.

### Either way

The connection is plain HTTP, so **do not open the port to the internet**. At home
the phone syncs over Wi-Fi. To sync from elsewhere, use a VPN such as Tailscale or WireGuard.
Include the data in your backups.

## 2. GNOME widget

```sh
./gnome-extension/install.sh
```

Log out and back in, then run:

```sh
gnome-extensions enable resolution-tracker@klmguy.github.io
```

Click the check mark in the top bar, open **Settings** and enter the token. If the
server runs on another machine, such as a NAS, also change the address, for example to
`http://192.168.1.20:8787` (include `http://`).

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
