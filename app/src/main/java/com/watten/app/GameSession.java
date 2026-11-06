package com.watten.app;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class GameSession {
    public String id;
    public String label;          // "Spiel 1", "Spiel 2" or custom
    public String team1Name;
    public String team2Name;
    public int score1;
    public int score2;
    public List<String> moves1;   // newest first, e.g. ["+5", "+3", "-2"]
    public List<String> moves2;
    public boolean active;        // currently selected tab

    /**
     * Merkt sich, ob der Gewinner-Dialog fuer den aktuellen Punktestand
     * schon gezeigt wurde. Ohne dieses Flag ging der Dialog nach einem
     * "Abbrechen" bei jedem weiteren Tippen erneut auf.
     */
    public boolean winAnnounced;

    public GameSession(String id, String label, String t1, String t2) {
        this.id           = id;
        this.label        = label;
        this.team1Name    = t1;
        this.team2Name    = t2;
        this.score1       = 0;
        this.score2       = 0;
        this.moves1       = new ArrayList<>();
        this.moves2       = new ArrayList<>();
        this.active       = true;
        this.winAnnounced = false;
    }

    /**
     * Gson erzeugt Objekte OHNE den Konstruktor aufzurufen. Felder, die im
     * gespeicherten JSON fehlen (z. B. weil es aus einer aelteren Version
     * stammt), bleiben deshalb null bzw. 0.
     *
     * Konkret hiess das bisher: ein Spielstand aus dem alten "sessions"-Key
     * ohne moves-Listen fuehrte beim ersten Punkte-Tippen zu einer
     * NullPointerException in addPoints().
     *
     * Diese Methode fuellt fehlende Felder mit sinnvollen Werten auf und
     * wird nach jedem Laden aufgerufen.
     */
    public void sanitize(int maxScore) {
        if (id == null || id.trim().isEmpty()) {
            id = UUID.randomUUID().toString();
        }
        if (label == null || label.trim().isEmpty()) {
            label = "Spiel";
        }
        if (team1Name == null || team1Name.trim().isEmpty()) {
            team1Name = "TEAM 1";
        }
        if (team2Name == null || team2Name.trim().isEmpty()) {
            team2Name = "TEAM 2";
        }
        if (moves1 == null) {
            moves1 = new ArrayList<>();
        }
        if (moves2 == null) {
            moves2 = new ArrayList<>();
        }
        moves1.removeIf(java.util.Objects::isNull);
        moves2.removeIf(java.util.Objects::isNull);

        // Punktestaende auf den gueltigen Bereich zurechtstutzen, falls
        // manipulierte oder beschaedigte Daten geladen wurden.
        score1 = Math.min(maxScore, Math.max(0, score1));
        score2 = Math.min(maxScore, Math.max(0, score2));
    }
}
