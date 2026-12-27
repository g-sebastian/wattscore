package com.watten.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.gson.Gson;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowToast;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Bedient die echten Bildschirme und prueft, was danach gespeichert ist. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class ActivityRegressionTest {

    private static final String NEWER = "03.01.26  12:00";
    private static final String OLDER = "02.01.2026  12:00"; // altes Datumsformat

    private SharedPreferences prefs;
    private Storage storage;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        prefs = context.getSharedPreferences("WattenPrefs", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        storage = new Storage(context);
    }

    // ---------------------------------------------------------------- Spielbildschirm

    @Test
    public void deletingTabLeftOfActiveKeepsActiveGame() {
        MainActivity main = openMain().get();
        LinearLayout tabs = main.findViewById(R.id.tabStrip);
        tap(tabs.getChildAt(1)); // "+" legt Spiel 2 an
        tap(tabs.getChildAt(2)); // "+" legt Spiel 3 an
        tap(tabs.getChildAt(1));
        tap(main, R.id.btn4Team1);

        deleteFirstTab(tabs);
        assertEquals("Spiel 2", activeSession().label);
        tap(snackbarAction(main));
        assertEquals(3, storage.loadSessions().size());
        assertEquals("Spiel 1", storage.loadSessions().get(0).label);
        assertEquals("Spiel 2", activeSession().label);

        deleteFirstTab(tabs);
        tap(main, R.id.btn2Team1);
        assertEquals("Spiel 2", activeSession().label);
        assertEquals(6, activeSession().score1);
    }

    @Test
    public void doubleTapOnUndoRestoresDeletedTabOnce() {
        MainActivity main = openMain().get();
        LinearLayout tabs = main.findViewById(R.id.tabStrip);
        tap(tabs.getChildAt(1));
        deleteFirstTab(tabs);

        // Zweiter Tipp, waehrend die Leiste noch ausgeblendet wird
        View undo = snackbarAction(main);
        undo.performClick();
        undo.performClick();
        idle();
        assertEquals(2, storage.loadSessions().size());
    }

    @Test
    public void renameSurvivesAppSwitchWhileDialogIsOpen() {
        ActivityController<MainActivity> controller = openMain();
        controller.get().findViewById(R.id.cardTeam1).performLongClick();
        idle();
        AlertDialog dialog = dialog();
        ((EditText) find(dialog.getWindow().getDecorView(), v -> v instanceof EditText)).setText("Toni");
        switchAppAndReturn(controller);
        press(dialog, AlertDialog.BUTTON_POSITIVE);
        assertEquals("TONI", activeSession().team1Name);
    }

    @Test
    public void doubleTapOnFinishSavesOnce() {
        MainActivity main = openMain().get();
        tap(main, R.id.btn5Team1);
        View finish = main.findViewById(R.id.btnSaveGame);
        finish.performClick();
        finish.performClick();
        idle();
        confirmAllOpenDialogs();
        assertEquals(1, storage.loadHistory().size());
        assertEquals(5, storage.loadHistory().get(0).score1);
    }

    @Test
    public void winDialogSurvivesRecreation() {
        ActivityController<MainActivity> controller = openMain();
        winGame(controller.get());
        assertTrue(dialog().isShowing());

        ShadowDialog.reset();
        recreate(controller, MainActivity.class);
        assertNotNull("Gewinner-Dialog fehlt", dialog());
        press(dialog(), AlertDialog.BUTTON_POSITIVE);
        assertEquals(1, storage.loadHistory().size());
        assertEquals(0, activeSession().score1);
    }

    @Test
    public void saveCanBeUndone() {
        saveHistory(game(NEWER, "A", "B", 15, 3));
        saveWinAndUndo();
        assertEquals("A", storage.loadHistory().get(0).team1Name);
    }

    /** Aeltere Versionen liessen "|" in Teamnamen zu. */
    @Test
    public void saveCanBeUndoneWithPipeInOldTeamName() {
        prefs.edit().putString("sessions",
            "[{\"team1Name\":\"A|X\",\"team2Name\":\"B\",\"score1\":0,\"score2\":0}]").commit();
        saveHistory(game(NEWER, "A", "B", 15, 3));
        saveWinAndUndo();
    }

    @Test
    public void secondMainScreenDoesNotOverwriteNewerScores() {
        // Passiert z. B. nach "Oeffnen" im Play Store und spaeterem Start ueber das Icon.
        ActivityController<MainActivity> first = openMain();
        first.pause();
        ActivityController<MainActivity> second = openMain();
        tap(second.get(), R.id.btn5Team1);
        second.pause();
        first.resume();
        idle();
        first.pause();
        assertEquals(5, activeSession().score1);
    }

    @Test
    public void openingHistoryTwiceReusesTheScreen() {
        MainActivity main = openMain().get();
        tap(main, R.id.btnHistory);
        tap(main, R.id.btnHistory);
        // Robolectric startet nichts wirklich; das Flag verhindert die zweite Instanz.
        Intent intent;
        int started = 0;
        while ((intent = shadowOf(main).getNextStartedActivity()) != null) {
            started++;
            assertEquals(HistoryActivity.class.getName(), intent.getComponent().getClassName());
            assertNotEquals(0, intent.getFlags() & Intent.FLAG_ACTIVITY_SINGLE_TOP);
        }
        assertTrue(started > 0);
    }

    // ---------------------------------------------------------------- Rueckgaengig-Knopf

    @Test
    public void undoShowsChangeAndCanBeRestoredExactly() {
        MainActivity main = openMain().get();
        tap(main, R.id.btn5Team2);
        tap(main, R.id.btn3Team1);
        tap(main, R.id.btnMinus2Team1);
        String before = new Gson().toJson(activeSession());

        tap(main, R.id.btnUndo);
        assertEquals("TEAM 1: 1 → 3", snackbarText(main));
        assertEquals(3, activeSession().score1);
        View restore = snackbarAction(main);
        assertEquals("Wiederherstellen", ((TextView) restore).getText().toString());
        restore.performClick();
        restore.performClick();
        idle();
        assertEquals(before, new Gson().toJson(activeSession()));
        assertEquals("1", text(main, R.id.tvScore1));
    }

    @Test
    public void undoButtonDescribesNextStepWithoutChangingAnything() {
        prefs.edit().putString("sessions", "[{\"team1Name\":\"A\","
            + "\"team2Name\":\"DONAUDAMPFSCHIFFFAHRTSGESELLSCHAFT\"}]").commit();
        MainActivity main = openMain().get();
        View undo = main.findViewById(R.id.btnUndo);
        assertEquals("Letzte Eingabe rückgängig machen", undo.getContentDescription());

        tap(main, R.id.btn5Team2);
        tap(main, R.id.btn4Team2);
        // Gekuerzt wird der Name, nie der Punktestand.
        assertEquals("Rückgängig machen: DONAUDAMPFSCHIFFFAHRTSGESELLSCHAFT von 9 auf 5",
            undo.getContentDescription());
        longTap(undo);
        assertEquals("Rückgängig ändert DONAUDAMPFSCHI…: 9 → 5", ShadowToast.getTextOfLatestToast());
        assertEquals("9", text(main, R.id.tvScore2));
        assertEquals(9, activeSession().score2);

        // Die Vorschau laesst eine offene "Wiederherstellen"-Leiste stehen.
        tap(main, R.id.btnUndo);
        longTap(undo);
        assertEquals("DONAUDAMPFSCHI…: 9 → 5", snackbarText(main));
        tap(snackbarAction(main));
        assertEquals(9, activeSession().score2);

        tap(main, R.id.btnUndo);
        tap(main, R.id.btnUndo);
        assertFalse(undo.isEnabled());
        assertEquals("Letzte Eingabe rückgängig machen", undo.getContentDescription());
    }

    @Test
    public void undoDescriptionFollowsTabAndTeamName() {
        MainActivity main = openMain().get();
        LinearLayout tabs = main.findViewById(R.id.tabStrip);
        View undo = main.findViewById(R.id.btnUndo);
        tap(main, R.id.btn3Team1);
        tap(tabs.getChildAt(1));
        assertEquals("Letzte Eingabe rückgängig machen", undo.getContentDescription());
        tap(main, R.id.btn2Team2);
        assertEquals("Rückgängig machen: TEAM 2 von 2 auf 0", undo.getContentDescription());
        tap(tabs.getChildAt(0));
        assertEquals("Rückgängig machen: TEAM 1 von 3 auf 0", undo.getContentDescription());
        main.findViewById(R.id.cardTeam1).performLongClick();
        idle();
        ((EditText) find(dialog().getWindow().getDecorView(), v -> v instanceof EditText)).setText("Sebi");
        press(dialog(), AlertDialog.BUTTON_POSITIVE);
        assertEquals("Rückgängig machen: SEBI von 3 auf 0", undo.getContentDescription());
    }

    /** Eine ueberholte Leiste blendet noch aus: ihr Knopf darf nichts mehr tun. */
    @Test
    public void outdatedRestoreDoesNothing() {
        MainActivity main = openMain().get();
        LinearLayout tabs = main.findViewById(R.id.tabStrip);
        tap(tabs.getChildAt(1));
        tap(tabs.getChildAt(0));
        tap(main, R.id.btn5Team1);
        tap(main, R.id.btn3Team1);
        tap(main, R.id.btn2Team1);

        // Nochmals Rueckgaengig
        tap(main, R.id.btnUndo);
        View first = snackbarAction(main);
        main.findViewById(R.id.btnUndo).performClick();
        first.performClick();
        assertEquals(5, activeSession().score1);
        idle();
        tap(snackbarAction(main));
        assertEquals(8, activeSession().score1);

        // Neue Punkte
        tap(main, R.id.btnUndo);
        View second = snackbarAction(main);
        main.findViewById(R.id.btn4Team2).performClick();
        second.performClick();
        idle();
        assertEquals(5, activeSession().score1);
        assertEquals(4, activeSession().score2);

        // Tabwechsel
        tap(main, R.id.btnUndo);
        View third = snackbarAction(main);
        tabs.getChildAt(1).performClick();
        third.performClick();
        idle();
        assertEquals(0, activeSession().score2);
        assertEquals(0, storage.loadSessions().get(0).score2);

        // Zuruecksetzen: dessen eigene Leiste ist jetzt die gueltige
        tap(tabs.getChildAt(0));
        tap(main, R.id.btn4Team2);
        tap(main, R.id.btnUndo);
        View fourth = snackbarAction(main);
        tap(main, R.id.btnMenu);
        dialog().getListView().performItemClick(null, 1, 1);
        fourth.performClick();
        assertEquals(0, activeSession().score1);
        assertEquals(0, activeSession().score2);
        idle();
        tap(snackbarAction(main));
        assertEquals(5, activeSession().score1);
    }

    @Test
    public void undoFromWinDialogCanBeRestored() {
        MainActivity main = openMain().get();
        winGame(main);
        press(dialog(), AlertDialog.BUTTON_NEUTRAL);
        assertEquals("TEAM 1: 17 → 14", snackbarText(main));
        assertEquals(14, activeSession().score1);

        // Der Sieg ist wieder da und noch nicht gespeichert, also fragt die App erneut.
        tap(snackbarAction(main));
        assertEquals(17, activeSession().score1);
        assertTrue(dialog().isShowing());
        press(dialog(), AlertDialog.BUTTON_NEGATIVE);

        // Schon geschlossener Gewinn-Dialog: Wiederherstellen fragt nicht nochmal.
        tap(main, R.id.btnUndo);
        tap(snackbarAction(main));
        assertEquals(17, activeSession().score1);
        assertTrue(activeSession().winAnnounced);
        assertFalse(dialog().isShowing());
    }

    // ---------------------------------------------------------------- Historie

    @Test
    public void corruptEntryKeepsTheOthersAndCreatesBackup() {
        String raw = "[" + new Gson().toJson(game(OLDER, "A", "B", 17, 3))
            + ",{\"team1Name\":\"A\",\"team2Name\":\"B\",\"score1\":\"\",\"score2\":3}]";
        prefs.edit().putString("history", raw).commit();
        MainActivity main = openMain().get();
        winGame(main);
        press(dialog(), AlertDialog.BUTTON_POSITIVE);

        assertEquals(2, storage.loadHistory().size());
        assertEquals(17, storage.loadHistory().get(1).score1);
        assertEquals(raw, prefs.getString("history_backup", null));
    }

    @Test
    public void laterDamageKeepsTheFirstBackup() {
        String first = "[{\"team1Name\":\"ERSTER\",\"team2Name\":\"B\",\"score1\":\"\"}]";
        prefs.edit().putString("history", first).commit();
        storage.loadHistory();
        prefs.edit().putString("history", "[{kaputt").commit();
        storage.loadHistory();
        boolean kept = false;
        for (Object value : prefs.getAll().values()) {
            kept |= String.valueOf(value).contains("ERSTER");
        }
        assertTrue("Erste Sicherung wurde ueberschrieben", kept);
    }

    @Test
    public void openPairingSurvivesRecreation() {
        saveHistory(game(NEWER, "A", "B", 15, 3), game(OLDER, "C", "D", 15, 4));
        ActivityController<HistoryActivity> controller = openHistory();
        tap(withText(controller.get(), "A vs B"));
        assertNotNull(withText(controller.get(), "Gruppe löschen"));

        HistoryActivity recreated = recreate(controller, HistoryActivity.class).get();
        assertNotNull(withText(recreated, "Gruppe löschen"));
        assertNotNull(withText(recreated, "A vs B"));
    }

    @Test
    public void entryCanBeDeletedAfterAppSwitchWhileDialogIsOpen() {
        saveHistory(game(NEWER, "A", "B", 15, 3), game(OLDER, "A", "B", 15, 4));
        ActivityController<HistoryActivity> controller = openHistory();
        tap(withText(controller.get(), "A vs B"));
        longTap(withText(controller.get(), "A  15 : 3  B"));
        AlertDialog dialog = dialog();
        switchAppAndReturn(controller);
        press(dialog, AlertDialog.BUTTON_POSITIVE);

        assertEquals(1, storage.loadHistory().size());
        assertEquals(4, storage.loadHistory().get(0).score2);
    }

    @Test
    public void clearedHistoryCanBeRestoredAfterDoubleTap() {
        saveHistory(game(NEWER, "A", "B", 15, 3), game(OLDER, "A", "B", 15, 4));
        HistoryActivity history = openHistory().get();
        View clear = withText(history, "Alles löschen");
        clear.performClick();
        clear.performClick();
        idle();
        confirmAllOpenDialogs();
        assertEquals(0, storage.loadHistory().size());

        tap(snackbarAction(history));
        assertEquals(2, storage.loadHistory().size());
    }

    // ---------------------------------------------------------------- Hilfen

    private ActivityController<MainActivity> openMain() {
        return Robolectric.buildActivity(MainActivity.class).setup();
    }

    private ActivityController<HistoryActivity> openHistory() {
        return Robolectric.buildActivity(HistoryActivity.class).setup();
    }

    private static <T extends Activity> ActivityController<T> recreate(
            ActivityController<T> controller, Class<T> type) {
        Bundle state = new Bundle();
        controller.pause().stop().saveInstanceState(state).destroy();
        return Robolectric.buildActivity(type).setup(state);
    }

    private static void switchAppAndReturn(ActivityController<?> controller) {
        controller.pause().stop();
        controller.restart().start().resume();
        idle();
    }

    private static HistoryEntry game(String date, String team1, String team2, int score1, int score2) {
        return new HistoryEntry(date, team1, team2, score1, score2,
            HistoryEntry.winnerOf(team1, score1, team2, score2), "Spiel 1");
    }

    private void saveHistory(HistoryEntry... entries) {
        storage.saveHistory(List.of(entries));
    }

    private GameSession activeSession() {
        return storage.loadSessions().get(storage.loadSessionIndex());
    }

    private static void winGame(MainActivity main) {
        tap(main, R.id.btn5Team1);
        tap(main, R.id.btn5Team1);
        tap(main, R.id.btn4Team1);
        tap(main, R.id.btn3Team1);
    }

    /** Erwartet genau ein Spiel in der Historie, das unveraendert bleiben muss. */
    private void saveWinAndUndo() {
        MainActivity main = openMain().get();
        winGame(main);
        press(dialog(), AlertDialog.BUTTON_POSITIVE);
        assertEquals(2, storage.loadHistory().size());
        assertEquals(17, storage.loadHistory().get(0).score1);
        assertEquals(0, activeSession().score1);

        tap(snackbarAction(main));
        assertEquals(17, activeSession().score1);
        assertEquals(1, storage.loadHistory().size());
        assertFalse("Gewinner-Dialog darf nicht sofort wiederkommen", dialog().isShowing());
        tap(main, R.id.btnUndo);
        assertEquals(14, activeSession().score1);
    }

    private static void deleteFirstTab(LinearLayout tabs) {
        longTap(tabs.getChildAt(0));
        dialog().getListView().performItemClick(null, 1, 1);
        idle();
        press(dialog(), AlertDialog.BUTTON_POSITIVE);
    }

    private static void confirmAllOpenDialogs() {
        for (Dialog dialog : new ArrayList<>(ShadowDialog.getShownDialogs())) {
            if (dialog.isShowing()) {
                press((AlertDialog) dialog, AlertDialog.BUTTON_POSITIVE);
            }
        }
    }

    private static AlertDialog dialog() {
        return (AlertDialog) ShadowDialog.getLatestDialog();
    }

    private static void press(AlertDialog dialog, int button) {
        tap(dialog.getButton(button));
    }

    private static void tap(Activity activity, int id) {
        tap(activity.findViewById(id));
    }

    private static void tap(View view) {
        clickable(view).performClick();
        idle();
    }

    private static void longTap(View view) {
        while (!view.isLongClickable()) {
            view = (View) view.getParent();
        }
        view.performLongClick();
        idle();
    }

    /** Text in einer Karte: der Tipp gilt der Karte. */
    private static View clickable(View view) {
        while (!view.isClickable()) {
            view = (View) view.getParent();
        }
        return view;
    }

    private static View snackbarAction(Activity activity) {
        View action = activity.findViewById(com.google.android.material.R.id.snackbar_action);
        assertNotNull("Keine Leiste zum Rueckgaengigmachen", action);
        return action;
    }

    private static String snackbarText(Activity activity) {
        return text(activity, com.google.android.material.R.id.snackbar_text);
    }

    private static String text(Activity activity, int id) {
        return ((TextView) activity.findViewById(id)).getText().toString();
    }

    private static View withText(Activity activity, String text) {
        return find(activity.getWindow().getDecorView(),
            v -> v instanceof TextView && text.contentEquals(((TextView) v).getText()));
    }

    private static View find(View view, Predicate<View> wanted) {
        if (wanted.test(view)) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = find(group.getChildAt(i), wanted);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }
}
