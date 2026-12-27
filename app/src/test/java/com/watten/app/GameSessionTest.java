package com.watten.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;

import org.junit.Test;

import java.util.Arrays;

public class GameSessionTest {

    private static final int MAX = 15;

    private GameSession session() {
        return new GameSession("id", "Spiel 1", "TEAM 1", "TEAM 2");
    }

    @Test
    public void undoRevertsMovesInReverseOrderAcrossTeams() {
        GameSession s = session();
        s.addPoints(1, 3, MAX);
        s.addPoints(2, 2, MAX);
        s.addPoints(1, -2, MAX);
        assertEquals(1, s.score1);
        assertEquals(Arrays.asList("-2", "+3"), s.moves1);

        assertTrue(s.undo());
        assertEquals(3, s.score1);
        assertEquals(2, s.score2);
        assertTrue(s.undo());
        assertEquals(0, s.score2);
        assertTrue(s.moves2.isEmpty());
        assertTrue(s.undo());
        assertEquals(0, s.score1);
        assertTrue(s.moves1.isEmpty());

        assertFalse(s.canUndo());
        assertFalse(s.undo());
    }

    @Test
    public void scoreMayExceedTargetAndUndoRestoresIt() {
        GameSession s = session();
        s.addPoints(1, 5, MAX);
        s.addPoints(1, 5, MAX);
        s.addPoints(1, 3, MAX);
        assertEquals(4, s.addPoints(1, 4, MAX));
        assertEquals(17, s.score1);
        s.undo();
        assertEquals(13, s.score1);
    }

    @Test
    public void noTeamCanScoreAfterTheGameIsOver() {
        GameSession s = session();
        for (int i = 0; i < 3; i++) {
            s.addPoints(1, 5, MAX);
        }
        assertEquals(0, s.addPoints(2, 5, MAX));
        assertEquals(0, s.addPoints(1, 2, MAX));
        assertEquals(-2, s.addPoints(1, -2, MAX));
        assertEquals(5, s.addPoints(2, 5, MAX));
    }

    @Test
    public void penaltyIsLimitedToZeroAndUndoneExactly() {
        GameSession s = session();
        s.score2 = 1;
        assertEquals(-1, s.addPoints(2, -2, MAX));
        s.undo();
        assertEquals(1, s.score2);
    }

    @Test
    public void nextUndoNamesTheStepThatUndoTakesBack() {
        GameSession s = session();
        assertNull(s.nextUndo());
        s.addPoints(1, 5, MAX);
        s.addPoints(2, 1, MAX);
        s.addPoints(2, -2, MAX);
        assertEquals(2, s.nextUndo().team);
        assertEquals(-1, s.nextUndo().delta);
        assertEquals(0, s.score2); // nur nachgesehen, nichts geaendert
        s.undo();
        assertEquals(1, s.nextUndo().delta);
        s.undo();
        assertEquals(1, s.nextUndo().team);
    }

    @Test
    public void copyRestoresGameAfterReset() {
        GameSession s = session();
        s.addPoints(1, 5, MAX);
        GameSession before = s.copy();
        s.resetScores();
        s.restoreScores(before);
        assertEquals(5, s.score1);
        assertTrue(s.undo());
        assertEquals(0, s.score1);
        assertEquals(5, before.score1);
    }

    @Test
    public void moveWithoutEffectCreatesNoUndoStep() {
        GameSession s = session();
        assertEquals(0, s.addPoints(1, -2, MAX));
        assertFalse(s.canUndo());
        assertTrue(s.moves1.isEmpty());
    }

    @Test
    public void undoAfterWinAllowsWinToBeAnnouncedAgain() {
        GameSession s = session();
        for (int i = 0; i < 3; i++) {
            s.addPoints(2, 5, MAX);
        }
        s.winAnnounced = true;
        s.undo();
        assertEquals(10, s.score2);
        assertFalse(s.winAnnounced);
    }

    @Test
    public void undoOfLosersMoveKeepsWinAnnounced() {
        GameSession s = session();
        for (int i = 0; i < 3; i++) {
            s.addPoints(1, 5, MAX);
        }
        s.score2 = 4;
        s.winAnnounced = true;
        s.addPoints(2, -2, MAX);
        s.undo();
        assertTrue(s.winAnnounced);
    }

    @Test
    public void undoSurvivesSavingAndLoading() {
        GameSession s = session();
        s.addPoints(1, 3, MAX);
        s.addPoints(2, 4, MAX);

        Gson gson = new Gson();
        GameSession loaded = gson.fromJson(gson.toJson(s), GameSession.class);
        loaded.sanitize();

        assertTrue(loaded.undo());
        assertEquals(3, loaded.score1);
        assertEquals(0, loaded.score2);
        assertTrue(loaded.undo());
        assertEquals(0, loaded.score1);
    }

    @Test
    public void dataFromOlderVersionStillLoads() {
        String json = "{\"id\":\"a\",\"label\":\"Spiel 1\",\"team1Name\":\"A\",\"team2Name\":\"B\","
            + "\"score1\":7,\"score2\":2,\"moves1\":[\"+5\",\"+2\"],\"moves2\":[\"+2\"],\"active\":true}";
        GameSession loaded = new Gson().fromJson(json, GameSession.class);
        loaded.sanitize();

        assertEquals(7, loaded.score1);
        assertFalse(loaded.canUndo());
        loaded.addPoints(1, 2, MAX);
        assertTrue(loaded.undo());
        assertEquals(7, loaded.score1);
        assertEquals(Arrays.asList("+5", "+2"), loaded.moves1);
    }

    @Test
    public void resetClearsScoresAndUndo() {
        GameSession s = session();
        s.addPoints(1, 3, MAX);
        s.resetScores();
        assertEquals(0, s.score1);
        assertTrue(s.moves1.isEmpty());
        assertFalse(s.canUndo());
    }

    @Test
    public void undoHistoryIsLimited() {
        GameSession s = session();
        for (int i = 0; i < 40; i++) {
            s.addPoints(1, 2, MAX);
            s.addPoints(1, -2, MAX);
        }
        assertEquals(GameSession.UNDO_LIMIT, s.undoSteps.size());
    }

    /** Ziel 11 gewonnen, danach auf 15 erhoeht: der neue Sieg muss gemeldet werden. */
    @Test
    public void winIsAnnouncedAgainAfterTargetWasRaised() {
        GameSession s = session();
        s.addPoints(1, 5, 11);
        s.addPoints(1, 5, 11);
        s.addPoints(1, 2, 11);
        s.winAnnounced = true;
        s.addPoints(1, -2, 11);
        s.undo();
        s.addPoints(1, 4, MAX);
        assertEquals(16, s.score1);
        assertFalse(s.winAnnounced);
    }
}
