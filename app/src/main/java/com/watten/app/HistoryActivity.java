package com.watten.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class HistoryActivity extends AppCompatActivity {

    /** Obergrenze fuer einen Import - schuetzt vor riesigen oder fremden Dateien. */
    private static final int MAX_IMPORT_ENTRIES = 5000;
    private static final long MAX_IMPORT_BYTES = 5L * 1024 * 1024;

    private List<HistoryEntry> history = new ArrayList<>();
    private SharedPreferences prefs;
    private LinearLayout contentArea;
    private String activePairingKey = null;

    private ActivityResultLauncher<Intent> importLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) { // passiert beim oeffnen der Seite
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);
        applyWindowInsets();

        prefs = getSharedPreferences("WattenPrefs", MODE_PRIVATE);
        registerImportLauncher();
        loadHistory();
        contentArea = findViewById(R.id.contentArea);
        findViewById(R.id.btnBack).setOnClickListener(v -> goBack());

        // Die Systemgeste / der Zurueck-Knopf hat bisher immer die ganze
        // Historie geschlossen, waehrend der Pfeil links oben aus der
        // Detailansicht nur eine Ebene zurueck ging. Jetzt verhalten sich
        // beide gleich.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (activePairingKey != null) {
                    activePairingKey = null;
                    renderView();
                } else {
                    finish();
                }
            }
        });

        renderView();
    }

    private void applyWindowInsets() {
        View root = findViewById(R.id.rootLayout);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void goBack() {
        if (activePairingKey != null) {
            activePairingKey = null;
            renderView();
        } else {
            finish();
        }
    }

    private String pairingKey(String team1, String team2) {
        return team1.compareTo(team2) <= 0 ? team1 + "|" + team2 : team2 + "|" + team1;
    }

    private String[] pairingNames(String key) {
        String[] parts = key.split("\\|", 2);
        if (parts.length < 2) {
            return new String[]{parts.length > 0 ? parts[0] : "", ""};
        }
        return parts;
    }

    private void renderView() {
        contentArea.removeAllViews();
        if (history.isEmpty()) {
            renderHeader(getString(R.string.title_history), false);
            renderEmpty();
        } else if (activePairingKey == null) {
            renderHeader(getString(R.string.title_history), false);
            renderHint(getString(R.string.history_overview_hint));
            renderPairingList();
        } else {
            String[] names = pairingNames(activePairingKey);
            renderHeader(names[0] + " vs " + names[1], true);
            renderHint(getString(R.string.history_detail_hint));
            renderPairingDetail(activePairingKey);
        }
    }

    private void renderHeader(String titleText, boolean detailMode) {
        LinearLayout header = row(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(14));

        if (detailMode) {
            TextView title = label(titleText, 16f, 0.14f, Color.WHITE, 0.92f);
            title.setTypeface(null, Typeface.BOLD);
            title.setLayoutParams(weightLp(1));
            header.addView(title);
        } else {
            TextView spacer = new TextView(this);
            spacer.setLayoutParams(weightLp(1));
            header.addView(spacer);
        }

        if (!detailMode) {
            Button importBtn = smallBtn("IMPORT");
            importBtn.setOnClickListener(v -> openImportPicker());
            header.addView(importBtn);

            Button exportBtn = smallBtn("EXPORT");
            LinearLayout.LayoutParams exportLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            exportLp.setMargins(dp(6), 0, 0, 0);
            exportBtn.setLayoutParams(exportLp);
            exportBtn.setOnClickListener(v -> exportHistory());
            header.addView(exportBtn);

            Button clearBtn = smallBtn("ALLES LÖSCHEN");
            clearBtn.setTextColor(Color.parseColor("#FF6161"));
            LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            clearLp.setMargins(dp(6), 0, 0, 0);
            clearBtn.setLayoutParams(clearLp);
            clearBtn.setOnClickListener(v -> confirmClearAll());
            header.addView(clearBtn);
        } else {
            Button deleteGroupBtn = smallBtn("GRUPPE LÖSCHEN");
            deleteGroupBtn.setTextColor(Color.parseColor("#FF6161"));
            deleteGroupBtn.setOnClickListener(v -> confirmDeleteGroup(activePairingKey));
            header.addView(deleteGroupBtn);
        }

        contentArea.addView(header);
    }

    private void renderHint(String text) {
        TextView hint = label(text, 12f, 0f, Color.parseColor("#BEBEBE"), 0.72f);
        hint.setGravity(Gravity.CENTER_HORIZONTAL);
        hint.setLayoutParams(topMarginLp(0));
        contentArea.addView(hint);
    }

    private void renderEmpty() {
        TextView tv = new TextView(this);
        tv.setText("Noch keine Spiele gespeichert.");
        tv.setTextColor(Color.parseColor("#666666"));
        tv.setTextSize(16f);
        tv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(80), 0, 0);
        tv.setLayoutParams(lp);
        contentArea.addView(tv);
    }

    private void renderPairingList() {
        Map<String, List<HistoryEntry>> groups = buildGroups();

        for (Map.Entry<String, List<HistoryEntry>> group : groups.entrySet()) {
            final String key = group.getKey();
            List<HistoryEntry> entries = group.getValue();
            String[] names = pairingNames(key);
            String nameA = names[0];
            String nameB = names[1];

            int games = entries.size();
            int winsA = 0;
            int winsB = 0;
            int draws = 0;
            int pointsA = 0;
            int pointsB = 0;

            for (HistoryEntry entry : entries) {
                boolean aIsTeam1 = entry.team1Name.equals(nameA);
                int scoreA = aIsTeam1 ? entry.score1 : entry.score2;
                int scoreB = aIsTeam1 ? entry.score2 : entry.score1;
                pointsA += scoreA;
                pointsB += scoreB;

                if (nameA.equals(entry.winner)) {
                    winsA++;
                } else if (nameB.equals(entry.winner)) {
                    winsB++;
                } else {
                    draws++;
                }
            }

            int decisiveGames = winsA + winsB;
            int pctA = decisiveGames > 0 ? Math.round((winsA * 100f) / decisiveGames) : 0;
            int pctB = decisiveGames > 0 ? 100 - pctA : 0;

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ContextCompat.getDrawable(this, R.drawable.card_team1));
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.setMargins(0, 0, 0, dp(12));
            card.setLayoutParams(cardLp);
            card.setPadding(dp(16), dp(14), dp(16), dp(14));

            TextView title = label(nameA + " vs " + nameB, 18f, 0f, Color.WHITE, 1f);
            title.setTypeface(null, Typeface.BOLD);
            card.addView(title);

            LinearLayout statsLine = row(Gravity.CENTER_VERTICAL);
            statsLine.setLayoutParams(topMarginLp(dp(8)));

            TextView record = label(winsA + " : " + winsB, 28f, 0f, Color.WHITE, 1f);
            record.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            record.setLayoutParams(weightLp(1));
            statsLine.addView(record);

            TextView gamesTv = label(games + (games == 1 ? " Spiel" : " Spiele"),
                15f, 0f, Color.parseColor("#DDDDDD"), 1f);
            gamesTv.setTypeface(null, Typeface.BOLD);
            statsLine.addView(gamesTv);
            card.addView(statsLine);

            TextView pointsTv = label("Punkte gesamt  " + pointsA + " : " + pointsB,
                15f, 0.01f, Color.parseColor("#E0E0E0"), 1f);
            pointsTv.setLayoutParams(topMarginLp(dp(6)));
            card.addView(pointsTv);

            String percentText = "Siegquote  " + pctA + "% : " + pctB + "%";
            if (draws > 0) {
                percentText += "   |   X " + draws;
            }
            TextView percentTv = label(percentText, 14f, 0f, Color.parseColor("#BBBBBB"), 1f);
            percentTv.setLayoutParams(topMarginLp(dp(5)));
            card.addView(percentTv);

            TextView lastTv = label(getString(R.string.history_last_played, entries.get(0).date),
                13f, 0f, Color.parseColor("#A8A8A8"), 1f);
            lastTv.setLayoutParams(topMarginLp(dp(5)));
            card.addView(lastTv);

            card.setOnClickListener(v -> {
                activePairingKey = key;
                renderView();
            });

            contentArea.addView(card);
        }
    }

    private void renderPairingDetail(String key) {
        String[] names = pairingNames(key);
        String nameA = names[0];
        String nameB = names[1];

        List<HistoryEntry> entries = new ArrayList<>();
        for (HistoryEntry entry : history) {
            if (pairingKey(entry.team1Name, entry.team2Name).equals(key)) {
                entries.add(entry);
            }
        }

        if (entries.isEmpty()) {
            activePairingKey = null;
            renderView();
            return;
        }

        int games = entries.size();
        int winsA = 0;
        int winsB = 0;
        int draws = 0;
        int pointsA = 0;
        int pointsB = 0;
        for (HistoryEntry entry : entries) {
            boolean aIs1 = entry.team1Name.equals(nameA);
            pointsA += aIs1 ? entry.score1 : entry.score2;
            pointsB += aIs1 ? entry.score2 : entry.score1;
            if (nameA.equals(entry.winner)) {
                winsA++;
            } else if (nameB.equals(entry.winner)) {
                winsB++;
            } else {
                draws++;
            }
        }
        int decisiveGames = winsA + winsB;
        int pctA = decisiveGames > 0 ? Math.round((winsA * 100f) / decisiveGames) : 0;
        int pctB = decisiveGames > 0 ? 100 - pctA : 0;

        LinearLayout statsCard = new LinearLayout(this);
        statsCard.setOrientation(LinearLayout.VERTICAL);
        statsCard.setBackground(ContextCompat.getDrawable(this, R.drawable.card_hot_gold));
        LinearLayout.LayoutParams statsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statsLp.setMargins(0, 0, 0, dp(12));
        statsCard.setLayoutParams(statsLp);
        statsCard.setPadding(dp(16), dp(12), dp(16), dp(12));

        TextView scoreLine = label(nameA + "  " + winsA + ":" + winsB + "  " + nameB,
            20f, 0f, Color.parseColor("#FFE08A"), 1f);
        scoreLine.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        statsCard.addView(scoreLine);

        TextView subLine = label(games + " Spiele   |   " + pctA + "% : " + pctB + "%   |   Punkte " + pointsA + " : " + pointsB,
            14f, 0f, Color.parseColor("#FFE8AE"), 1f);
        subLine.setLayoutParams(topMarginLp(dp(6)));
        statsCard.addView(subLine);

        if (draws > 0) {
            TextView drawsLine = label("Unentschieden: " + draws, 14f, 0f, Color.parseColor("#FFE8AE"), 1f);
            drawsLine.setLayoutParams(topMarginLp(dp(4)));
            statsCard.addView(drawsLine);
        }

        contentArea.addView(statsCard);

        for (int i = 0; i < entries.size(); i++) {
            HistoryEntry entry = entries.get(i);
            boolean newest = i == 0;
            boolean oldest = i == entries.size() - 1;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ContextCompat.getDrawable(this, R.drawable.card_team1));
            LinearLayout.LayoutParams cardLp = weightLp(1);
            cardLp.setMargins(0, 0, 0, dp(8));
            card.setLayoutParams(cardLp);
            card.setPadding(dp(16), dp(12), dp(16), dp(12));

            // Bei nur einem Spiel gibt es keine Reihenfolge zu erklaeren.
            if (entries.size() > 1 && (newest || oldest)) {
                TextView badge = label(
                    getString(newest ? R.string.history_newest : R.string.history_oldest),
                    11f, 0.12f, Color.parseColor(newest ? "#FFD700" : "#8A8A8A"), 1f);
                badge.setTypeface(null, Typeface.BOLD);
                badge.setPadding(0, 0, 0, dp(5));
                card.addView(badge);
            }

            TextView tScore = label(
                entry.team1Name + "  " + entry.score1 + " : " + entry.score2 + "  " + entry.team2Name,
                18f, 0f, Color.WHITE, 1f);
            tScore.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            card.addView(tScore);

            TextView tWin = label("Gewinner: " + entry.winner, 14f, 0f, Color.parseColor("#FFD700"), 1f);
            tWin.setTypeface(null, Typeface.BOLD);
            tWin.setLayoutParams(topMarginLp(dp(6)));
            card.addView(tWin);

            String sub = entry.date;
            if (entry.sessionLabel != null && !entry.sessionLabel.isEmpty()) {
                sub += "   |   " + entry.sessionLabel;
            }
            TextView tDate = label(sub, 13f, 0f, Color.parseColor("#A8A8A8"), 1f);
            tDate.setLayoutParams(topMarginLp(dp(5)));
            card.addView(tDate);

            TextView hint = label("Lang drücken zum Löschen", 12f, 0f, Color.parseColor("#707070"), 1f);
            hint.setLayoutParams(topMarginLp(dp(8)));
            card.addView(hint);

            // Statt eines vorab berechneten Index wird beim Loeschen das
            // konkrete Objekt entfernt - so kann kein falscher Eintrag
            // erwischt werden, falls sich die Liste zwischendurch aendert.
            card.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this, R.style.DarkDialog)
                    .setTitle("Eintrag löschen?")
                    .setMessage(entry.team1Name + "  " + entry.score1 + ":" + entry.score2
                        + "  " + entry.team2Name + "\n" + entry.date)
                    .setPositiveButton("Löschen", (dialog, which) -> {
                        history.remove(entry);
                        saveHistory();
                        renderView();
                    })
                    .setNegativeButton("Abbrechen", null)
                    .show();
                return true;
            });

            LinearLayout timelineRow = row(Gravity.TOP);
            timelineRow.addView(timelineMarker(newest, oldest));
            timelineRow.addView(card);
            contentArea.addView(timelineRow);
        }
    }

    /**
     * Zeitstrahl links neben den Spielen: goldener Punkt = neuestes Spiel,
     * von dort laeuft die Linie nach unten zu den aelteren.
     */
    private View timelineMarker(boolean newest, boolean oldest) {
        FrameLayout marker = new FrameLayout(this);
        marker.setLayoutParams(new LinearLayout.LayoutParams(
            dp(22), ViewGroup.LayoutParams.MATCH_PARENT));

        int dotSize = dp(newest ? 12 : 8);
        int dotCenter = dp(22);

        if (!(newest && oldest)) {
            View line = new View(this);
            line.setBackgroundColor(Color.parseColor("#444444"));
            FrameLayout.LayoutParams lineLp = new FrameLayout.LayoutParams(
                dp(2), oldest ? dotCenter : ViewGroup.LayoutParams.MATCH_PARENT);
            lineLp.leftMargin = dp(5);
            lineLp.topMargin = newest ? dotCenter : 0;
            marker.addView(line, lineLp);
        }

        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.parseColor(newest ? "#FFD700" : "#777777"));
        View dot = new View(this);
        dot.setBackground(circle);
        FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dotSize, dotSize);
        dotLp.leftMargin = dp(6) - dotSize / 2;
        dotLp.topMargin = dotCenter - dotSize / 2;
        marker.addView(dot, dotLp);
        return marker;
    }

    private void exportHistory() {
        if (history.isEmpty()) {
            Toast.makeText(this, "Nichts zu exportieren.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("history", history);
            data.put("pairings", buildGroups());
            String json = new Gson().toJson(data);

            File dir = new File(getCacheDir(), "export");
            if (!dir.exists() && !dir.mkdirs()) {
                Toast.makeText(this, "Export fehlgeschlagen.", Toast.LENGTH_SHORT).show();
                return;
            }
            File file = new File(dir, "watten_history_export.json");
            // Bewusst OutputStreamWriter statt new FileWriter(file, charset):
            // dieser FileWriter-Konstruktor existiert auf Android erst ab
            // API 33, die App laeuft aber ab API 26.
            try (java.io.Writer writer = new java.io.OutputStreamWriter(
                    new java.io.FileOutputStream(file), StandardCharsets.UTF_8)) {
                writer.write(json);
            }

            Uri uri = androidx.core.content.FileProvider.getUriForFile(
                this, getPackageName() + ".provider", file);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("application/json");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.putExtra(Intent.EXTRA_SUBJECT, "Watten Historie Export");
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Historie teilen"));
        } catch (Exception e) {
            Toast.makeText(this, "Export fehlgeschlagen.", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Ersetzt startActivityForResult / onActivityResult (seit API 30 deprecated).
     */
    private void registerImportLauncher() {
        importLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() != RESULT_OK
                    || result.getData() == null
                    || result.getData().getData() == null) {
                    return;
                }
                handleImport(result.getData().getData());
            });
    }

    private void openImportPicker() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            importLauncher.launch(Intent.createChooser(intent, "Historie importieren"));
        } catch (Exception e) {
            Toast.makeText(this, "Kein Datei-Manager gefunden.", Toast.LENGTH_SHORT).show();
        }
    }

    private void handleImport(Uri uri) {
        String raw;
        try (InputStream inputStream = getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(
                 new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {

            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
                if (builder.length() > MAX_IMPORT_BYTES) {
                    Toast.makeText(this, "Datei ist zu groß.", Toast.LENGTH_LONG).show();
                    return;
                }
            }
            raw = builder.toString();
        } catch (Exception e) {
            Toast.makeText(this, "Import fehlgeschlagen.", Toast.LENGTH_LONG).show();
            return;
        }

        Gson gson = new Gson();
        List<HistoryEntry> importedHistory = null;

        // Variante 1: Export-Format mit Wrapper-Objekt {"history": [...]}
        try {
            Map<String, Object> wrapper = gson.fromJson(raw,
                new TypeToken<Map<String, Object>>() {}.getType());
            if (wrapper != null && wrapper.containsKey("history")) {
                importedHistory = gson.fromJson(gson.toJson(wrapper.get("history")),
                    new TypeToken<List<HistoryEntry>>() {}.getType());
            }
        } catch (Exception ignored) {
        }

        // Variante 2: nackte Liste [...]
        if (importedHistory == null) {
            try {
                importedHistory = gson.fromJson(raw,
                    new TypeToken<List<HistoryEntry>>() {}.getType());
            } catch (Exception ignored) {
            }
        }

        // ---------------------------------------------------------------
        //  VALIDIERUNG - das war der schwerwiegendste Fehler der App.
        //
        //  Vorher wurden die importierten Daten ungeprueft gespeichert.
        //  Fehlte in einem Eintrag der Teamname, ist pairingKey(null, ...)
        //  mit einer NullPointerException abgestuerzt - und weil die
        //  kaputten Daten da schon in den Prefs standen, ist die Historie
        //  ab dann bei JEDEM Oeffnen erneut abgestuerzt. Herauskommen
        //  konnte man nur noch ueber "App-Daten loeschen", also mit dem
        //  Verlust aller Spiele.
        //
        //  Jetzt wird erst geprueft, dann gespeichert.
        // ---------------------------------------------------------------
        List<HistoryEntry> valid = new ArrayList<>();
        int skipped = 0;
        if (importedHistory != null) {
            for (HistoryEntry entry : importedHistory) {
                if (entry == null || !entry.isValid()) {
                    skipped++;
                    continue;
                }
                entry.sanitize();
                valid.add(entry);
                if (valid.size() >= MAX_IMPORT_ENTRIES) {
                    break;
                }
            }
        }

        if (valid.isEmpty()) {
            Toast.makeText(this, "Keine gültige Historie in der Datei gefunden.",
                Toast.LENGTH_LONG).show();
            return;
        }

        String message = valid.size() + " Einträge gefunden.";
        if (skipped > 0) {
            message += " (" + skipped + " unvollständige übersprungen)";
        }
        message += "\n\nErsetzen oder hinzufügen?";

        new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Historie importieren")
            .setMessage(message)
            .setPositiveButton("Ersetzen", (dialog, which) -> {
                history = new ArrayList<>(valid);
                HistoryEntry.sortNewestFirst(history);
                activePairingKey = null;
                saveHistory();
                renderView();
            })
            .setNeutralButton("Hinzufügen", (dialog, which) -> {
                history.addAll(valid);
                HistoryEntry.sortNewestFirst(history);
                activePairingKey = null;
                saveHistory();
                renderView();
            })
            .setNegativeButton("Abbrechen", null)
            .show();
    }

    private Map<String, List<HistoryEntry>> buildGroups() {
        Map<String, List<HistoryEntry>> groups = new LinkedHashMap<>();
        for (HistoryEntry entry : history) {
            String key = pairingKey(entry.team1Name, entry.team2Name);
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(entry);
        }
        return groups;
    }

    private void confirmDeleteGroup(String key) {
        String[] names = pairingNames(key);
        new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Gruppe löschen?")
            .setMessage("Alle Einträge für " + names[0] + " vs " + names[1] + " werden gelöscht.")
            .setPositiveButton("Löschen", (dialog, which) -> {
                history.removeIf(entry -> pairingKey(entry.team1Name, entry.team2Name).equals(key));
                saveHistory();
                activePairingKey = null;
                renderView();
            })
            .setNegativeButton("Abbrechen", null)
            .show();
    }

    private void confirmClearAll() {
        new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Alles löschen?")
            .setMessage("Die gesamte Spielhistorie wird unwiderruflich gelöscht.")
            .setPositiveButton("Löschen", (dialog, which) -> {
                history.clear();
                saveHistory();
                activePairingKey = null;
                renderView();
            })
            .setNegativeButton("Abbrechen", null)
            .show();
    }

    private void saveHistory() {
        prefs.edit().putString("history", new Gson().toJson(history)).apply();
    }

    /**
     * Laedt die Historie und wirft dabei unbrauchbare Eintraege weg.
     * Dadurch repariert sich eine bereits beschaedigte Installation beim
     * naechsten Oeffnen von selbst, statt weiter abzustuerzen.
     */
    private void loadHistory() {
        List<HistoryEntry> loaded = null;
        try {
            String json = prefs.getString("history", null);
            if (json != null) {
                loaded = new Gson().fromJson(json, new TypeToken<List<HistoryEntry>>() {}.getType());
            }
        } catch (Exception ignored) {
        }

        history = new ArrayList<>();
        boolean repaired = false;
        if (loaded != null) {
            for (HistoryEntry entry : loaded) {
                if (entry == null || !entry.isValid()) {
                    repaired = true;
                    continue;
                }
                entry.sanitize();
                history.add(entry);
            }
        }
        HistoryEntry.sortNewestFirst(history);
        if (repaired) {
            saveHistory();
        }
    }

    private LinearLayout row(int gravity) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(gravity);
        layout.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return layout;
    }

    private TextView label(String text, float sizeSp, float spacing, int color, float alpha) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        tv.setAlpha(alpha);
        if (spacing > 0) {
            tv.setLetterSpacing(spacing);
        }
        return tv;
    }

    private Button smallBtn(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(10f);
        button.setAllCaps(false);
        button.setTypeface(null, Typeface.BOLD);
        button.setTextColor(Color.parseColor("#DDDDDD"));
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
            Color.parseColor("#1C1C1C")));
        int hp = dp(12);
        button.setPadding(hp, 0, hp, 0);
        button.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
        return button;
    }

    private LinearLayout.LayoutParams weightLp(int weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    private LinearLayout.LayoutParams topMarginLp(int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, topMargin, 0, 0);
        return lp;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
