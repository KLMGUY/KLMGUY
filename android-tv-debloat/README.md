# Android TV Box Debloat

Removes preinstalled bloat from an Android TV box over ADB. Works without root and can be fully undone.

## 1. Prepare the box
1. **Settings → Device Preferences → About** → click **Build** 7 times.
2. **Settings → Developer options** → turn on **USB debugging** (and **Network/ADB debugging** if shown).
3. Note the box's IP address under **Settings → Network**.

## 2. Prepare your computer
Install [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools) so `adb` works in a terminal.

## 3. Run it
Optionally edit `bloat-list.txt` first: put `#` in front of any app you want to keep.

**Mac / Linux**
```bash
./debloat.sh 192.168.1.50
```
**Windows (PowerShell)**
```powershell
powershell -ExecutionPolicy Bypass -File .\debloat.ps1 192.168.1.50
```
Accept the prompt on the TV. The script backs up your package list, shows what it found, and asks before removing anything.

## Undo
```bash
./debloat.sh 192.168.1.50 restore          # Mac/Linux
.\debloat.ps1 192.168.1.50 restore         # Windows
```
A factory reset also restores everything.
