package com.watten.app;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class MainActivity extends AppCompatActivity {

    private static final int MAX_SCORE = 15;
    private static final int MOVES_SHOW = 10;
    /** Undo-Verlauf begrenzen, damit er bei langen Abenden nicht unbegrenzt waechst. */
    private static final int UNDO_LIMIT = 50;

    private List<GameSession> sessions = new ArrayList<>();
    private int currentIdx = 0;

    private final List<UndoState> undoStack = new ArrayList<>();
    private List<HistoryEntry> history = new ArrayList<>();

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

    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Ab Android 15 (targetSdk 35+) ist Edge-to-Edge erzwungen: die App
        // zeichnet unter Status- und Navigationsleiste. Muss VOR
        // setContentView() aktiviert werden.
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        applyWindowInsets();

        prefs = getSharedPreferences("WattenPrefs", MODE_PRIVATE);
        loadAll();
        ensureAtLeastOneSession();
        initViews();
        rebuildTabs();
        updateUI();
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
            return WindowInsetsCompat.CONSUMED;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadAll();
        ensureAtLeastOneSession();
        if (currentIdx >= sessions.size()) {
            currentIdx = 0;
        }
        clearUndoStack();
        rebuildTabs();
        updateUI();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Endlos laufende Puls-Animation stoppen, sonst laeuft sie im
        // Hintergrund weiter und kostet unnoetig Akku.
        stopPulse(1);
        stopPulse(2);
        saveAll();
    }

    private void ensureAtLeastOneSession() {
        if (sessions.isEmpty()) {
            sessions.add(newSession());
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

        cardTeam1.setOnLongClickListener(v -> {
            showRenameDialog(1);
            return true;
        });
        cardTeam2.setOnLongClickListener(v -> {
            showRenameDialog(2);
            return true;
        });

        btnUndo.setOnClickListener(v -> performUndo());
        btnHistory.setOnClickListener(v -> startActivity(new Intent(this, HistoryActivity.class)));
        btnMenu.setOnClickListener(v -> showMainMenu());
        btnSaveGame.setOnClickListener(v -> confirmSaveGame());
        updateUndoButton();
    }

    private void rebuildTabs() {
        tabStrip.removeAllViews();
        float density = getResources().getDisplayMetrics().density;

        for (int i = 0; i < sessions.size(); i++) {
            final int idx = i;
            GameSession session = sessions.get(i);
            Button tab = new Button(this);
            tab.setText(tabTitle(session));
            tab.setTextSize(10f);
            tab.setAllCaps(false);
            tab.setTypeface(null, Typeface.BOLD);
            int horizontalPadding = (int) (16 * density);
            tab.setPadding(horizontalPadding, 0, horizontalPadding, 0);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                (int) (34 * density)
            );
            lp.setMargins(0, 0, (int) (5 * density), 0);
            tab.setLayoutParams(lp);

            boolean active = i == currentIdx;
            tab.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                active ? Color.WHITE : Color.parseColor("#1C1C1C")
            ));
            tab.setTextColor(active ? Color.BLACK : Color.parseColor("#666666"));
            tab.setOnClickListener(v -> {
                currentIdx = idx;
                clearUndoStack();
                // FEHLER BEHOBEN: hier fehlte saveAll(). currentIdx wurde nie
                // gespeichert, onResume() hat den alten Wert aus den Prefs
                // wiederhergestellt - nach einem Besuch in der Historie war
                // man deshalb wieder in Spiel 1 statt im gewaehlten Tab.
                saveAll();
                rebuildTabs();
                updateUI();
            });
            tab.setOnLongClickListener(v -> {
                showSessionMenu(idx);
                return true;
            });
            tabStrip.addView(tab);
        }

        Button add = new Button(this);
        add.setText("+");
        add.setTextSize(18f);
        add.setTypeface(null, Typeface.BOLD);
        add.setContentDescription("Neues Spiel hinzufügen");
        int size = (int) (34 * density);
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(size, size);
        addLp.setMargins((int) (4 * density), 0, 0, 0);
        add.setLayoutParams(addLp);
        add.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#1C1C1C")));
        add.setTextColor(Color.parseColor("#555555"));
        add.setPadding(0, 0, 0, 0);
        add.setOnClickListener(v -> {
            sessions.add(newSession());
            currentIdx = sessions.size() - 1;
            clearUndoStack();
            saveAll();
            rebuildTabs();
            updateUI();
        });
        tabStrip.addView(add);
    }

    private void showSessionMenu(int idx) {
        GameSession session = sessions.get(idx);
        new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle(tabTitle(session))
            .setItems(new String[]{"Umbenennen", "Dieses Spiel löschen"}, (dialog, which) -> {
                if (which == 0) {
                    showSessionRenameDialog(idx);
                } else {
                    confirmDeleteSession(idx);
                }
            })
            .show();
    }

    private void showSessionRenameDialog(int idx) {
        android.widget.EditText input = editText(sessions.get(idx).label);
        new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Spiel umbenennen")
            .setView(input)
            .setPositiveButton("OK", (dialog, which) -> {
                String name = cleanName(input.getText().toString());
                if (!name.isEmpty()) {
                    sessions.get(idx).label = name;
                    saveAll();
                    rebuildTabs();
                }
            })
            .setNegativeButton("Abbrechen", null)
            .show();
    }

    private String tabTitle(GameSession session) {
        boolean defaultNames = "TEAM 1".equals(session.team1Name) && "TEAM 2".equals(session.team2Name);
        if (defaultNames) {
            return session.label;
        }
        return shortTabName(session.team1Name) + " - " + shortTabName(session.team2Name);
    }

    private String shortTabName(String name) {
        if (name == null) {
            return "";
        }
        String clean = name.trim();
        if (clean.length() <= 10) {
            return clean;
        }
        return clean.substring(0, 10).trim();
    }

    /**
     * Entfernt das Zeichen "|" aus Namen. Die Historie gruppiert Paarungen
     * ueber einen Schluessel der Form "TEAM A|TEAM B" und zerlegt ihn spaeter
     * wieder - ein "|" im Teamnamen haette diese Zuordnung zerstoert.
     */
    private String cleanName(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("|", "").trim();
    }

    private void confirmDeleteSession(int idx) {
        if (sessions.size() <= 1) {
            Toast.makeText(this, "Mindestens ein Spiel muss offen bleiben.", Toast.LENGTH_SHORT).show();
            return;
        }

        new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Spiel löschen?")
            .setMessage("\"" + sessions.get(idx).label + "\" wird entfernt.")
            .setPositiveButton("Löschen", (dialog, which) -> {
                sessions.remove(idx);
                if (currentIdx >= sessions.size()) {
                    currentIdx = sessions.size() - 1;
                }
                clearUndoStack();
                saveAll();
                rebuildTabs();
                updateUI();
            })
            .setNegativeButton("Abbrechen", null)
            .show();
    }

    private void addPoints(int team, int points) {
        GameSession session = cur();

        int before = (team == 1) ? session.score1 : session.score2;
        int after = Math.min(MAX_SCORE, Math.max(0, before + points));
        int delta = after - before;

        if (delta == 0) {
            // Der Punktestand wuerde sich nicht aendern (schon bei 15 bzw. 0).
            // Frueher wurde trotzdem ein Undo-Schritt angelegt und "+5" ins
            // Protokoll geschrieben, obwohl gar nichts passiert ist.
            Toast.makeText(this,
                after >= MAX_SCORE ? "Bereits bei " + MAX_SCORE + " Punkten." : "Punktestand ist bereits 0.",
                Toast.LENGTH_SHORT).show();
            return;
        }

        undoStack.add(new UndoState(
            session.score1,
            session.score2,
            new ArrayList<>(session.moves1),
            new ArrayList<>(session.moves2),
            session.winAnnounced
        ));
        while (undoStack.size() > UNDO_LIMIT) {
            undoStack.remove(0);
        }
        updateUndoButton();

        // FEHLER BEHOBEN: protokolliert wird jetzt die tatsaechlich
        // gutgeschriebene Differenz, nicht der gedrueckte Knopf. Bei Stand 14
        // und "+5" stand vorher "+5" im Protokoll, gezaehlt wurde aber nur +1 -
        // die Summe im Protokoll passte dann nicht zum Punktestand.
        String entry = (delta > 0 ? "+" : "") + delta;
        if (team == 1) {
            session.score1 = after;
            session.moves1.add(0, entry);
        } else {
            session.score2 = after;
            session.moves2.add(0, entry);
        }

        // Faellt der Stand wieder unter 15, darf der Gewinner-Dialog erneut kommen.
        if (session.score1 < MAX_SCORE && session.score2 < MAX_SCORE) {
            session.winAnnounced = false;
        }

        saveAll();
        updateUI();
        animateScore(team == 1 ? tvScore1 : tvScore2, delta > 0);
        checkWin();
    }

    private void performUndo() {
        if (undoStack.isEmpty()) {
            return;
        }

        GameSession session = cur();
        UndoState lastState = undoStack.remove(undoStack.size() - 1);
        session.score1 = lastState.score1;
        session.score2 = lastState.score2;
        session.moves1 = new ArrayList<>(lastState.moves1);
        session.moves2 = new ArrayList<>(lastState.moves2);
        session.winAnnounced = lastState.winAnnounced;
        updateUndoButton();
        saveAll();
        updateUI();
        vibrate(28);
    }

    private void updateUndoButton() {
        boolean canUndo = !undoStack.isEmpty();
        btnUndo.setAlpha(canUndo ? 1f : 0.18f);
        btnUndo.setEnabled(canUndo);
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

    private void checkWin() {
        GameSession session = cur();
        if (session.score1 < MAX_SCORE && session.score2 < MAX_SCORE) {
            return;
        }
        // Nur einmal pro erreichtem Sieg melden. Vorher ging der Dialog nach
        // "Abbrechen" bei jedem weiteren Tippen wieder auf.
        if (session.winAnnounced) {
            return;
        }
        session.winAnnounced = true;
        saveAll();

        boolean team1Won = session.score1 >= MAX_SCORE;
        String winner = team1Won ? session.team1Name : session.team2Name;
        String loser = team1Won ? session.team2Name : session.team1Name;
        // FEHLER BEHOBEN: die Namen standen in der Reihenfolge Gewinner/Verlierer,
        // die Punkte aber in der Reihenfolge Team 1 / Team 2. Bei einem Sieg von
        // Team 2 stand deshalb "TEAM 2  3 : 15  TEAM 1" - also der falsche Wert
        // beim falschen Namen.
        int winnerScore = team1Won ? session.score1 : session.score2;
        int loserScore = team1Won ? session.score2 : session.score1;
        vibrate(90);

        new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle(winner + " gewinnt!")
            .setMessage(winner + "  " + winnerScore + " : " + loserScore + "  " + loser
                + "\n\nSpiel speichern und zurücksetzen?")
            .setPositiveButton("Speichern & Neu", (dialog, which) -> saveAndReset(winner))
            .setNegativeButton("Abbrechen", null)
            .show();
    }

    private void confirmSaveGame() {
        GameSession session = cur();
        String leader = session.score1 > session.score2 ? session.team1Name
            : session.score2 > session.score1 ? session.team2Name : "Unentschieden";

        new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Spiel beenden?")
            .setMessage(session.team1Name + "  " + session.score1 + " : " + session.score2 + "  " + session.team2Name)
            .setPositiveButton("Speichern", (dialog, which) -> saveAndReset(leader))
            .setNegativeButton("Abbrechen", null)
            .show();
    }

    private void saveAndReset(String winner) {
        GameSession session = cur();
        String date = new SimpleDateFormat("dd.MM.yy  HH:mm", Locale.GERMAN).format(new Date());
        history.add(0, new HistoryEntry(
            date,
            session.team1Name,
            session.team2Name,
            session.score1,
            session.score2,
            winner,
            session.label
        ));

        session.score1 = 0;
        session.score2 = 0;
        session.moves1.clear();
        session.moves2.clear();
        session.winAnnounced = false;
        clearUndoStack();
        saveAll();
        updateUI();
        Toast.makeText(this, "Gespeichert", Toast.LENGTH_SHORT).show();
    }

    private void showMainMenu() {
        new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Optionen")
            .setItems(new String[]{
                "Punkte zurücksetzen",
                "Teamname ändern",
                "Aktuelles Spiel umbenennen",
                "Aktuelles Spiel löschen"
            }, (dialog, which) -> {
                switch (which) {
                    case 0:
                        confirmReset();
                        break;
                    case 1:
                        showTeamRenameMenu();
                        break;
                    case 2:
                        showSessionRenameDialog(currentIdx);
                        break;
                    case 3:
                        confirmDeleteSession(currentIdx);
                        break;
                }
            })
            .show();
    }

    private void confirmReset() {
        new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Zurücksetzen?")
            .setMessage("Aktueller Spielstand wird verworfen.")
            .setPositiveButton("Reset", (dialog, which) -> {
                GameSession session = cur();
                session.score1 = 0;
                session.score2 = 0;
                session.moves1.clear();
                session.moves2.clear();
                session.winAnnounced = false;
                clearUndoStack();
                saveAll();
                updateUI();
            })
            .setNegativeButton("Abbrechen", null)
            .show();
    }

    private void showTeamRenameMenu() {
        GameSession session = cur();
        new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Welches Team umbenennen?")
            .setItems(new String[]{session.team1Name, session.team2Name}, (dialog, which) -> showRenameDialog(which + 1))
            .show();
    }

    private void showRenameDialog(int team) {
        GameSession session = cur();
        android.widget.EditText input = editText(team == 1 ? session.team1Name : session.team2Name);
        new AlertDialog.Builder(this, R.style.DarkDialog)
            .setTitle("Team umbenennen")
            .setView(input)
            .setPositiveButton("OK", (dialog, which) -> {
                String name = cleanName(input.getText().toString()).toUpperCase(Locale.ROOT);
                if (name.isEmpty()) {
                    return;
                }
                // Zwei gleich benannte Teams wuerden in der Historie zu einer
                // einzigen Paarung "X vs X" verschmelzen, in der alle Siege
                // demselben Team zugerechnet werden.
                String other = (team == 1) ? session.team2Name : session.team1Name;
                if (name.equals(other)) {
                    Toast.makeText(this, "Beide Teams hätten denselben Namen.",
                        Toast.LENGTH_SHORT).show();
                    return;
                }
                if (team == 1) {
                    session.team1Name = name;
                } else {
                    session.team2Name = name;
                }
                saveAll();
                rebuildTabs();
                updateUI();
            })
            .setNegativeButton("Abbrechen", null)
            .show();
    }

    private void updateUI() {
        GameSession session = cur();
        tvTeam1Name.setText(session.team1Name);
        tvTeam2Name.setText(session.team2Name);
        tvScore1.setText(String.valueOf(session.score1));
        tvScore2.setText(String.valueOf(session.score2));
        rebuildMoveLog(moveLog1, session.moves1);
        rebuildMoveLog(moveLog2, session.moves2);
        updateCard(1, cardTeam1, tvStatus1, tvScore1, progressBar1, session.score1);
        updateCard(2, cardTeam2, tvStatus2, tvScore2, progressBar2, session.score2);
    }

    private void rebuildMoveLog(LinearLayout container, List<String> moves) {
        container.removeAllViews();
        int count = Math.min(moves.size(), MOVES_SHOW);
        for (int i = 0; i < count; i++) {
            String move = moves.get(i);
            TextView tv = new TextView(this);
            tv.setText(move);
            tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            tv.setTextSize(18f);
            tv.setAlpha(1f);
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
        card.setAlpha(1f);

        if (score >= MAX_SCORE) {
            statusTv.setText("GEWONNEN");
            statusTv.setTextColor(Color.parseColor("#FFD700"));
            scoreTv.setTextColor(Color.parseColor("#FFD700"));
            bar.setBackground(ContextCompat.getDrawable(this, R.drawable.progress_fill_gold));
            card.setBackground(ContextCompat.getDrawable(this, R.drawable.card_hot_gold));
        } else if (score >= 13) {
            statusTv.setText("GESPANNT");
            statusTv.setTextColor(Color.parseColor("#FF6B35"));
            scoreTv.setTextColor(Color.parseColor("#FF6B35"));
            bar.setBackground(ContextCompat.getDrawable(this, R.drawable.progress_fill_orange));
            card.setBackground(ContextCompat.getDrawable(this, R.drawable.card_hot_orange));
            ObjectAnimator pulse = ObjectAnimator.ofFloat(card, "alpha", 1f, 0.6f);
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
            bar.setBackground(ContextCompat.getDrawable(this, score >= 10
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
            int target = (int) (width * (score / (float) MAX_SCORE));
            ValueAnimator animator = ValueAnimator.ofInt(lp.width, target);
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
            if (cardTeam1 != null) {
                cardTeam1.setAlpha(1f);
            }
        } else {
            pulseAnim2 = null;
            if (cardTeam2 != null) {
                cardTeam2.setAlpha(1f);
            }
        }
    }

    private void saveAll() {
        if (prefs == null) {
            return;
        }
        Gson gson = new Gson();
        prefs.edit()
            .putString("sessions_v2", gson.toJson(sessions))
            .putString("sessIdx", String.valueOf(currentIdx))
            .putString("history", gson.toJson(history))
            .apply();
    }

    /**
     * Laedt Spielstaende und Historie. Alles ist in try/catch gekapselt und
     * wird anschliessend bereinigt.
     *
     * Grund: Gson erzeugt Objekte ohne Konstruktor. Ein beschaedigter oder
     * aelterer Datensatz konnte fruher zu einer NullPointerException beim
     * ersten Punkte-Tippen fuehren, und ein defektes JSON haette die App
     * direkt beim Start abstuerzen lassen - beides ohne Chance auf Erholung,
     * weil die Daten ja gespeichert bleiben.
     */
    private void loadAll() {
        Gson gson = new Gson();

        List<GameSession> loadedSessions = null;
        try {
            String sessionsJson = prefs.getString("sessions_v2", prefs.getString("sessions", null));
            if (sessionsJson != null) {
                loadedSessions = gson.fromJson(sessionsJson, new TypeToken<List<GameSession>>() {}.getType());
            }
        } catch (Exception ignored) {
        }

        sessions = new ArrayList<>();
        if (loadedSessions != null) {
            for (GameSession session : loadedSessions) {
                if (session == null) {
                    continue;
                }
                session.sanitize(MAX_SCORE);
                sessions.add(session);
            }
        }

        try {
            currentIdx = Integer.parseInt(prefs.getString("sessIdx", "0"));
        } catch (Exception e) {
            currentIdx = 0;
        }
        if (currentIdx < 0 || currentIdx >= sessions.size()) {
            currentIdx = 0;
        }

        List<HistoryEntry> loadedHistory = null;
        try {
            String historyJson = prefs.getString("history", null);
            if (historyJson != null) {
                loadedHistory = gson.fromJson(historyJson, new TypeToken<List<HistoryEntry>>() {}.getType());
            }
        } catch (Exception ignored) {
        }

        history = new ArrayList<>();
        if (loadedHistory != null) {
            for (HistoryEntry entry : loadedHistory) {
                if (entry == null || !entry.isValid()) {
                    continue;
                }
                entry.sanitize();
                history.add(entry);
            }
        }
    }

    private android.widget.EditText editText(String prefill) {
        android.widget.EditText editText = new android.widget.EditText(this);
        editText.setText(prefill);
        editText.setSelectAllOnFocus(true);
        editText.setSingleLine(true);
        editText.setTextColor(Color.WHITE);
        int padding = dp(16);
        editText.setPadding(padding, padding / 2, padding, padding / 2);
        return editText;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private void clearUndoStack() {
        undoStack.clear();
        updateUndoButton();
    }

    private static class UndoState {
        final int score1;
        final int score2;
        final List<String> moves1;
        final List<String> moves2;
        final boolean winAnnounced;

        UndoState(int score1, int score2, List<String> moves1, List<String> moves2, boolean winAnnounced) {
            this.score1 = score1;
            this.score2 = score2;
            this.moves1 = moves1;
            this.moves2 = moves2;
            this.winAnnounced = winAnnounced;
        }
    }
}
