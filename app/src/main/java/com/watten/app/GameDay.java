package com.watten.app;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Ordnet Spiele einem Spieltag zu. Ein Spieltag endet erst um 5 Uhr frueh,
 * damit ein langer Kartenabend nicht um Mitternacht auseinanderfaellt.
 */
public final class GameDay {
    private static final int DAY_START_HOUR = 5;

    private GameDay() {
    }

    public static LocalDate of(LocalDateTime time) {
        return time.minusHours(DAY_START_HOUR).toLocalDate();
    }

    public static LocalDate today() {
        return of(LocalDateTime.now());
    }

    /** Alle Spiele dieses Tages, Reihenfolge bleibt erhalten. day darf null sein. */
    public static List<HistoryEntry> entriesOn(List<HistoryEntry> entries, LocalDate day) {
        List<HistoryEntry> result = new ArrayList<>();
        for (HistoryEntry entry : entries) {
            if (Objects.equals(entry.gameDay(), day)) {
                result.add(entry);
            }
        }
        return result;
    }

    public static String label(LocalDate day, LocalDate today) {
        if (day == null) {
            return "Ohne Datum";
        }
        if (day.equals(today)) {
            return "Heute";
        }
        if (day.equals(today.minusDays(1))) {
            return "Gestern";
        }
        return day.format(DateTimeFormatter.ofPattern("EEEE, dd.MM.yyyy", Locale.GERMAN));
    }
}
