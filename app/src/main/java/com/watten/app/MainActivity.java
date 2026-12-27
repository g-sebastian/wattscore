package com.watten.app;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class MainActivity extends AppCompatActivity {

    private static final int[] TARGETS = {11, 15, 18};
    /** So lange bleibt der Bildschirm nach der letzten Beruehrung an. */
    private static final long KEEP_AWAKE_MS = 10 * 60 * 1000L;
    private static final int UNDO_BAR_MS = 8000;
    private static final int MAX_TEAM_SUGGESTIONS = 8;
    private static final int MOVES_SHOW = 10;
    /** Damit der Punktestand hinter dem Namen immer lesbar bleibt. */
    private static final int MAX_NAME_IN_UNDO = 14;

    private List<GameSession> sessions = new ArrayList<>();
    private int currentIdx = 0;

    /** Nur zum Anzeigen (Tagesstand, fruehere Teams). Geschrieben wird ueber storage. */
    private List<HistoryEntry> history = new ArrayList<>();
    private int target = Storage.DEFAULT_TARGET;

    private LinearLayout tabStrip;
    private TextView tvTeam1Name;
    private TextView tvTeam2Name;
    private TextView tvScore1;
    private TextView tvScore2;
    private TextView tvStatus1;
    private TextView tvStatus2;
    private LinearLayout moveLog1;
    private LinearLayout moveLog2;
    private View progressBar1;
    private View progressBar2;
    private View cardTeam1;
    private View cardTeam2;
    private Button btnUndo;
    private Button btnHistory;
    private Button btnMenu;
    private Button btnSaveGame;

    private ObjectAnimator pulseAnim1;
    private ObjectAnimator pulseAnim2;
    // Laufende Balken-Animationen merken, damit sich bei schnellem Tippen
    // nicht mehrere Animatoren auf denselben LayoutParams ueberlagern
    // (das hat den Fortschrittsbalken flackern lassen).
    private ValueAnimator barAnim1;
    private ValueAnimator barAnim2;

    private TextView tvDayHint;

    private Storage storage;
    /** Offener Dialog; verhindert, dass ein Doppeltipp zwei Dialoge oeffnet. */
    private AlertDialog openDialog;
    private Snackbar undoBar;
    private Toast undoPreview;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable allowSleep =
        () -> getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Ab Android 15 (targetSdk 35+) ist Edge-to-Edge erzwungen: die App
        // zeichnet unter Status- und Navigationsleiste. Muss VOR
        // setContentView() aktiviert werden.
        // Die App ist immer dunkel, die Symbole der Systemleisten also hell -
        // auch wenn das Handy selbst auf hellem Design steht.
        SystemBarStyle dark = SystemBarStyle.dark(Color.TRANSPARENT);
        EdgeToEdge.enable(this, dark, dark);
        super.onCreate(savedInstanceState);
        // Aus dem Play Store heraus gestartet, legt Android beim naechsten Tipp
        // auf das App-Symbol eine zweite Instanz ueber die erste. Dann einfach
        // zur vorhandenen zurueckkehren.
        if (!isTaskRoot() && Intent.ACTION_MAIN.equals(getIntent().getAction())
                && getIntent().hasCategory(Intent.CATEGORY_LAUNCHER)) {
            finish();
            return;
        }
        setContentView(R.layout.activity_main);
        applyWindowInsets();

        storage = new Storage(this);
        loadGames();
        initViews();
        rebuildTabs();
    }

    /**
     * Reserviert den Platz der Systemleisten als Padding am Wurzel-Layout.
     * Ersetzt die frueheren festen Werte (paddingTop 50dp / paddingBottom 28dp),
     * die auf Geraeten mit 3-Knopf-Navigation dazu gefuehrt haben, dass der
     * Button "SPIEL BEENDEN" teilweise unter der Navigationsleiste lag.
     */
    private void applyWindowInsets() {
        View root = findViewById(R.id.rootLayout);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return windowInsets; // auch die Rueckgaengig-Leiste braucht den Abstand
        });
    }

    private void loadGames() {
        sessions = storage.loadSessions();
        if (sessions.isEmpty()) {
            sessions.add(newSession());
        }
        currentIdx = storage.loadSessionIndex();
        if (currentIdx < 0 || currentIdx >= sessions.size()) {
            currentIdx = 0;
        }
        target = storage.loadTarget();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Bei offenem Dialog nicht neu laden: er arbeitet noch mit den
        // bisherigen Objekten, seine Eingabe ginge sonst verloren.
        if (!dialogOpen()) {
            loadGames();
            rebuildTabs();
        }
        history = storage.loadHistory();
        updateUI();
        keepAwake();
        checkWin();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Endlos laufende Puls-Animation stoppen, sonst laeuft sie im
        // Hintergrund weiter und kostet unnoetig Akku.
        stopPulse(1);
        stopPulse(2);
        handler.removeCallbacksAndMessages(null);
        dismissUndoBar();
        saveSessions();
    }

    @Override
    protected void onDestroy() {
        if (dialogOpen()) {
            openDialog.dismiss();
        }
        super.onDestroy();
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        keepAwake();
    }

    /** Haelt den Bildschirm an, solange gespielt wird, aber nicht endlos. */
    private void keepAwake() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        handler.removeCallbacks(allowSleep);
        handler.postDelayed(allowSleep, KEEP_AWAKE_MS);
    }

    private void saveSessions() {
        storage.saveSessions(sessions, currentIdx);
    }

    private boolean dialogOpen() {
        return openDialog != null && openDialog.isShowing();
    }

    private void show(AlertDialog.Builder builder) {
        openDialog = builder.show();
    }

    /** Kurze Meldung mit der Moeglichkeit, die Aktion zurueckzunehmen. */
    private void showUndoBar(String text, int action, Runnable undo) {
        Snackbar bar = Snackbar.make(findViewById(R.id.rootLayout), text, UNDO_BAR_MS);
        bar.setAction(action, v -> {
            // Zweiter Tipp oder schon ueberholt, waehrend die Leiste ausblendet
            if (undoBar != bar) {
                return;
            }
            undoBar = null;
            undo.run();
            saveSessions();
            rebuildTabs();
            updateUI();
            checkWin();
        });
        styleSnackbar(bar);
        undoBar = bar;
        bar.show();
    }

    static void styleSnackbar(Snackbar snackbar) {
        snackbar.setBackgroundTint(Color.parseColor("#333333"));
        snackbar.setTextColor(Color.WHITE);
        snackbar.setActionTextColor(Color.parseColor("#FFD700"));
    }

    private void dismissUndoBar() {
        if (undoBar != null) {
            undoBar.dismiss();
            undoBar = null;
        }
    }

    private GameSession cur() {
        return sessions.get(currentIdx);
    }

    /**
     * Vergibt die naechste freie Spielnummer. Vorher wurde
     * sessions.size() + 1 benutzt - nach dem Loeschen eines Spiels
     * entstanden dadurch doppelte Namen ("Spiel 3" zweimal).
     */
    private GameSession newSession() {
        int highest = 0;
        for (GameSession session : sessions) {
            if (session.label != null && session.label.startsWith("Spiel ")) {
                try {
                    highest = Math.max(highest, Integer.parseInt(session.label.substring(6).trim()));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return new GameSession(UUID.randomUUID().toString(), "Spiel " + (highest + 1), "TEAM 1", "TEAM 2");
    }

    private void initViews() {
        tabStrip = findViewById(R.id.tabStrip);
        tvTeam1Name = findViewById(R.id.tvTeam1Name);
        tvTeam2Name = findViewById(R.id.tvTeam2Name);
        tvScore1 = findViewById(R.id.tvScore1);
        tvScore2 = findViewById(R.id.tvScore2);
        tvStatus1 = findViewById(R.id.tvStatus1);
        tvStatus2 = findViewById(R.id.tvStatus2);
        moveLog1 = findViewById(R.id.moveLog1);
        moveLog2 = findViewById(R.id.moveLog2);
        tvDayHint = findViewById(R.id.tvDayHint);
        progressBar1 = findViewById(R.id.progressBar1);
        progressBar2 = findViewById(R.id.progressBar2);
        cardTeam1 = findViewById(R.id.cardTeam1);
        cardTeam2 = findViewById(R.id.cardTeam2);
        btnUndo = findViewById(R.id.btnUndo);
        btnHistory = findViewById(R.id.btnHistory);
        btnMenu = findViewById(R.id.btnMenu);
        btnSaveGame = findViewById(R.id.btnSaveGame);

        findViewById(R.id.btn2Team1).setOnClickListener(v -> addPoints(1, 2));
        findViewById(R.id.btn3Team1).setOnClickListener(v -> addPoints(1, 3));
        findViewById(R.id.btn4Team1).setOnClickListener(v -> addPoints(1, 4));
        findViewById(R.id.btn5Team1).setOnClickListener(v -> addPoints(1, 5));
        findViewById(R.id.btnMinus2Team1).setOnClickListener(v -> addPoints(1, -2));

        findViewById(R.id.btn2Team2).setOnClickListener(v -> addPoints(2, 2));
        findViewById(R.id.btn3Team2).setOnClickListener(v -> addPoints(2, 3));
        findViewById(R.id.btn4Team2).setOnClickListener(v -> addPoints(2, 4));
        findViewById(R.id.btn5Team2).setOnClickListener(v -> addPoints(2, 5));
        findViewById(R.id.btnMinus2Team2).setOnClickListener(v -> addPoints(2, -2));

        for (int team = 1; team <= 2; team++) {
            final int number = team;
            (team == 1 ? tvTeam1Name : tvTeam2Name).setOnClickListener(v -> openRenameDialog(number));
            (team == 1 ? cardTeam1 : cardTeam2).setOnLongClickListener(v -> {
                openRenameDialog(number);
                return true;
            });
        }

        btnUndo.setOnClickListener(v -> performUndo());
        btnUndo.setOnLongClickListener(v -> {
            previewUndo();
            return true;
        });
        btnHistory.setOnClickListener(v -> startActivity(
            // SINGLE_TOP: ein Doppeltipp soll keine zweite Historie oeffnen.
            new Intent(this, HistoryActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)));
        btnMenu.setOnClickListener(v -> {
            if (!dialogOpen()) {
                showMainMenu();
            }
        });
        btnSaveGame.setOnClickListener(v -> {
            if (!dialogOpen()) {
                confirmSaveGame();
            }
        });
    }

    private void rebuildTabs() {
        tabStrip.removeAllViews();
        float density = getResources().getDisplayMetrics().density;

        for (int i = 0; i < sessions.size(); i++) {
            final int idx = i;
            GameSession session = sessions.get(i);
            Button tab = new Button(this);
            tab.setText(tabTitle(session));
            tab.setTextSize(13f);
            tab.setAllCaps(false);
            tab.setTypeface(null, Typeface.BOLD);
            int horizontalPadding = (int) (16 * density);
            tab.setPadding(horizontalPadding, 0, horizontalPadding, 0);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                (int) (48 * density)
            );
            lp.setMargins(0, 0, (int) (5 * density), 0);
            tab.setLayoutParams(lp);

            boolean active = i == currentIdx;
            tab.setBackgroundTintList(ColorStateList.valueOf(
                active ? Color.WHITE : Color.parseColor("#1C1C1C")
            ));
            tab.setTextColor(active ? Color.BLACK : Color.parseColor("#B0B0B0"));
            tab.setOnClickListener(v -> selectTab(idx));
            tab.setOnLongClickListener(v -> {
                if (!dialogOpen()) {
                    showSessionMenu(session);
                }
                return true;
            });
            tabStrip.addView(tab);
        }

        Button add = new Button(this);
        add.setText("+");
        add.setTextSize(18f);
        add.setTypeface(null, Typeface.BOLD);
        add.setContentDescription("Neues Spiel hinzufügen");
        int size = (int) (48 * density);
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(size, size);
        addLp.setMargins((int) (4 * density), 0, 0, 0);
        add.setLayoutParams(addLp);
        add.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#1C1C1C")));
        add.setTextColor(Color.parseColor("#CCCCCC"));
        add.setPadding(0, 0, 0, 0);
        add.setOnClickListener(v -> {
            sessions.add(newSession());
            selectTab(sessions.size() - 1);
        });
        tabStrip.addView(add);
        scrollToActiveTab();
    }

    private void selectTab(int idx) {
        dismissUndoBar();
        currentIdx = idx;
        saveSessions();
        rebuildTabs();
        updateUI();
        // Verzoegert, weil ein Dialog, der hierher fuehrt, noch als offen gilt.
        handler.post(this::checkWin);
    }

    private void scrollToActiveTab() {
        HorizontalScrollView scroller = (HorizontalScrollView) tabStrip.getParent();
        scroller.post(() -> {
            View tab = tabStrip.getChildAt(currentIdx);
            if (tab != null) {
                scroller.smoothScrollTo(tab.getLeft() - (scroller.getWidth() - tab.getWidth()) / 2, 0);
            }
        });
    }

    private void showSessionMenu(GameSession session) {
        show(new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle(tabTitle(session))
            .setItems(new String[]{"Umbenennen", "Dieses Spiel löschen"}, (dialog, which) -> {
                if (which == 0) {
                    showSessionRenameDialog(session);
                } else {
                    confirmDeleteSession(session);
                }
            }));
    }

    private void showSessionRenameDialog(GameSession session) {
        EditText input = editText(session.label);
        show(new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Spiel umbenennen")
            .setView(input)
            .setPositiveButton("OK", (dialog, which) -> {
                String name = HistoryEntry.cleanName(input.getText().toString());
                if (!name.isEmpty()) {
                    session.label = name;
                    saveSessions();
                    rebuildTabs();
                }
            })
            .setNegativeButton("Abbrechen", null));
        showKeyboard(input);
    }

    /** Ein selbst vergebener Spielname geht vor, sonst stehen die Teams im Tab. */
    private String tabTitle(GameSession session) {
        boolean defaultLabel = session.label.matches("Spiel( \\d+)?");
        boolean defaultNames = "TEAM 1".equals(session.team1Name) && "TEAM 2".equals(session.team2Name);
        if (!defaultLabel || defaultNames) {
            return shorten(session.label, 22);
        }
        return shorten(session.team1Name, 10) + " - " + shorten(session.team2Name, 10);
    }

    /** Kuerzt nach ganzen Zeichen, damit Emojis nicht zerschnitten werden. */
    private String shorten(String name, int max) {
        if (name.codePointCount(0, name.length()) <= max) {
            return name;
        }
        return name.substring(0, name.offsetByCodePoints(0, max)).trim() + "…";
    }

    private void confirmDeleteSession(GameSession session) {
        if (sessions.size() <= 1) {
            Toast.makeText(this, "Mindestens ein Spiel muss offen bleiben.", Toast.LENGTH_SHORT).show();
            return;
        }
        String title = tabTitle(session);
        show(new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Spiel löschen?")
            .setMessage("\"" + title + "\" (" + session.score1 + " : " + session.score2 + ") wird entfernt.")
            .setPositiveButton("Löschen", (dialog, which) -> deleteSession(session))
            .setNegativeButton("Abbrechen", null));
    }

    private void deleteSession(GameSession session) {
        int idx = sessions.indexOf(session);
        if (idx < 0) {
            return;
        }
        // Das aktive Spiel merken: seine Nummer verschiebt sich, wenn ein Tab
        // links davon verschwindet. Sonst landen Punkte im falschen Spiel.
        GameSession activeBefore = cur();
        String title = tabTitle(session);
        sessions.remove(idx);
        selectTab(session == activeBefore
            ? Math.min(idx, sessions.size() - 1)
            : sessions.indexOf(activeBefore));
        showUndoBar("\"" + title + "\" gelöscht", R.string.action_undo, () -> {
            sessions.add(idx, session);
            currentIdx = sessions.indexOf(activeBefore);
        });
    }

    private void addPoints(int team, int points) {
        if (dialogOpen()) {
            return;
        }
        GameSession session = cur();
        int delta = session.addPoints(team, points, target);
        if (delta == 0) {
            Toast.makeText(this,
                points > 0 ? "Das Spiel ist schon entschieden." : "Punktestand ist bereits 0.",
                Toast.LENGTH_SHORT).show();
            return;
        }

        dismissUndoBar();
        saveSessions();
        updateUI();
        animateScore(team == 1 ? tvScore1 : tvScore2, delta > 0);
        checkWin();
    }

    private void performUndo() {
        GameSession session = cur();
        if (!session.canUndo()) {
            return;
        }
        GameSession before = session.copy();
        String change = undoText(session, R.string.undo_change, MAX_NAME_IN_UNDO);
        session.undo();
        dismissUndoBar();
        saveSessions();
        updateUI();
        vibrate(28);
        showUndoBar(change, R.string.action_restore, () -> {
            session.restoreScores(before);
            // Das Spielziel kann inzwischen hoeher sein.
            session.winAnnounced &= session.isOver(target);
        });
    }

    /** Sagt vorab, was Rueckgaengig aendern wuerde, ohne etwas zu aendern. */
    private void previewUndo() {
        GameSession session = cur();
        if (!session.canUndo()) {
            return;
        }
        if (undoPreview != null) {
            undoPreview.cancel();
        }
        // Toast statt Leiste: eine offene "Wiederherstellen"-Leiste bleibt stehen.
        undoPreview = Toast.makeText(this,
            undoText(session, R.string.undo_preview, MAX_NAME_IN_UNDO), Toast.LENGTH_LONG);
        undoPreview.show();
    }

    /** Welches Team Rueckgaengig trifft, mit Punktestand vorher und nachher. */
    private String undoText(GameSession session, int format, int maxName) {
        UndoStep step = session.nextUndo();
        String name = step.team == 1 ? session.team1Name : session.team2Name;
        int score = step.team == 1 ? session.score1 : session.score2;
        return getString(format, shorten(name, maxName), score, score - step.delta);
    }

    private void updateUndoButton() {
        GameSession session = cur();
        boolean canUndo = session.canUndo();
        btnUndo.setAlpha(canUndo ? 1f : 0.18f);
        btnUndo.setEnabled(canUndo);
        if (undoPreview != null) {
            undoPreview.cancel(); // der Stand hat sich geaendert
            undoPreview = null;
        }
        btnUndo.setContentDescription(canUndo
            ? undoText(session, R.string.cd_undo_change, Integer.MAX_VALUE)
            : getString(R.string.cd_undo));
    }

    private void animateScore(TextView view, boolean positive) {
        if (positive) {
            AnimatorSet set = new AnimatorSet();
            set.playTogether(
                ObjectAnimator.ofFloat(view, "scaleX", 1f, 1.15f, 1f),
                ObjectAnimator.ofFloat(view, "scaleY", 1f, 1.15f, 1f)
            );
            set.setDuration(230);
            set.setInterpolator(new OvershootInterpolator(2.5f));
            set.start();
            vibrate(16);
        } else {
            ObjectAnimator.ofFloat(view, "translationX", 0f, -9f, 9f, -5f, 5f, 0f)
                .setDuration(200)
                .start();
            vibrate(42);
        }
    }

    private void vibrate(int ms) {
        try {
            Vibrator vibrator;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // getSystemService(VIBRATOR_SERVICE) ist seit API 31 deprecated.
                VibratorManager manager =
                    (VibratorManager) getSystemService(VIBRATOR_MANAGER_SERVICE);
                vibrator = manager != null ? manager.getDefaultVibrator() : null;
            } else {
                vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } catch (Exception ignored) {
        }
    }

    /** Zeigt den Gewinner-Dialog, einmal pro erreichtem Sieg. */
    private void checkWin() {
        GameSession session = cur();
        if (isFinishing() || !session.isOver(target) || session.winAnnounced || dialogOpen()) {
            return;
        }
        vibrate(90);
        boolean draw = HistoryEntry.DRAW.equals(session.leader());
        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle(draw ? HistoryEntry.DRAW : session.leader() + " gewinnt!")
            .setMessage(scoreLine(session) + "\n\nSpiel speichern und neu beginnen?")
            .setPositiveButton("Speichern & Neu", (dialog, which) -> saveAndReset(session))
            .setNegativeButton("Schließen", (dialog, which) -> markWinAnnounced(session))
            .setOnCancelListener(dialog -> markWinAnnounced(session));
        if (session.canUndo()) {
            builder.setNeutralButton("Rückgängig", (dialog, which) -> performUndo());
        }
        show(builder);
        // Ein versehentlicher Tipp daneben soll den Dialog nicht schliessen.
        openDialog.setCanceledOnTouchOutside(false);
    }

    private void markWinAnnounced(GameSession session) {
        session.winAnnounced = true;
        saveSessions();
    }

    private String scoreLine(GameSession session) {
        return session.team1Name + "  " + session.score1 + " : " + session.score2 + "  " + session.team2Name;
    }

    private void confirmSaveGame() {
        GameSession session = cur();
        if (session.score1 == 0 && session.score2 == 0) {
            Toast.makeText(this, "Noch keine Punkte, nichts zu speichern.", Toast.LENGTH_SHORT).show();
            return;
        }
        String message = scoreLine(session);
        if (!session.isOver(target)) {
            message += "\n\nNoch kein Team hat " + target + " Punkte. ";
            message += HistoryEntry.DRAW.equals(session.leader())
                ? "Das Spiel zählt als unentschieden."
                : session.leader() + " führt und zählt als Sieger.";
        }
        show(new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Spiel beenden?")
            .setMessage(message)
            .setPositiveButton("Speichern", (dialog, which) -> saveAndReset(session))
            .setNegativeButton("Abbrechen", null));
    }

    private void saveAndReset(GameSession session) {
        GameSession before = session.copy();
        HistoryEntry entry = HistoryEntry.of(session, target, new Date());
        storage.addToHistory(entry);
        session.resetScores();
        saveSessions();
        history = storage.loadHistory();
        updateUI();
        showUndoBar("Gespeichert: " + entry.score1 + " : " + entry.score2, R.string.action_undo, () -> {
            storage.removeFromHistory(entry);
            history = storage.loadHistory();
            // Der Dialog soll nach dem Zurueckholen nicht sofort wieder aufgehen.
            before.winAnnounced = before.isOver(target);
            session.restoreScores(before);
        });
    }

    private void showMainMenu() {
        GameSession session = cur();
        show(new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Optionen")
            .setItems(new String[]{
                "Spielziel: " + target + " Punkte",
                "Punkte zurücksetzen",
                "Teamname ändern",
                "Aktuelles Spiel umbenennen",
                "Aktuelles Spiel löschen"
            }, (dialog, which) -> {
                switch (which) {
                    case 0:
                        showTargetDialog();
                        break;
                    case 1:
                        resetPoints(session);
                        break;
                    case 2:
                        showTeamRenameMenu();
                        break;
                    case 3:
                        showSessionRenameDialog(session);
                        break;
                    case 4:
                        confirmDeleteSession(session);
                        break;
                }
            }));
    }

    private void showTargetDialog() {
        String[] labels = new String[TARGETS.length];
        int checked = -1;
        for (int i = 0; i < TARGETS.length; i++) {
            labels[i] = TARGETS[i] + " Punkte  (gespannt ab " + (TARGETS[i] - 2) + ")";
            if (TARGETS[i] == target) {
                checked = i;
            }
        }
        show(new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Gespielt wird bis")
            .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                target = TARGETS[which];
                storage.saveTarget(target);
                dialog.dismiss();
                // Ein bei 11 beendetes Spiel laeuft mit Ziel 15 wieder weiter.
                for (GameSession session : sessions) {
                    if (!session.isOver(target)) {
                        session.winAnnounced = false;
                    }
                }
                saveSessions();
                updateUI();
                checkWin();
            })
            .setNegativeButton("Abbrechen", null));
    }

    /** Ohne Rueckfrage, dafuer laesst es sich zuruecknehmen. */
    private void resetPoints(GameSession session) {
        GameSession before = session.copy();
        session.resetScores();
        saveSessions();
        updateUI();
        showUndoBar("Punkte zurückgesetzt", R.string.action_undo, () -> session.restoreScores(before));
    }

    private void showTeamRenameMenu() {
        GameSession session = cur();
        show(new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Welches Team umbenennen?")
            .setItems(new String[]{session.team1Name, session.team2Name},
                (dialog, which) -> showRenameDialog(which + 1)));
    }

    private void openRenameDialog(int team) {
        if (!dialogOpen()) {
            showRenameDialog(team);
        }
    }

    private void showRenameDialog(int team) {
        GameSession session = cur();
        EditText input = editText(team == 1 ? session.team1Name : session.team2Name);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(input);

        List<String> suggestions = recentTeams(session);
        if (!suggestions.isEmpty()) {
            TextView caption = new TextView(this);
            caption.setText(R.string.recent_teams);
            caption.setTextColor(Color.parseColor("#B0B0B0"));
            caption.setTextSize(13f);
            caption.setPadding(dp(24), dp(12), dp(24), 0);
            content.addView(caption);
            for (String name : suggestions) {
                TextView row = new TextView(this);
                row.setText(name);
                row.setTextColor(Color.WHITE);
                row.setTextSize(17f);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinHeight(dp(48));
                row.setPadding(dp(24), 0, dp(24), 0);
                row.setOnClickListener(v -> {
                    openDialog.dismiss();
                    renameTeam(session, team, name);
                });
                content.addView(row);
            }
        }
        ScrollView scroller = new ScrollView(this);
        scroller.addView(content);

        show(new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Team umbenennen")
            .setView(scroller)
            .setPositiveButton("OK", (dialog, which) ->
                renameTeam(session, team, input.getText().toString()))
            .setNegativeButton("Abbrechen", null));
        // Mit Vorschlaegen bleibt die Tastatur zu, damit sie nichts verdeckt.
        if (suggestions.isEmpty()) {
            showKeyboard(input);
        }
    }

    /** Zuletzt gespielte Teams, ohne die beiden aktuellen. */
    private List<String> recentTeams(GameSession session) {
        List<String> names = new ArrayList<>();
        for (HistoryEntry entry : history) {
            for (String name : new String[]{entry.team1Name, entry.team2Name}) {
                boolean skip = names.contains(name)
                    || name.equals(session.team1Name) || name.equals(session.team2Name)
                    || "TEAM 1".equals(name) || "TEAM 2".equals(name);
                if (!skip) {
                    names.add(name);
                }
                if (names.size() == MAX_TEAM_SUGGESTIONS) {
                    return names;
                }
            }
        }
        return names;
    }

    private void renameTeam(GameSession session, int team, String raw) {
        String name = HistoryEntry.cleanName(raw).toUpperCase(Locale.ROOT);
        if (name.isEmpty()) {
            return;
        }
        // Zwei gleich benannte Teams wuerden in der Historie zu einer
        // einzigen Paarung "X vs X" verschmelzen, in der alle Siege
        // demselben Team zugerechnet werden.
        if (name.equals(team == 1 ? session.team2Name : session.team1Name)) {
            Toast.makeText(this, "Beide Teams hätten denselben Namen.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (team == 1) {
            session.team1Name = name;
        } else {
            session.team2Name = name;
        }
        saveSessions();
        rebuildTabs();
        updateUI();
    }

    private void showKeyboard(EditText input) {
        input.requestFocus();
        if (openDialog.getWindow() != null) {
            openDialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
    }

    private void updateUI() {
        GameSession session = cur();
        tvTeam1Name.setText(session.team1Name);
        tvTeam2Name.setText(session.team2Name);
        tvScore1.setText(String.valueOf(session.score1));
        tvScore2.setText(String.valueOf(session.score2));
        updateUndoButton();
        updateDayHint(session);
        describePointButtons(session);
        rebuildMoveLog(moveLog1, session.moves1);
        rebuildMoveLog(moveLog2, session.moves2);
        updateCard(1, cardTeam1, tvStatus1, tvScore1, progressBar1, session.score1);
        updateCard(2, cardTeam2, tvStatus2, tvScore2, progressBar2, session.score2);
    }

    /** Zeigt den Tagesstand dieser Paarung, sonst den Hinweis zu den Tabs. */
    private void updateDayHint(GameSession session) {
        MatchStats today = MatchStats.of(GameDay.entriesOn(history, GameDay.today()),
            session.team1Name, session.team2Name);
        if (today.games == 0) {
            tvDayHint.setText(R.string.hint_tabs);
            tvDayHint.setTextColor(Color.parseColor("#9A9A9A"));
        } else {
            tvDayHint.setText(getString(R.string.today_score, today.wins()));
            tvDayHint.setTextColor(Color.parseColor("#FFD700"));
        }
    }

    /** Fuer TalkBack: ohne Teamname hiessen die Knoepfe beider Seiten gleich. */
    private void describePointButtons(GameSession session) {
        int[][] buttons = {
            {R.id.btn2Team1, R.id.btn3Team1, R.id.btn4Team1, R.id.btn5Team1, R.id.btnMinus2Team1},
            {R.id.btn2Team2, R.id.btn3Team2, R.id.btn4Team2, R.id.btn5Team2, R.id.btnMinus2Team2}};
        String[] points = {"plus 2", "plus 3", "plus 4", "plus 5", "minus 2"};
        for (int team = 0; team < 2; team++) {
            String name = team == 0 ? session.team1Name : session.team2Name;
            for (int i = 0; i < points.length; i++) {
                findViewById(buttons[team][i]).setContentDescription(name + " " + points[i]);
            }
            (team == 0 ? tvTeam1Name : tvTeam2Name)
                .setContentDescription(getString(R.string.cd_rename, name));
        }
    }

    private void rebuildMoveLog(LinearLayout container, List<String> moves) {
        container.removeAllViews();
        int count = Math.min(moves.size(), MOVES_SHOW);
        if (count > 0) {
            // Macht sichtbar, dass der neueste Eintrag oben steht.
            TextView caption = new TextView(this);
            caption.setText(R.string.log_latest);
            caption.setTextSize(9f);
            caption.setLetterSpacing(0.15f);
            caption.setTypeface(null, Typeface.BOLD);
            caption.setTextColor(Color.parseColor("#FFD700"));
            caption.setGravity(Gravity.CENTER);
            container.addView(caption);
        }
        for (int i = 0; i < count; i++) {
            String move = moves.get(i);
            TextView tv = new TextView(this);
            tv.setText(move);
            tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            // Neuester Eintrag gross und hell, aeltere treten zurueck.
            tv.setTextSize(i == 0 ? 22f : 16f);
            tv.setAlpha(i == 0 ? 1f : Math.max(0.4f, 0.75f - i * 0.05f));
            boolean negative = move.startsWith("-");
            tv.setTextColor(negative ? Color.parseColor("#FF6B6B") : Color.WHITE);
            tv.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lp.setMargins(0, dp(i == 0 ? 0 : 3), 0, 0);
            tv.setLayoutParams(lp);
            container.addView(tv);
        }
    }

    private void updateCard(int number, View card, TextView statusTv, TextView scoreTv, View bar, int score) {
        animateBar(number, bar, score);

        stopPulse(number);

        if (score >= target) {
            statusTv.setText("GEWONNEN");
            statusTv.setTextColor(Color.parseColor("#FFD700"));
            scoreTv.setTextColor(Color.parseColor("#FFD700"));
            bar.setBackground(ContextCompat.getDrawable(this, R.drawable.progress_fill_gold));
            card.setBackground(ContextCompat.getDrawable(this, R.drawable.card_hot_gold));
        } else if (score >= target - 2) {
            statusTv.setText("GESPANNT");
            statusTv.setTextColor(Color.parseColor("#FF6B35"));
            scoreTv.setTextColor(Color.parseColor("#FF6B35"));
            bar.setBackground(ContextCompat.getDrawable(this, R.drawable.progress_fill_orange));
            card.setBackground(ContextCompat.getDrawable(this, R.drawable.card_hot_orange));
            // Nur der Schriftzug pulsiert, Name und Punkte bleiben gut lesbar.
            ObjectAnimator pulse = ObjectAnimator.ofFloat(statusTv, "alpha", 1f, 0.4f);
            pulse.setDuration(700);
            pulse.setRepeatMode(ObjectAnimator.REVERSE);
            pulse.setRepeatCount(ObjectAnimator.INFINITE);
            pulse.start();
            if (number == 1) {
                pulseAnim1 = pulse;
            } else {
                pulseAnim2 = pulse;
            }
        } else {
            statusTv.setText("");
            scoreTv.setTextColor(Color.WHITE);
            bar.setBackground(ContextCompat.getDrawable(this, score >= target - 5
                ? R.drawable.progress_fill_yellow
                : R.drawable.progress_fill_white));
            card.setBackground(ContextCompat.getDrawable(this,
                number == 1 ? R.drawable.card_team1 : R.drawable.card_team2));
        }
    }

    private void animateBar(int number, View bar, int score) {
        ValueAnimator running = (number == 1) ? barAnim1 : barAnim2;
        if (running != null) {
            running.cancel();
        }
        bar.post(() -> {
            View track = (View) bar.getParent();
            if (track == null) {
                return;
            }
            int width = track.getWidth();
            if (width <= 0) {
                return;
            }
            ViewGroup.LayoutParams lp = bar.getLayoutParams();
            int targetWidth = (int) (width * Math.min(1f, score / (float) target));
            ValueAnimator animator = ValueAnimator.ofInt(lp.width, targetWidth);
            animator.setDuration(260);
            animator.addUpdateListener(valueAnimator -> {
                lp.width = (int) valueAnimator.getAnimatedValue();
                bar.setLayoutParams(lp);
            });
            if (number == 1) {
                barAnim1 = animator;
            } else {
                barAnim2 = animator;
            }
            animator.start();
        });
    }

    private void stopPulse(int number) {
        ObjectAnimator existing = (number == 1) ? pulseAnim1 : pulseAnim2;
        if (existing != null) {
            existing.cancel();
        }
        if (number == 1) {
            pulseAnim1 = null;
            if (tvStatus1 != null) {
                tvStatus1.setAlpha(1f);
            }
        } else {
            pulseAnim2 = null;
            if (tvStatus2 != null) {
                tvStatus2.setAlpha(1f);
            }
        }
    }

    private EditText editText(String prefill) {
        EditText editText = new EditText(this);
        editText.setText(prefill);
        editText.setSelectAllOnFocus(true);
        editText.setSingleLine(true);
        editText.setTextColor(Color.WHITE);
        // Buendig mit Titel und Vorschlaegen des Dialogs
        editText.setPadding(dp(24), dp(12), dp(24), dp(12));
        return editText;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
