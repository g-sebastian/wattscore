package com.watten.app;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class HistoryEntry {
    public static final String DRAW = "Unentschieden";
    private static final String DATE_PATTERN = "dd.MM.yy  HH:mm";

    public String date;
    public String team1Name;
    public String team2Name;
    public int score1;
    public int score2;
    public String winner;   // team name or "Unentschieden"
    public String sessionLabel; // which session this came from
    /** Spielziel zum Zeitpunkt des Spiels; 0 bei Spielen aus aelteren Versionen. */
    public int target;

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
        return !cleanName(team1Name).isEmpty() && !cleanName(team2Name).isEmpty();
    }

    /** Einheitliches Datumsformat fuer alle gespeicherten Spiele. */
    public static String formatDate(Date date) {
        return new SimpleDateFormat(DATE_PATTERN, Locale.GERMAN).format(date);
    }

    /** Erstellt den Eintrag fuer ein gerade beendetes Spiel. */
    public static HistoryEntry of(GameSession session, int target, Date date) {
        HistoryEntry entry = new HistoryEntry(formatDate(date), session.team1Name, session.team2Name,
            session.score1, session.score2, session.leader(), session.label);
        entry.target = target;
        return entry;
    }

    public static String winnerOf(String team1, int score1, String team2, int score2) {
        return score1 > score2 ? team1 : score2 > score1 ? team2 : DRAW;
    }

    /** Gleicher Schluessel fuer "A gegen B" und "B gegen A". */
    public static String pairingKey(String team1, String team2) {
        return team1.compareTo(team2) <= 0 ? team1 + "|" + team2 : team2 + "|" + team1;
    }

    public String pairingKey() {
        return pairingKey(team1Name, team2Name);
    }

    /** Erkennt dasselbe Spiel wieder, z. B. beim zweiten Import einer Datei. */
    public String gameKey() {
        return date + "|" + team1Name + "|" + team2Name + "|" + score1 + "|" + score2 + "|" + sessionLabel;
    }

    public int scoreOf(String team) {
        return team1Name.equals(team) ? score1 : score2;
    }

    /** Schneider: das Spiel ging bis zum Ziel und der Verlierer blieb bei 0. */
    public boolean isSchneider() {
        int goal = target > 0 ? target : Storage.DEFAULT_TARGET;
        return Math.min(score1, score2) == 0 && Math.max(score1, score2) >= goal;
    }

    /** @return der Spieltag oder null, wenn das Datum nicht lesbar ist */
    public LocalDate gameDay() {
        Date parsed = parseDate(new SimpleDateFormat(DATE_PATTERN, Locale.GERMAN));
        return parsed == null ? null
            : GameDay.of(LocalDateTime.ofInstant(parsed.toInstant(), ZoneId.systemDefault()));
    }

    private Date parseDate(SimpleDateFormat format) {
        if (date == null) {
            return null;
        }
        try {
            return format.parse(date);
        } catch (ParseException e) {
            return null;
        }
    }

    /**
     * Sortiert nach Datum, neuestes Spiel zuerst. Noetig, weil importierte
     * Spiele hinten angehaengt werden und aelter oder neuer sein koennen.
     *
     * Spiele aus derselben Minute behalten ihre Reihenfolge, Eintraege ohne
     * lesbares Datum landen am Ende.
     */
    public static void sortNewestFirst(List<HistoryEntry> entries) {
        SimpleDateFormat format = new SimpleDateFormat(DATE_PATTERN, Locale.GERMAN);
        Map<HistoryEntry, Long> times = new HashMap<>();
        for (HistoryEntry entry : entries) {
            Date parsed = entry.parseDate(format);
            times.put(entry, parsed == null ? Long.MIN_VALUE : parsed.getTime());
        }
        entries.sort((a, b) -> Long.compare(times.get(b), times.get(a)));
    }

    /**
     * Entfernt das Zeichen "|" und Leerzeichen am Rand. "|" trennt im
     * Paarungsschluessel die beiden Teams und darf in Namen nicht vorkommen.
     */
    public static String cleanName(String raw) {
        return raw == null ? "" : raw.replace("|", "").trim();
    }

    /** Fuellt optionale Felder auf, damit die Anzeige nie auf null trifft. */
    public void sanitize() {
        if (date == null) {
            date = "";
        }
        if (sessionLabel == null) {
            sessionLabel = "";
        }
        team1Name = cleanName(team1Name);
        team2Name = cleanName(team2Name);
        winner = cleanName(winner);
        if (score1 < 0) {
            score1 = 0;
        }
        if (score2 < 0) {
            score2 = 0;
        }
        if (winner.isEmpty()) {
            winner = winnerOf(team1Name, score1, team2Name, score2);
        }
    }
}
