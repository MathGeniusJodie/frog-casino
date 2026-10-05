# Frog Casino (Android Port of Toodle & Twirl)

An Android port of **Toodle**, **Twirl**, and the **Weekly Stats** chart from [cozyui](https://github.com/jodie/cozyui), built with Kotlin and Jetpack Compose (Material 3). It works on the same markdown files as cozyui, so the two can share a synced folder.

## Features

### 1. Toodle (Todos)
- **4 Priority Levels**:
  - 🚨 **Urgent**: `toodle_urgent.md`
  - 🐸 **Frog**: `toodle_frog.md`
  - ☑️ **Normal**: `toodle_normal.md`
  - 🐌 **Snail**: `toodle_snail.md`
- **Markdown Backing**:
  - `- [ ] todo item` / `- [x] todo item` lines are todos (indented ones too). Any other run of lines is shown as a note.
  - Files are edited in place: changing one item rewrites only that item's lines. Blank lines, indentation, line endings and everything else are written back exactly as they were.
  - The file is the source of truth. Every change re-reads the file first and is applied to what is there, so edits synced in from another device are kept.
  - A file that can't be read is shown as an error and is never written to.
- **Archiving**:
  - The sweep button moves checked todos into `toodle_done/YYYY-MM-DD_<tag>.md` (e.g. `toodle_done/2026-09-09_urgent.md`) as `- [x] <text>` lines, filed under the day each todo was checked on this device. Todos checked elsewhere are filed under today.
- **Gold Star Tally**: Todos completed today, archived or not. It uses the same definition as the stats chart.
- **Dice Roll**: Randomly picks an unfinished task and highlights it.
- **Undo**: Deleting an item offers an undo.

### 2. Twirl (Prize Wheel)
- **Running Frogpoints Total**:
  - Backed by `frogpoints.md`, or `frogpoints.md` in the parent folder when using a direct file path.
  - Serialized as `{total}\n`. A file that doesn't hold a whole number is reported and left alone.
- **Earned Spins**:
  - Completing an **Urgent** or **Frog** todo earns one spin. Each todo pays out once; unchecking and rechecking it earns nothing more.
  - Unspent spins are shown on the Twirl tab and kept across restarts.
- **Prize Wheel**:
  - 6 segments with values: `1, 2, 4, 8, 16, 100` frogpoints.
  - Colors matching cozyui: Cyan (1), Lavender (2), Rose (4), Orange (8), Cream (16), Lime (100).
  - The result is saved before the wheel starts turning, so leaving the screen mid-spin loses nothing.

### 3. Stats (Weekly Stacked Bar Graph)
- **"Done This Week"**:
  - 7 columns from Sunday to Saturday.
  - Stacked bar chart by priority: Urgent on the bottom, then Frog, Normal, Snail.
  - Total count above each day's bar. Tap a bar to see that day's completed tasks.
  - Navigate back through previous weeks.

### 4. Storage & Vault Sync
- **Picked Folder (Storage Access Framework)**: Pick your Syncthing / Obsidian vault directory via the Android system folder picker. Access is kept across restarts. A picked folder can't reach files in its parent folder.
- **Direct File Path**: Enter a path to an existing folder (e.g. `/sdcard/Documents/RemoteVault/✅ Toodle/`). Needs the "all files access" permission, which the app sends you to grant.
- **Internal Storage**: Works standalone without setup, with sample files on first run.

Files are re-read every time the app comes to the foreground and before every change. There is no background watching: changes synced in while a screen is open appear on the next reload.

Per-device bookkeeping (which day a todo was checked, unspent spins) lives in the app's private storage, not in the vault.

## Building & Installing

Build debug APK:
```bash
./gradlew assembleDebug
```
Output location:
`app/build/outputs/apk/debug/app-debug.apk`

Run unit tests:
```bash
./gradlew testDebugUnitTest
```
