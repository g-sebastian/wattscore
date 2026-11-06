# 🃏 Watten App – Android

Eine einfache Watten-Punktezähl-App für Android (Pixel 8).

## Features
- ✅ Punkte vergeben: +2, +3, +4, +5 und -2 pro Team
- ✅ Anzeige „GESPANNT" ab 13 Punkten (orange)
- ✅ Anzeige „GEWONNEN" ab 15 Punkten (gold) mit Speicher-Dialog
- ✅ Spielhistorie lokal gespeichert (SharedPreferences)
- ✅ Gesamtstatistik: wer hat wie viele Spiele gewonnen
- ✅ Teamnamen anpassen (lang drücken auf den Namen)
- ✅ Dark-Mode Design

---

## Setup (Android Studio)

### Voraussetzungen
1. **Android Studio** herunterladen: https://developer.android.com/studio
2. Beim ersten Start: Android SDK installieren (automatisch angeboten)

### Projekt öffnen
1. Diesen Ordner `WattenApp/` in Android Studio öffnen:
   `File → Open → WattenApp Ordner auswählen`
2. Warten bis Gradle sync abgeschlossen ist (~1-2 Min)

### Auf Pixel 8 installieren
**Option A – USB-Kabel (empfohlen):**
1. Am Pixel 8: `Einstellungen → Über das Telefon → Build-Nummer` 7x tippen → Developer Options aktivieren
2. `Einstellungen → Entwickleroptionen → USB-Debugging` einschalten
3. Pixel 8 per USB mit PC verbinden
4. In Android Studio oben das Gerät auswählen → ▶ Run drücken

**Option B – Wireless:**
1. Pixel 8 und PC im selben WLAN
2. `Einstellungen → Entwickleroptionen → Wireless Debugging` aktivieren
3. In Android Studio: `Device Manager → Pair using Wi-Fi`

---

## Projektstruktur

```
WattenApp/
├── app/src/main/
│   ├── java/com/watten/app/
│   │   ├── MainActivity.java      ← Hauptspiel-Logik
│   │   ├── HistoryActivity.java   ← Spielhistorie
│   │   └── HistoryEntry.java      ← Datenmodell
│   ├── res/
│   │   ├── layout/
│   │   │   ├── activity_main.xml
│   │   │   ├── activity_history.xml
│   │   │   └── item_history.xml
│   │   ├── drawable/
│   │   │   └── card_background.xml
│   │   └── values/
│   │       ├── strings.xml
│   │       └── themes.xml
│   └── AndroidManifest.xml
└── app/build.gradle               ← Dependencies (Gson, RecyclerView)
```

---

## Spielregeln (implementiert)
| Punkte | Bedeutung |
|--------|-----------|
| +2     | Normal gewonnen |
| +3     | Mit Schnapser |
| +4     | Höherer Wert |
| +5     | Maximalpunkte |
| -2     | Verloren / Abzug |
| ≥ 13   | ⚠️ Gespannt! |
| ≥ 15   | 🏆 Spiel beendet |

---

## Tipps zur Erweiterung
- Weitere Punkte-Optionen → Buttons in `activity_main.xml` + `MainActivity.java`
- Anderes Farbschema → `themes.xml` und Button `backgroundTint` anpassen
- Mehr als 2 Teams → `HistoryEntry` + UI erweitern
