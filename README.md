# WattScore

An Android score-keeping app for **Watten**, the traditional Bavarian/Austrian card game.

<p float="left">
  <img src="docs/screenshot-main.webp" alt="Scoreboard" width="250" />
  <img src="docs/screenshot-history.webp" alt="Game history by matchup" width="250" />
  <img src="docs/screenshot-matchup.webp" alt="Games of a single matchup" width="250" />
</p>

## Features

- Award points per team with one tap: **+2, +3, +4, +5** or **−2**, with undo that survives switching tabs and restarting the app
- Play to **11, 15 or 18 points**; the real final score is kept (13 + 4 = 17)
- **"Gespannt"** indicator from two points below the target, and win detection
- **Undo** for saving, resetting and deleting, too
- **Several matchups in tabs**, so different groups can keep separate scores
- **Game history** grouped by matchup and day, stored locally on the device
- **Statistics** per matchup: today's score, wins, total points, win rate and *Schneider*
- **Share** the result of an evening as text
- **Export and import** of the full history; games that already exist are skipped
- **Rename teams** by tapping the name, with recent teams to choose from
- The screen stays on while you play
- Dark mode design

## Tech stack

- **Java 17**, Android SDK (min SDK 26, target SDK 36)
- AndroidX AppCompat, Material Components
- Gson + SharedPreferences for local persistence
- Gradle, with R8 minification for release builds

## Project structure

```
app/src/main/
├── java/com/watten/app/
│   ├── MainActivity.java      # Scoreboard
│   ├── HistoryActivity.java   # Saved games, statistics, import and export
│   ├── GameSession.java       # State and scoring logic of a game, incl. undo
│   ├── UndoStep.java          # A single step that can be undone
│   ├── HistoryEntry.java      # Data model for a finished game
│   ├── MatchStats.java        # Wins, points and Schneider of a matchup
│   ├── GameDay.java           # Groups games by evening
│   ├── ShareText.java         # Text for sharing a result
│   ├── HistoryImport.java     # Reads and checks an exported history
│   ├── JsonLists.java         # Reads JSON lists, skipping damaged entries
│   └── Storage.java           # Loads and saves everything
└── res/                       # Layouts, drawables, strings, themes
```

## Building

1. Clone the repository and open it in [Android Studio](https://developer.android.com/studio).
2. Let the Gradle sync finish.
3. Select an emulator or a connected device and click **Run**.

Debug builds work out of the box. Release signing reads a local `keystore.properties` that is not part of this repository.

## About this project

I built WattScore with AI assistance (Claude). I chose plain Java on purpose, so I can follow every line of the code and use the project to practise Java.
