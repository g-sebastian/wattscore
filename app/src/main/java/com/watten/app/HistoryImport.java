package com.watten.app;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Liest eine exportierte Historie und prueft sie, bevor etwas gespeichert wird. */
public class HistoryImport {

    /** Schuetzt vor riesigen oder fremden Dateien. */
    public static final int MAX_CHARS = 5 * 1024 * 1024;
    public static final int MAX_ENTRIES = 5000;
    private static final int MAX_SCORE = 99;

    public static class TooLargeException extends IOException {
    }

    public final List<HistoryEntry> valid = new ArrayList<>();
    public int skipped = 0;

    /** Liest blockweise, damit das Limit auch ohne Zeilenumbrueche greift. */
    public static String read(Reader reader) throws IOException {
        StringBuilder text = new StringBuilder();
        char[] buffer = new char[8192];
        int count;
        while ((count = reader.read(buffer)) != -1) {
            text.append(buffer, 0, count);
            if (text.length() > MAX_CHARS) {
                throw new TooLargeException();
            }
        }
        return text.toString();
    }

    /** Versteht das Export-Format {"history": [...]} und eine nackte Liste [...]. */
    public static HistoryImport parse(String raw) {
        HistoryImport result = new HistoryImport();
        JsonElement json;
        try {
            json = JsonParser.parseString(raw);
        } catch (RuntimeException e) {
            return result;
        }
        if (json.isJsonObject()) {
            json = json.getAsJsonObject().get("history");
        }
        if (json == null || !json.isJsonArray()) {
            return result;
        }
        JsonLists.Result<HistoryEntry> parsed = JsonLists.parse(json, HistoryEntry.class);
        result.skipped = parsed.damaged;
        for (HistoryEntry entry : parsed.items) {
            boolean plausible = entry.isValid()
                && entry.score1 >= 0 && entry.score1 <= MAX_SCORE
                && entry.score2 >= 0 && entry.score2 <= MAX_SCORE;
            if (!plausible) {
                result.skipped++;
                continue;
            }
            entry.sanitize();
            result.valid.add(entry);
        }
        return result;
    }

    /**
     * Liefert nur die Spiele, die in der bestehenden Historie noch fehlen.
     * Gezaehlt wird pro Spiel: zwei echte, voellig gleiche Spiele bleiben zwei.
     */
    public List<HistoryEntry> missingIn(List<HistoryEntry> existing) {
        Map<String, Integer> known = new HashMap<>();
        for (HistoryEntry entry : existing) {
            known.merge(entry.gameKey(), 1, Integer::sum);
        }
        List<HistoryEntry> missing = new ArrayList<>();
        for (HistoryEntry entry : valid) {
            int count = known.getOrDefault(entry.gameKey(), 0);
            if (count > 0) {
                known.put(entry.gameKey(), count - 1);
            } else {
                missing.add(entry);
            }
        }
        return missing;
    }
}
