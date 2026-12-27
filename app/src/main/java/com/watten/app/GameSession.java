package com.watten.app;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class GameSession {
    /** Undo-Verlauf begrenzen, damit er bei langen Abenden nicht unbegrenzt waechst. */
    static final int UNDO_LIMIT = 50;
    private static final int MAX_STORED_SCORE = 99;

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

    /**
     * Undo-Verlauf dieses Spiels, neuester Schritt zuletzt. Gehoert zum Spiel
     * und wird mitgespeichert, damit "Rueckgaengig" auch nach einem Tabwechsel,
     * einem Besuch in der Historie oder einem Neustart der App funktioniert.
     */
    public List<UndoStep> undoSteps;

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
        this.undoSteps    = new ArrayList<>();
    }

    /**
     * Schreibt einem Team Punkte gut oder zieht sie ab, nie unter 0.
     *
     * Das Ziel darf ueberschritten werden: wer bei 13 steht und 4 macht, hat
     * mit 17 gewonnen. Danach ist Schluss - Pluspunkte sind erst wieder
     * moeglich, wenn der Stand durch Abzug oder Rueckgaengig unter das Ziel
     * faellt.
     *
     * @return die tatsaechliche Differenz; 0, wenn sich nichts geaendert hat
     */
    public int addPoints(int team, int points, int target) {
        if (points > 0 && isOver(target)) {
            return 0;
        }
        int before = (team == 1) ? score1 : score2;
        int after = Math.max(0, before + points);
        int delta = after - before;
        if (delta == 0) {
            return 0;
        }

        // Vor dem Schritt noch nicht entschieden? Dann ist auch kein Sieg gemeldet.
        // Wichtig, wenn zwischendurch das Spielziel geaendert wurde.
        if (!isOver(target)) {
            winAnnounced = false;
        }
        undoSteps.add(new UndoStep(team, delta, winAnnounced));
        while (undoSteps.size() > UNDO_LIMIT) {
            undoSteps.remove(0);
        }

        String entry = (delta > 0 ? "+" : "") + delta;
        if (team == 1) {
            score1 = after;
            moves1.add(0, entry);
        } else {
            score2 = after;
            moves2.add(0, entry);
        }

        // Faellt der Stand wieder unter das Ziel, darf der Gewinner-Dialog
        // erneut kommen.
        if (!isOver(target)) {
            winAnnounced = false;
        }
        return delta;
    }

    public boolean isOver(int target) {
        return score1 >= target || score2 >= target;
    }

    /** Name des fuehrenden Teams oder "Unentschieden". */
    public String leader() {
        return HistoryEntry.winnerOf(team1Name, score1, team2Name, score2);
    }

    public boolean canUndo() {
        return !undoSteps.isEmpty();
    }

    /** Der Schritt, den undo() als naechstes zuruecknimmt, oder null. */
    public UndoStep nextUndo() {
        return canUndo() ? undoSteps.get(undoSteps.size() - 1) : null;
    }

    /** Macht den letzten Schritt rueckgaengig. @return false, wenn es keinen gibt */
    public boolean undo() {
        if (!canUndo()) {
            return false;
        }
        UndoStep step = undoSteps.remove(undoSteps.size() - 1);
        List<String> moves;
        if (step.team == 1) {
            score1 -= step.delta;
            moves = moves1;
        } else {
            score2 -= step.delta;
            moves = moves2;
        }
        if (!moves.isEmpty()) {
            moves.remove(0);
        }
        winAnnounced = step.winAnnouncedBefore;
        return true;
    }

    /** Kopie des Punktestands, um ein Speichern oder Zuruecksetzen umzukehren. */
    public GameSession copy() {
        GameSession copy = new GameSession(id, label, team1Name, team2Name);
        copy.restoreScores(this);
        return copy;
    }

    /** Uebernimmt Punkte, Protokoll und Undo-Verlauf, nicht aber die Namen. */
    public void restoreScores(GameSession other) {
        score1 = other.score1;
        score2 = other.score2;
        moves1 = new ArrayList<>(other.moves1);
        moves2 = new ArrayList<>(other.moves2);
        undoSteps = new ArrayList<>(other.undoSteps);
        winAnnounced = other.winAnnounced;
    }

    /** Setzt Punkte, Protokoll und Undo-Verlauf zurueck. Die Namen bleiben. */
    public void resetScores() {
        score1 = 0;
        score2 = 0;
        moves1.clear();
        moves2.clear();
        winAnnounced = false;
        undoSteps.clear();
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
    public void sanitize() {
        if (id == null || id.trim().isEmpty()) {
            id = UUID.randomUUID().toString();
        }
        if (label == null || label.trim().isEmpty()) {
            label = "Spiel";
        }
        team1Name = HistoryEntry.cleanName(team1Name);
        team2Name = HistoryEntry.cleanName(team2Name);
        if (team1Name.isEmpty()) {
            team1Name = "TEAM 1";
        }
        if (team2Name.isEmpty()) {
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
        if (undoSteps == null) {
            undoSteps = new ArrayList<>();
        }
        undoSteps.removeIf(step -> step == null || (step.team != 1 && step.team != 2));

        // Punktestaende auf den gueltigen Bereich zurechtstutzen, falls
        // manipulierte oder beschaedigte Daten geladen wurden.
        score1 = Math.min(MAX_STORED_SCORE, Math.max(0, score1));
        score2 = Math.min(MAX_STORED_SCORE, Math.max(0, score2));
    }
}
