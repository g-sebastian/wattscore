package com.watten.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class HistoryEntryTest {

    private HistoryEntry entry(String date, String label) {
        return new HistoryEntry(date, "A", "B", 15, 3, "A", label);
    }

    private String sortedLabels(HistoryEntry... entries) {
        List<HistoryEntry> list = new ArrayList<>(List.of(entries));
        HistoryEntry.sortNewestFirst(list);
        StringBuilder labels = new StringBuilder();
        for (HistoryEntry entry : list) {
            labels.append(entry.sessionLabel);
        }
        return labels.toString();
    }

    @Test
    public void sortsByDateAndNotAlphabetically() {
        assertEquals("cab", sortedLabels(
            entry("31.12.25  23:59", "a"),
            entry("02.03.25  10:00", "b"),
            entry("01.01.26  00:10", "c")));
    }

    @Test
    public void sameMinuteKeepsOrder() {
        assertEquals("ab", sortedLabels(
            entry("01.01.26  12:00", "a"),
            entry("01.01.26  12:00", "b")));
    }

    @Test
    public void unreadableDatesGoLast() {
        assertEquals("cab", sortedLabels(
            entry("", "a"),
            entry(null, "b"),
            entry("01.01.26  12:00", "c")));
    }

    /** Aeltere App-Versionen haben das Jahr vierstellig gespeichert. */
    @Test
    public void fourDigitYearsFromOlderVersionsAreSortedCorrectly() {
        assertEquals("cab", sortedLabels(
            entry("23.03.2026  17:22", "a"),
            entry("22.03.2026  17:33", "b"),
            entry("24.03.26  19:29", "c")));
    }
}
