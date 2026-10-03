# Frog Casino (Android Port of Toodle & Twirl)

A clean, standard Android app port of **Toodle**, **Twirl**, and the **Weekly Stats** chart from [cozyui](https://github.com/jodie/cozyui), built with Kotlin and Jetpack Compose (Material 3).

## Features

### 1. Toodle (Todos)
- **4 Priority Levels**:
  - 🔴 **Urgent**: `toodle_urgent.md`
  - 🟢 **Frog**: `toodle_frog.md`
  - 🟠 **Normal**: `toodle_normal.md`
  - 🔵 **Snail**: `toodle_snail.md`
- **Identical Markdown Backing**:
  - Active items: `- [ ] todo item` (unchecked) or `- [x] todo item` (checked), and plain headers/notes.
  - Toggling items writes updates back directly to the corresponding `.md` file.
- **Completing & Archiving Todos ("File Creation for Completed Todos")**:
  - Sweep / Archive button moves checked todos into `toodle_done/YYYY-MM-DD_<tag>.md` (e.g. `toodle_done/2026-09-09_urgent.md`).
  - Formatted as `- [x] <text>\n` in the done files.
  - Strips completed items from the active todo lists.
- **Gold Star Tally**: Counts today's completed todos across priorities.
- **Dice Roll**: Randomly picks an eligible task from your active list and highlights it.

### 2. Twirl (Prize Wheel)
- **Running Frogpoints Total**:
  - Backed by `frogpoints.md` (or `../frogpoints.md`).
  - Serialized as `{total}\n`.
- **Interactive Prize Wheel**:
  - 6 segments with values: `1, 2, 4, 8, 16, 100` frogpoints.
  - Colors matching cozyui: Cyan (1), Lavender (2), Rose (4), Orange (8), Cream (16), Lime (100).
  - Physics deceleration animation with pointer landing indicator.
  - Automatically recommends a spin whenever an **Urgent** or **Frog** todo is completed.

### 3. Stats (Weekly Stacked Bar Graph)
- **"Done This Week"**:
  - 7 columns from Sunday to Saturday (`S, M, T, W, T, F, S`).
  - Stacked bar chart by priority:
    - Urgent (Crimson) on bottom
    - Frog (Green)
    - Normal (Orange)
    - Snail (Blue) on top
  - Total count rendered above each day's bar.
  - Tap any bar to view the exact completed tasks archived for that day.
  - Navigate between previous and next weeks.

### 4. Storage & Vault Sync
- **Storage Access Framework (SAF)**: Pick your Syncthing / Obsidian vault directory (e.g. `RemoteVault` or `✅ Toodle/`) via the Android system folder picker.
- **Direct File Path**: Enter a local path (e.g. `/sdcard/Documents/RemoteVault/✅ Toodle/`).
- **Internal Storage**: Works standalone without setup, with sample files available.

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
