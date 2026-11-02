# Frog Casino

An Android version of the todo list, prize wheel and weekly chart from [cozyui](https://github.com/jodie/cozyui). It reads and writes the same markdown files, so both apps can share one synced folder.

## What it does

**Todos.** Four lists, one file each: `toodle_urgent.md`, `toodle_frog.md`, `toodle_normal.md` and `toodle_snail.md`. Lines like `- [ ] buy milk` are todos; anything else is shown as a note and left untouched. Checking a todo also logs it in `toodle_done/YYYY-MM-DD_<list>.md`. You can roll a die to pick a task for you, and undo the last delete with the Undo button next to the tabs.

**Prize wheel.** Checking an Urgent or Frog todo spins the wheel, which wins 1, 2, 4, 8, 16 or 100 frogpoints, added to the total in `frogpoints.md`. Checking another while it's still turning shows the current spin's points straight away and starts a new spin.

**Weekly chart.** Shows how many todos you finished each day, split by list. Tap a bar to see that day's tasks, or page back through earlier weeks.

**Budget.** A second tab with a running balance, kept in `budget.csv`. Each line is `description,amount,date[,category]`, with dates as `yyyy-mm-dd` and spending as negative amounts. Lines starting with `#`, blank lines and a header row (one whose third field is `date`) are ignored. The category suggestions come from the categories already in the file. A line the app can't read is shown as an error and kept as it is.

Recurring expenses go in `budget.conf`. Edit it with the repeat-calendar button at the top of the Budget tab, which starts you off with a commented example, or by hand in a text editor. Under each `[yyyy-mm-dd]` header, list monthly expenses like `Rent = 700` (a negative amount is income). From the first header's date, the balance counts down continuously at that section's monthly total, until the next header's date, where that section's total takes over. An empty section stops the countdown. Lines starting with `#` or `;` are comments.

```ini
[2026-06-25]
Rent = 700
Phone = 50

[2027-01-01]
Rent = 800
Phone = 50
```

## Where the files live

In the app's internal storage until you type a folder path in Settings, such as your Syncthing or Obsidian folder. A folder outside the app's own needs the "all files access" permission.

Files are re-read whenever you open the app and before every change, so edits from other devices are kept. A file the app can't read is shown as an error and never overwritten.

## Building

```bash
./gradlew installRelease       # build and install on a connected phone
./gradlew assembleDebug        # APK lands in app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # run the tests
```

Use the release build day to day: the debug one starts about 2.5× slower.
