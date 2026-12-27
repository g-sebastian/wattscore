package com.watten.app;

import android.content.Intent;
import android.content.res.ColorStateList;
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
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.snackbar.Snackbar;
import com.google.gson.Gson;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HistoryActivity extends AppCompatActivity {

    private static final String STATE_PAIRING = "pairing";
    private static final String EXPORT_FILE = "watten_history_export.json";
    private static final int UNDO_BAR_MS = 8000;
    /** Lange Historien werden stueckweise aufgebaut, das haelt die App schnell. */
    private static final int PAGE_SIZE = 60;

    private List<HistoryEntry> history = new ArrayList<>();
    private Storage storage;
    private ScrollView scrollView;
    private LinearLayout contentArea;

    /** Geoeffnete Paarung oder null in der Uebersicht. */
    private String activePairingKey = null;
    private int visibleEntries = PAGE_SIZE;
    private int overviewScrollY = 0;

    /** Offener Dialog; verhindert, dass ein Doppeltipp zwei Dialoge oeffnet. */
    private AlertDialog openDialog;
    private OnBackPressedCallback backToOverview;
    private ActivityResultLauncher<String[]> importLauncher;
    private ActivityResultLauncher<String> saveLauncher;
    private final ExecutorService background = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SystemBarStyle dark = SystemBarStyle.dark(Color.TRANSPARENT);
        EdgeToEdge.enable(this, dark, dark);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);
        applyWindowInsets();

        storage = new Storage(this);
        scrollView = findViewById(R.id.scrollView);
        contentArea = findViewById(R.id.contentArea);
        findViewById(R.id.btnBack).setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        // Nur in der Detailansicht aktiv. In der Uebersicht uebernimmt das
        // System die Zurueck-Geste und schliesst die Historie.
        backToOverview = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                closePairing();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backToOverview);

        importLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::readImportFile);
        saveLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/json"), this::saveExportTo);

        if (savedInstanceState != null) {
            activePairingKey = savedInstanceState.getString(STATE_PAIRING);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        history = storage.loadHistory();
        renderView();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_PAIRING, activePairingKey);
    }

    @Override
    protected void onDestroy() {
        if (openDialog != null) {
            openDialog.dismiss();
        }
        background.shutdown();
        super.onDestroy();
    }

    private void applyWindowInsets() {
        View root = findViewById(R.id.rootLayout);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return windowInsets; // auch die Rueckgaengig-Leiste braucht den Abstand
        });
    }

    // ---------------------------------------------------------------- Navigation

    private void openPairing(String key) {
        overviewScrollY = scrollView.getScrollY();
        activePairingKey = key;
        visibleEntries = PAGE_SIZE;
        renderView();
        // Immer beim neuesten Spiel beginnen, egal wie weit die Uebersicht
        // gescrollt war.
        scrollView.post(() -> scrollView.scrollTo(0, 0));
    }

    private void closePairing() {
        activePairingKey = null;
        renderView();
        scrollView.post(() -> scrollView.scrollTo(0, overviewScrollY));
    }

    // ---------------------------------------------------------------- Anzeige

    private void renderView() {
        List<HistoryEntry> entries = pairingEntries(activePairingKey);
        if (entries.isEmpty()) {
            activePairingKey = null;
        }
        backToOverview.setEnabled(activePairingKey != null);
        contentArea.removeAllViews();
        if (activePairingKey != null) {
            renderPairingDetail(entries);
            return;
        }
        renderOverviewButtons();
        if (history.isEmpty()) {
            renderEmpty();
        } else {
            renderHint(getString(R.string.history_overview_hint));
            renderPairingList();
        }
    }

    private List<HistoryEntry> pairingEntries(String key) {
        List<HistoryEntry> entries = new ArrayList<>();
        for (HistoryEntry entry : history) {
            if (entry.pairingKey().equals(key)) {
                entries.add(entry);
            }
        }
        return entries;
    }

    private void renderOverviewButtons() {
        LinearLayout buttons = row(Gravity.END);
        buttons.setBaselineAligned(false);
        buttons.setPadding(0, 0, 0, dp(6));
        addButton(buttons, "Import", false, v -> importLauncher.launch(new String[]{"*/*"}));
        if (!history.isEmpty()) {
            addButton(buttons, "Export", false, v -> showExportMenu());
            addButton(buttons, "Alles löschen", true, v -> confirmClearAll());
        }
        contentArea.addView(buttons);
    }

    private void addButton(LinearLayout parent, String text, boolean destructive, View.OnClickListener action) {
        Button button = smallBtn(text);
        if (destructive) {
            button.setTextColor(Color.parseColor("#FF6161"));
        }
        ((LinearLayout.LayoutParams) button.getLayoutParams()).setMargins(dp(6), 0, 0, 0);
        button.setOnClickListener(action);
        parent.addView(button);
    }

    private void renderHint(String text) {
        TextView hint = label(text, 13f, 0f, Color.parseColor("#9A9A9A"), 1f);
        hint.setGravity(Gravity.CENTER_HORIZONTAL);
        hint.setPadding(0, 0, 0, dp(8));
        contentArea.addView(hint);
    }

    private void renderEmpty() {
        TextView tv = label("Noch keine Spiele gespeichert.", 16f, 0f, Color.parseColor("#AAAAAA"), 1f);
        tv.setGravity(Gravity.CENTER);
        tv.setLayoutParams(topMarginLp(dp(80)));
        contentArea.addView(tv);
    }

    private void renderPairingList() {
        Map<String, List<HistoryEntry>> groups = buildGroups();
        for (Map.Entry<String, List<HistoryEntry>> group : groups.entrySet()) {
            List<HistoryEntry> entries = group.getValue();
            String[] names = group.getKey().split("\\|", 2);
            MatchStats stats = MatchStats.of(entries, names[0], names[1]);

            LinearLayout card = card(R.drawable.card_team1, dp(12));

            TextView title = label(names[0] + " vs " + names[1], 18f, 0f, Color.WHITE, 1f);
            title.setTypeface(null, Typeface.BOLD);
            card.addView(title);

            LinearLayout statsLine = row(Gravity.CENTER_VERTICAL);
            statsLine.setLayoutParams(topMarginLp(dp(8)));
            TextView record = label(stats.wins(), 28f, 0f, Color.WHITE, 1f);
            record.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            record.setLayoutParams(weightLp(1));
            statsLine.addView(record);
            TextView gamesTv = label(gamesText(stats.games), 15f, 0f, Color.parseColor("#DDDDDD"), 1f);
            gamesTv.setTypeface(null, Typeface.BOLD);
            statsLine.addView(gamesTv);
            card.addView(statsLine);

            addLine(card, "Punkte gesamt  " + stats.pointsA + " : " + stats.pointsB, 15f, "#E0E0E0");
            String percent = "Siegquote  " + stats.percentA() + "% : " + stats.percentB() + "%";
            if (stats.draws > 0) {
                percent += "   |   X " + stats.draws;
            }
            addLine(card, percent, 14f, "#BBBBBB");
            if (!entries.get(0).date.isEmpty()) {
                addLine(card, getString(R.string.history_last_played, entries.get(0).date), 13f, "#A8A8A8");
            }

            card.setOnClickListener(v -> openPairing(group.getKey()));
            contentArea.addView(card);
        }
    }

    private void renderPairingDetail(List<HistoryEntry> entries) {
        String[] names = activePairingKey.split("\\|", 2);
        String nameA = names[0];
        String nameB = names[1];

        TextView title = label(nameA + " vs " + nameB, 18f, 0.08f, Color.WHITE, 1f);
        title.setTypeface(null, Typeface.BOLD);
        contentArea.addView(title);

        LinearLayout buttons = row(Gravity.END);
        buttons.setBaselineAligned(false);
        buttons.setPadding(0, 0, 0, dp(6));
        addButton(buttons, "Ergebnis teilen", false, v ->
            shareText(ShareText.forPairing(entries, nameA, nameB, GameDay.today())));
        addButton(buttons, "Gruppe löschen", true, v -> confirmDeleteGroup(activePairingKey));
        contentArea.addView(buttons);
        renderHint(getString(R.string.history_detail_hint));

        renderSummary(entries, nameA, nameB);

        Map<LocalDate, List<HistoryEntry>> days = new HashMap<>();
        for (HistoryEntry entry : entries) {
            days.computeIfAbsent(entry.gameDay(), d -> new ArrayList<>()).add(entry);
        }
        LocalDate today = GameDay.today();
        LocalDate previousDay = null;
        int count = Math.min(entries.size(), visibleEntries);
        for (int i = 0; i < count; i++) {
            HistoryEntry entry = entries.get(i);
            LocalDate day = entry.gameDay();
            if (i == 0 || !Objects.equals(day, previousDay)) {
                String wins = MatchStats.of(days.get(day), nameA, nameB).wins();
                contentArea.addView(dayHeader(GameDay.label(day, today), wins, i == 0));
                previousDay = day;
            }
            boolean newest = i == 0;
            boolean oldest = i == entries.size() - 1;
            LinearLayout timelineRow = row(Gravity.TOP);
            timelineRow.addView(timelineMarker(newest, oldest));
            timelineRow.addView(entryCard(entry, newest, oldest));
            contentArea.addView(timelineRow);
        }

        if (count < entries.size()) {
            Button more = smallBtn(getString(R.string.history_show_older, entries.size() - count));
            more.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
            more.setOnClickListener(v -> {
                visibleEntries += PAGE_SIZE;
                renderView();
            });
            contentArea.addView(more);
        }
    }

    private void renderSummary(List<HistoryEntry> entries, String nameA, String nameB) {
        MatchStats stats = MatchStats.of(entries, nameA, nameB);
        LinearLayout card = card(R.drawable.card_hot_gold, dp(6));

        TextView scoreLine = label(nameA + "  " + stats.winsA + ":" + stats.winsB + "  " + nameB,
            20f, 0f, Color.parseColor("#FFE08A"), 1f);
        scoreLine.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        card.addView(scoreLine);

        addLine(card, gamesText(stats.games) + "   |   " + stats.percentA() + "% : " + stats.percentB()
            + "%   |   Punkte " + stats.pointsA + " : " + stats.pointsB, 14f, "#FFE8AE");
        if (stats.schneiderA + stats.schneiderB > 0) {
            addLine(card, "Schneider  " + stats.schneiderA + " : " + stats.schneiderB, 14f, "#FFE8AE");
        }
        if (stats.draws > 0) {
            addLine(card, "Unentschieden: " + stats.draws, 14f, "#FFE8AE");
        }
        contentArea.addView(card);
    }

    private View dayHeader(String day, String wins, boolean first) {
        LinearLayout header = row(Gravity.CENTER_VERTICAL);

        // Der Zeitstrahl laeuft auch neben der Tageszeile weiter.
        FrameLayout marker = new FrameLayout(this);
        marker.setLayoutParams(new LinearLayout.LayoutParams(dp(22), ViewGroup.LayoutParams.MATCH_PARENT));
        if (!first) {
            View line = new View(this);
            line.setBackgroundColor(Color.parseColor("#444444"));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(2), ViewGroup.LayoutParams.MATCH_PARENT);
            lp.leftMargin = dp(5);
            marker.addView(line, lp);
        }
        header.addView(marker);

        TextView dayTv = label(day, 15f, 0f, Color.parseColor("#DDDDDD"), 1f);
        dayTv.setTypeface(null, Typeface.BOLD);
        dayTv.setPadding(0, dp(8), 0, dp(8));
        dayTv.setLayoutParams(weightLp(1));
        header.addView(dayTv);

        TextView winsTv = label(wins, 17f, 0f, Color.parseColor("#FFE08A"), 1f);
        winsTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        winsTv.setPadding(dp(8), 0, dp(4), 0);
        header.addView(winsTv);
        return header;
    }

    private View entryCard(HistoryEntry entry, boolean newest, boolean oldest) {
        LinearLayout card = card(R.drawable.card_team1, dp(8));
        ((LinearLayout.LayoutParams) card.getLayoutParams()).width = 0;
        ((LinearLayout.LayoutParams) card.getLayoutParams()).weight = 1;

        // Bei nur einem Spiel gibt es keine Reihenfolge zu erklaeren.
        if (newest != oldest) {
            TextView badge = label(
                getString(newest ? R.string.history_newest : R.string.history_oldest),
                11f, 0.12f, Color.parseColor(newest ? "#FFD700" : "#9A9A9A"), 1f);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setPadding(0, 0, 0, dp(5));
            card.addView(badge);
        }

        TextView score = label(scoreLine(entry), 18f, 0f, Color.WHITE, 1f);
        score.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        card.addView(score);

        String winner = HistoryEntry.DRAW.equals(entry.winner)
            ? HistoryEntry.DRAW : "Gewinner: " + entry.winner;
        if (entry.isSchneider()) {
            winner += "  ·  Schneider";
        }
        addLine(card, winner, 14f, "#FFD700");
        String sub = entry.date;
        if (!entry.sessionLabel.isEmpty()) {
            sub += "   |   " + entry.sessionLabel;
        }
        addLine(card, sub, 13f, "#A8A8A8");

        card.setOnLongClickListener(v -> {
            confirm("Eintrag löschen?", scoreLine(entry) + "\n" + entry.date, "Löschen", () -> {
                // Ueber den Schluessel suchen: nach einem App-Wechsel kann die
                // Historie neu geladen sein und andere Objekte enthalten.
                List<HistoryEntry> remaining = new ArrayList<>(history);
                for (int i = 0; i < remaining.size(); i++) {
                    if (remaining.get(i).gameKey().equals(entry.gameKey())) {
                        remaining.remove(i);
                        changeHistory(remaining, "Spiel gelöscht");
                        return;
                    }
                }
            });
            return true;
        });
        return card;
    }

    private String scoreLine(HistoryEntry entry) {
        return entry.team1Name + "  " + entry.score1 + " : " + entry.score2 + "  " + entry.team2Name;
    }

    private String gamesText(int games) {
        return games + (games == 1 ? " Spiel" : " Spiele");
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

    // ---------------------------------------------------------------- Aendern

    /** Speichert eine geaenderte Historie und bietet an, das zurueckzunehmen. */
    private void changeHistory(List<HistoryEntry> changed, String message) {
        List<HistoryEntry> before = history;
        applyHistory(changed);
        Snackbar bar = Snackbar.make(findViewById(R.id.rootLayout), message, UNDO_BAR_MS)
            .setAction("Rückgängig", v -> applyHistory(before));
        MainActivity.styleSnackbar(bar);
        bar.show();
    }

    private void applyHistory(List<HistoryEntry> entries) {
        HistoryEntry.sortNewestFirst(entries);
        history = entries;
        storage.saveHistory(history);
        renderView();
    }

    private void show(AlertDialog.Builder builder) {
        if (openDialog == null || !openDialog.isShowing()) {
            openDialog = builder.show();
        }
    }

    private void confirm(String title, String message, String action, Runnable onConfirm) {
        show(new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(action, (dialog, which) -> onConfirm.run())
            .setNegativeButton("Abbrechen", null));
    }

    private void confirmDeleteGroup(String key) {
        String[] names = key.split("\\|", 2);
        confirm("Gruppe löschen?",
            "Alle Einträge für " + names[0] + " vs " + names[1] + " werden gelöscht.", "Löschen", () -> {
                List<HistoryEntry> remaining = new ArrayList<>(history);
                remaining.removeIf(entry -> entry.pairingKey().equals(key));
                changeHistory(remaining, "Gruppe gelöscht");
            });
    }

    private void confirmClearAll() {
        confirm("Historie löschen?",
            "Alle " + history.size() + " Einträge werden gelöscht.", "Alles löschen",
            () -> changeHistory(new ArrayList<>(), "Historie gelöscht"));
    }

    // ---------------------------------------------------------------- Teilen und Export

    private void shareText(String text) {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(share, "Ergebnis teilen"));
    }

    private void showExportMenu() {
        show(new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Historie exportieren")
            .setItems(new String[]{"Auf dem Gerät speichern", "Datei teilen"}, (dialog, which) -> {
                if (which == 0) {
                    saveLauncher.launch(EXPORT_FILE);
                } else {
                    shareExportFile();
                }
            }));
    }

    private void writeExport(OutputStream out) throws IOException {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("history", storage.loadHistory());
        data.put("pairings", buildGroups());
        out.write(new Gson().toJson(data).getBytes(StandardCharsets.UTF_8));
    }

    private void saveExportTo(Uri uri) {
        if (uri == null) {
            return;
        }
        // "wt": eine vorhandene, laengere Datei wird vollstaendig ersetzt.
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) {
                throw new IOException("Datei nicht beschreibbar");
            }
            writeExport(out);
            toast("Historie gespeichert.");
        } catch (IOException | RuntimeException e) {
            toast("Export fehlgeschlagen.");
        }
    }

    private void shareExportFile() {
        File dir = new File(getCacheDir(), "export");
        File file = new File(dir, EXPORT_FILE);
        try {
            if (!dir.exists() && !dir.mkdirs()) {
                throw new IOException("Ordner nicht anlegbar");
            }
            try (OutputStream out = new FileOutputStream(file)) {
                writeExport(out);
            }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".provider", file);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("application/json");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.putExtra(Intent.EXTRA_SUBJECT, "Watten Historie Export");
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Historie teilen"));
        } catch (IOException | RuntimeException e) {
            toast("Export fehlgeschlagen.");
        }
    }

    // ---------------------------------------------------------------- Import

    /** Liest im Hintergrund, weil Dateien aus der Cloud langsam sein koennen. */
    private void readImportFile(Uri uri) {
        if (uri == null) {
            return;
        }
        background.execute(() -> {
            HistoryImport result = null;
            String error = "Import fehlgeschlagen.";
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    result = HistoryImport.parse(
                        HistoryImport.read(new InputStreamReader(in, StandardCharsets.UTF_8)));
                }
            } catch (HistoryImport.TooLargeException e) {
                error = "Datei ist zu groß.";
            } catch (IOException | RuntimeException ignored) {
                // Meldung steht schon in error
            }
            HistoryImport finalResult = result;
            String finalError = error;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    Toast.makeText(getApplicationContext(),
                        "Import unterbrochen, bitte noch einmal starten.", Toast.LENGTH_LONG).show();
                    return;
                }
                if (finalResult == null) {
                    toast(finalError);
                } else {
                    showImportDialog(finalResult);
                }
            });
        });
    }

    private void showImportDialog(HistoryImport imported) {
        if (imported.valid.isEmpty()) {
            toast("Keine gültige Historie in der Datei gefunden.");
            return;
        }
        if (imported.valid.size() > HistoryImport.MAX_ENTRIES) {
            toast("Zu viele Spiele in der Datei (höchstens " + HistoryImport.MAX_ENTRIES + ").");
            return;
        }
        int added = imported.missingIn(history).size();
        int known = imported.valid.size() - added;

        String message = gamesText(imported.valid.size()) + " in der Datei, davon " + added + " neu.";
        if (known > 0) {
            message += "\nSchon vorhandene Spiele werden beim Hinzufügen übersprungen.";
        }
        if (imported.skipped > 0) {
            message += "\nUnlesbar und ausgelassen: " + imported.skipped;
        }
        message += "\n\n\"Ersetzen\" löscht die bisherige Historie.";

        show(new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Historie importieren")
            .setMessage(message)
            .setPositiveButton("Hinzufügen", (dialog, which) -> {
                List<HistoryEntry> missing = imported.missingIn(history);
                if (missing.isEmpty()) {
                    toast("Alle Spiele sind schon vorhanden.");
                    return;
                }
                List<HistoryEntry> combined = new ArrayList<>(history);
                combined.addAll(missing);
                changeHistory(combined, gamesText(missing.size()) + " hinzugefügt");
            })
            .setNeutralButton("Ersetzen", (dialog, which) ->
                changeHistory(new ArrayList<>(imported.valid), "Historie ersetzt"))
            .setNegativeButton("Abbrechen", null));
    }

    private Map<String, List<HistoryEntry>> buildGroups() {
        Map<String, List<HistoryEntry>> groups = new LinkedHashMap<>();
        for (HistoryEntry entry : history) {
            groups.computeIfAbsent(entry.pairingKey(), k -> new ArrayList<>()).add(entry);
        }
        return groups;
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    // ---------------------------------------------------------------- Bausteine

    private LinearLayout card(int background, int bottomMargin) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ContextCompat.getDrawable(this, background));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, bottomMargin);
        card.setLayoutParams(lp);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        return card;
    }

    private void addLine(LinearLayout card, String text, float sizeSp, String color) {
        TextView line = label(text, sizeSp, 0f, Color.parseColor(color), 1f);
        line.setLayoutParams(topMarginLp(dp(5)));
        card.addView(line);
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
        button.setTextSize(12f);
        button.setAllCaps(false);
        button.setTypeface(null, Typeface.BOLD);
        button.setTextColor(Color.parseColor("#DDDDDD"));
        button.setBackgroundTintList(ColorStateList.valueOf(
            Color.parseColor("#1C1C1C")));
        button.setMinHeight(dp(48)); // waechst bei grosser Schrift mit
        int hp = dp(12);
        button.setPadding(hp, 0, hp, 0);
        button.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
