package com.watten.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.io.StringReader;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class HistoryLogicTest {

    private HistoryEntry entry(String date, String t1, int s1, int s2, String t2) {
        return new HistoryEntry(date, t1, t2, s1, s2, HistoryEntry.winnerOf(t1, s1, t2, s2), "Spiel 1");
    }

    private String json(String team1, String score1) {
        return "{\"date\":\"01.12.26  20:00\",\"team1Name\":\"" + team1
            + "\",\"team2Name\":\"B\",\"score1\":" + score1 + ",\"score2\":3}";
    }

    @Test
    public void damagedEntryDoesNotDestroyTheOthers() {
        JsonLists.Result<HistoryEntry> result = JsonLists.parse(
            "[" + json("A", "15") + "," + json("A", "\"\"") + ",null]", HistoryEntry.class);
        assertEquals(1, result.items.size());
        assertEquals(2, result.damaged);
        assertEquals(1, JsonLists.parse("[{kaputt", HistoryEntry.class).damaged);
        assertEquals(0, JsonLists.parse((String) null, HistoryEntry.class).damaged);
    }

    @Test
    public void statsCountBothTeamOrders() {
        MatchStats stats = MatchStats.of(List.of(
            entry("01.12.26  20:00", "A", 15, 0, "B"),
            entry("01.12.26  20:20", "B", 17, 4, "A"),
            entry("01.12.26  20:40", "A", 5, 5, "B"),
            entry("01.12.26  21:00", "A", 15, 5, "C")), "A", "B");
        assertEquals(3, stats.games);
        assertEquals("1 : 1", stats.wins());
        assertEquals(1, stats.draws);
        assertEquals(24, stats.pointsA);
        assertEquals(22, stats.pointsB);
        assertEquals(1, stats.schneiderA);
        assertEquals(0, stats.schneiderB);
        assertEquals(100, stats.percentA() + stats.percentB());
    }

    @Test
    public void schneiderNeedsAFinishedGame() {
        assertFalse(entry("", "A", 5, 0, "B").isSchneider());
        assertTrue(entry("", "A", 16, 0, "B").isSchneider());
        HistoryEntry shortGame = entry("", "A", 11, 0, "B");
        assertFalse(shortGame.isSchneider());
        shortGame.target = 11;
        assertTrue(shortGame.isSchneider());
    }

    @Test
    public void importSkipsBrokenAndImplausibleEntries() {
        HistoryImport result = HistoryImport.parse("{\"history\":["
            + json("A", "15") + "," + json("A", "7.5") + "," + json("A", "999") + "," + json(" ", "15") + "]}");
        assertEquals(1, result.valid.size());
        assertEquals(3, result.skipped);
        assertEquals("A", result.valid.get(0).winner);
        assertEquals(1, HistoryImport.parse("[" + json("A", "15.0") + "]").valid.size());
        for (String bad : new String[]{"", "hallo", "{}", "[", "42", "{\"history\":5}"}) {
            assertTrue(HistoryImport.parse(bad).valid.isEmpty());
        }
    }

    @Test
    public void importCleansNamesAndWinnerTheSameWay() {
        HistoryEntry e = entry("", "A|X ", 15, 3, "B");
        e.sanitize();
        assertEquals("AX", e.team1Name);
        assertEquals("AX", e.winner);
    }

    @Test
    public void importingTwiceAddsNothing() {
        HistoryImport file = HistoryImport.parse("[" + json("A", "15") + "," + json("A", "15") + "," + json("C", "15") + "]");
        List<HistoryEntry> history = new ArrayList<>(file.missingIn(new ArrayList<>()));
        assertEquals(3, history.size());
        assertTrue(file.missingIn(history).isEmpty());
        history.remove(0);
        assertEquals(1, file.missingIn(history).size());
    }

    @Test
    public void sizeLimitWorksWithoutLineBreaks() {
        String huge = "x".repeat(HistoryImport.MAX_CHARS + 1);
        assertThrows(IOException.class, () -> HistoryImport.read(new StringReader(huge)));
    }

    @Test
    public void nightBelongsToThePreviousDay() {
        LocalDate day = LocalDate.of(2026, 12, 5);
        assertEquals(day, entry("06.12.26  01:30", "A", 15, 3, "B").gameDay());
        assertEquals(day, entry("05.12.2026  19:00", "A", 15, 3, "B").gameDay());
        assertEquals("Heute", GameDay.label(day, day));
        assertEquals("Gestern", GameDay.label(day, day.plusDays(1)));
        assertEquals("Samstag, 05.12.2026", GameDay.label(day, day.plusDays(2)));
        assertEquals("Ohne Datum", GameDay.label(entry("", "A", 1, 2, "B").gameDay(), day));
    }

    @Test
    public void shareTextShowsLatestDayAndTotal() {
        String text = ShareText.forPairing(List.of(
            entry("05.12.26  21:00", "B", 15, 0, "A"),
            entry("05.12.26  20:00", "A", 17, 9, "B"),
            entry("01.12.26  20:00", "A", 15, 9, "B")), "A", "B", LocalDate.of(2026, 12, 5));
        assertEquals("Watten: A vs B\n\nHeute: 1 : 1\n• 17 : 9\n• 0 : 15 (Schneider)\n\nGesamt: 2 : 1 (3 Spiele)", text);
    }
}
