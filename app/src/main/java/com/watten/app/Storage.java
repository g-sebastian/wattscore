package com.watten.app;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.List;

/**
 * Einzige Stelle, die Spielstaende, Historie und Einstellungen liest und
 * schreibt. Die Schluessel duerfen sich nicht aendern, sonst finden
 * bestehende Installationen ihre Daten nicht mehr.
 */
public class Storage {

    public static final int DEFAULT_TARGET = 15;

    private static final String KEY_SESSIONS = "sessions_v2";
    private static final String KEY_SESSIONS_OLD = "sessions";
    private static final String KEY_INDEX = "sessIdx";
    private static final String KEY_HISTORY = "history";
    private static final String KEY_TARGET = "targetScore";
    /** Kopie der Rohdaten, falls beim Laden etwas unlesbar war. */
    private static final String BACKUP_SUFFIX = "_backup";

    private static final int MAX_BACKUPS = 3;

    private final SharedPreferences prefs;

    /** Zuletzt gelesene Historie; spart das erneute Einlesen, wenn nichts neu ist. */
    private String cachedJson;
    private List<HistoryEntry> cachedHistory;

    public Storage(Context context) {
        prefs = context.getSharedPreferences("WattenPrefs", Context.MODE_PRIVATE);
    }

    public List<GameSession> loadSessions() {
        String json = prefs.getString(KEY_SESSIONS, prefs.getString(KEY_SESSIONS_OLD, null));
        JsonLists.Result<GameSession> result = JsonLists.parse(json, GameSession.class);
        backupIfDamaged(KEY_SESSIONS, json, result.damaged);
        for (GameSession session : result.items) {
            session.sanitize();
        }
        return result.items;
    }

    public int loadSessionIndex() {
        try {
            return Integer.parseInt(prefs.getString(KEY_INDEX, "0"));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    public void saveSessions(List<GameSession> sessions, int index) {
        prefs.edit()
            .putString(KEY_SESSIONS, new Gson().toJson(sessions))
            .putString(KEY_INDEX, String.valueOf(index))
            .apply();
    }

    /** Laedt die Historie, neuestes Spiel zuerst. */
    public List<HistoryEntry> loadHistory() {
        String json = prefs.getString(KEY_HISTORY, null);
        if (json != null && json.equals(cachedJson)) {
            return new ArrayList<>(cachedHistory);
        }
        JsonLists.Result<HistoryEntry> result = JsonLists.parse(json, HistoryEntry.class);
        List<HistoryEntry> history = new ArrayList<>();
        int damaged = result.damaged;
        for (HistoryEntry entry : result.items) {
            if (!entry.isValid()) {
                damaged++;
                continue;
            }
            entry.sanitize();
            history.add(entry);
        }
        backupIfDamaged(KEY_HISTORY, json, damaged);
        HistoryEntry.sortNewestFirst(history);
        cachedJson = json;
        cachedHistory = new ArrayList<>(history);
        return history;
    }

    public void saveHistory(List<HistoryEntry> history) {
        prefs.edit().putString(KEY_HISTORY, new Gson().toJson(history)).apply();
    }

    public void addToHistory(HistoryEntry entry) {
        List<HistoryEntry> history = loadHistory();
        history.add(0, entry);
        saveHistory(history);
    }

    /** Entfernt genau einen Eintrag, der diesem Spiel entspricht. */
    public void removeFromHistory(HistoryEntry entry) {
        List<HistoryEntry> history = loadHistory();
        for (int i = 0; i < history.size(); i++) {
            if (history.get(i).gameKey().equals(entry.gameKey())) {
                history.remove(i);
                saveHistory(history);
                return;
            }
        }
    }

    public int loadTarget() {
        return prefs.getInt(KEY_TARGET, DEFAULT_TARGET);
    }

    public void saveTarget(int target) {
        prefs.edit().putInt(KEY_TARGET, target).apply();
    }

    /**
     * Sichert die Rohdaten, bevor die App sie mit den lesbaren Resten
     * ueberschreibt. Aeltere Sicherungen bleiben erhalten; erst wenn alle
     * Plaetze belegt sind, wird die juengste ersetzt.
     */
    private void backupIfDamaged(String key, String json, int damaged) {
        if (damaged == 0 || json == null) {
            return;
        }
        String slot = null;
        for (int i = 1; i <= MAX_BACKUPS; i++) {
            slot = key + BACKUP_SUFFIX + (i == 1 ? "" : "_" + i);
            String existing = prefs.getString(slot, null);
            if (json.equals(existing)) {
                return;
            }
            if (existing == null) {
                break;
            }
        }
        prefs.edit().putString(slot, json).apply();
    }
}
