# WattScore

An Android score-keeping app for **Watten**, the traditional Bavarian/Austrian card game.

<p float="left">
  <img src="docs/screenshot-main.webp" alt="Scoreboard" width="250" />
  <img src="docs/screenshot-history.webp" alt="Game history by matchup" width="250" />
  <img src="docs/screenshot-matchup.webp" alt="Games of a single matchup" width="250" />
</p>

## Features

- Award points per team with one tap: **+2, +3, +4, +5** or **−2**, with undo that survives switching tabs and restarting the app
- **"Gespannt"** indicator once a team reaches 13 points
- Win detection at **15 points**, with the option to save the game
- **Several matchups in tabs**, so different groups can keep separate scores
- **Game history** grouped by matchup, stored locally on the device
- **Statistics** per matchup: wins, total points and win rate
- **Export and import** of the full history
- **Rename teams** with a long press on the team name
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
│   ├── MainActivity.java      # Scoreboard and game logic
│   ├── HistoryActivity.java   # Saved games and statistics
│   ├── GameSession.java       # State and scoring logic of a game, incl. undo
│   ├── UndoStep.java          # A single step that can be undone
│   └── HistoryEntry.java      # Data model for a finished game
└── res/                       # Layouts, drawables, strings, themes
```

## Building

1. Clone the repository and open it in [Android Studio](https://developer.android.com/studio).
2. Let the Gradle sync finish.
3. Select an emulator or a connected device and click **Run**.

Debug builds work out of the box. Release signing reads a local `keystore.properties` that is not part of this repository.

## About this project

I built WattScore with AI assistance (Claude). I chose plain Java on purpose, so I can follow every line of the code and use the project to practise Java.
