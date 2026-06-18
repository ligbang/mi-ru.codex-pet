# Miru Pet

Miru Pet is a small desktop pet project built around Codex-compatible pet packages. It includes a standalone Windows desktop pet, an Android floating pet, and helper scripts for working with Codex pet spritesheets.

## Features

- Windows standalone transparent desktop pet
- Android floating pet overlay, similar to a desktop pet
- Codex-style pet package support under `pets/*.codex-pet`
- Multiple animation states from an `8 x 9` spritesheet
- Global Windows hotkeys for movement and actions
- Random idle action loop
- Portable Windows exe build
- Android touch controls and overlay permission flow
- Spritesheet frame exporter

## Pet Package Format

Pet packages use the same simple structure as Codex custom pets:

```text
pets/example.codex-pet/
  pet.json
  spritesheet.webp
```

Example `pet.json`:

```json
{
  "id": "example",
  "displayName": "Example Pet",
  "description": "A Codex-compatible animated pet.",
  "spritesheetPath": "spritesheet.webp",
  "kind": "animal"
}
```

The spritesheet layout is fixed:

- `8` columns
- `9` rows
- row `0`: idle
- row `1`: running right
- row `2`: running left
- row `3`: waving
- row `4`: jumping
- row `5`: failed
- row `6`: waiting
- row `7`: running
- row `8`: review

## Windows Standalone Pet

Run from source:

```powershell
.\run-standalone-pet.ps1
```

Or double-click:

```text
run-standalone-pet.bat
```

Stop it:

```powershell
.\stop-standalone-pet.ps1
```

Or double-click:

```text
stop-standalone-pet.bat
```

Controls:

- Drag the pet with the left mouse button
- Right-click the pet for menu actions
- `Ctrl+Alt+0`: switch pet
- `Ctrl+Alt+1`: move left
- `Ctrl+Alt+2`: move right
- `Ctrl+Alt+3`: idle
- `Ctrl+Alt+4`: wave
- `Ctrl+Alt+5`: jump
- `Ctrl+Alt+6`: wait
- `Ctrl+Alt+7`: run
- `Ctrl+Alt+8`: failed
- `Ctrl+Alt+9`: review

Runtime state:

- `pet-window.json` stores the selected pet and last position
- `MiruPet.log` is created next to the exe if startup fails

Do not copy an old `pet-window.json` between computers. It stores the screen position for one machine. New builds clamp old positions back onto the current screen, but a clean copy is still better.

## Build Windows EXE

Build a portable Windows package:

```powershell
.\build-exe.ps1
```

Output:

```text
dist\MiruPet\
  MiruPet.exe
  _internal\
  pets\
  README.txt
```

Copy the whole `dist\MiruPet` folder to another Windows computer and run:

```text
MiruPet.exe
```

The generated package includes Python, PySide6, Pillow, and the pet resources needed at runtime.

## Android App

Android source lives in:

```text
android-pet-app
```

The app has two modes:

- Control page: opens when you tap the app icon
- Floating pet: runs as an Android overlay after overlay permission is granted

Build debug APK:

```powershell
$env:JAVA_HOME='C:\tmp\tools\jdk17\jdk-17.0.19+10'
$env:ANDROID_HOME='C:\tmp\tools\android-sdk'
$env:PATH="$env:JAVA_HOME\bin;C:\tmp\tools\gradle-8.10.2\bin;$env:ANDROID_HOME\platform-tools;$env:PATH"
cd android-pet-app
gradle --no-daemon assembleDebug
```

Install to a connected Android device:

```powershell
D:\platform-tools\adb.exe connect 192.168.5.241:5555
D:\platform-tools\adb.exe install -r .\app\build\outputs\apk\debug\app-debug.apk
D:\platform-tools\adb.exe shell appops set com.miru.pet SYSTEM_ALERT_WINDOW allow
D:\platform-tools\adb.exe shell am start -n com.miru.pet/.PetActivity
```

For a normal Android setup, replace the `JAVA_HOME`, `ANDROID_HOME`, Gradle path, and adb path with your local installation.

## Codex Overlay Hotkey Helper

`pet-hotkeys.ps1` is a workaround for moving Codex's built-in avatar overlay by editing Codex's saved global state:

```powershell
powershell -ExecutionPolicy Bypass -File .\pet-hotkeys.ps1
```

This script is separate from the standalone desktop pet. Depending on the Codex version, Codex may keep overlay position in memory until the overlay or app is restarted.

## Export Frames

Split `spritesheet.webp` into transparent PNG frames:

```powershell
.\export-codex-pet-frames.ps1
```

Output:

```text
single-cat-frames
```

## Troubleshooting

If Windows `MiruPet.exe` does not appear:

1. Check whether `MiruPet.log` exists next to the exe.
2. Delete `pet-window.json` and run again.
3. Make sure the whole `dist\MiruPet` folder was copied, not only `MiruPet.exe`.
4. Keep the `pets` folder next to the exe.

If Android shows two pets:

- The full-screen touch pet and overlay pet should not run at the same time.
- Open the app control page and use the overlay/full-screen buttons to switch modes.

## Publish To GitHub

After logging in with GitHub CLI:

```powershell
gh auth login
.\publish-github.ps1
```

Use a custom repository name:

```powershell
.\publish-github.ps1 my-repo-name
```

## License

MIT. See [LICENSE](LICENSE).
