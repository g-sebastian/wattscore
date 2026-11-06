package com.watten.app;

public class HistoryEntry {
    public String date;
    public String team1Name;
    public String team2Name;
    public int score1;
    public int score2;
    public String winner;   // team name or "Unentschieden"
    public String sessionLabel; // which session this came from

    public HistoryEntry(String date, String team1Name, String team2Name,
                        int score1, int score2, String winner, String sessionLabel) {
        this.date         = date;
        this.team1Name    = team1Name;
        this.team2Name    = team2Name;
        this.score1       = score1;
        this.score2       = score2;
        this.winner       = winner;
        this.sessionLabel = sessionLabel;
    }

    // backwards-compat constructor
    public HistoryEntry(String date, String team1Name, String team2Name,
                        int score1, int score2, String winner) {
        this(date, team1Name, team2Name, score1, score2, winner, "");
    }

    /**
     * Ein Eintrag ist nur brauchbar, wenn beide Teamnamen vorhanden sind -
     * pairingKey() gruppiert danach und wuerde bei null abstuerzen.
     *
     * Genau das war die Absturzursache beim Import: eine JSON-Datei ohne
     * team1Name wurde gespeichert, danach ist die Historie bei JEDEM
     * Oeffnen erneut abgestuerzt, weil die kaputten Daten ja persistent
     * waren. Nur ein Loeschen der App-Daten hat noch geholfen.
     */
    public boolean isValid() {
        return team1Name != null && !team1Name.trim().isEmpty()
            && team2Name != null && !team2Name.trim().isEmpty();
    }

    /** Fuellt optionale Felder auf, damit die Anzeige nie auf null trifft. */
    public void sanitize() {
        if (date == null) {
            date = "";
        }
        if (winner == null) {
            winner = "";
        }
        if (sessionLabel == null) {
            sessionLabel = "";
        }
        team1Name = team1Name.trim();
        team2Name = team2Name.trim();
        if (score1 < 0) {
            score1 = 0;
        }
        if (score2 < 0) {
            score2 = 0;
        }
    }
}
