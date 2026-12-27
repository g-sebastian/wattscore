package com.watten.app;

import java.time.LocalDate;
import java.util.List;

/** Baut den Text, mit dem ein Ergebnis z. B. per Messenger geteilt wird. */
public final class ShareText {

    private ShareText() {
    }

    /** @param entries alle Spiele der Paarung, neuestes zuerst, nicht leer */
    public static String forPairing(List<HistoryEntry> entries, String nameA, String nameB, LocalDate today) {
        LocalDate day = entries.get(0).gameDay();
        List<HistoryEntry> dayEntries = GameDay.entriesOn(entries, day);
        StringBuilder text = new StringBuilder();
        text.append("Watten: ").append(nameA).append(" vs ").append(nameB).append("\n\n");
        text.append(GameDay.label(day, today)).append(": ")
            .append(MatchStats.of(dayEntries, nameA, nameB).wins()).append("\n");
        // Aeltestes Spiel zuerst, so liest sich der Abend von oben nach unten.
        for (int i = dayEntries.size() - 1; i >= 0; i--) {
            HistoryEntry entry = dayEntries.get(i);
            text.append("• ").append(entry.scoreOf(nameA)).append(" : ").append(entry.scoreOf(nameB));
            if (entry.isSchneider()) {
                text.append(" (Schneider)");
            }
            text.append("\n");
        }
        text.append("\nGesamt: ").append(MatchStats.of(entries, nameA, nameB).wins())
            .append(entries.size() == 1 ? " (1 Spiel)" : " (" + entries.size() + " Spiele)");
        return text.toString();
    }
}
