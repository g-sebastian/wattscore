package com.watten.app;

import java.util.List;

/** Siege, Punkte und Schneider einer Paarung, immer aus Sicht "A gegen B". */
public class MatchStats {
    public int games;
    public int winsA;
    public int winsB;
    public int draws;
    public int pointsA;
    public int pointsB;
    public int schneiderA;
    public int schneiderB;

    /** Beruecksichtigt nur Spiele, in denen genau diese beiden Teams spielten. */
    public static MatchStats of(List<HistoryEntry> entries, String nameA, String nameB) {
        String key = HistoryEntry.pairingKey(nameA, nameB);
        MatchStats stats = new MatchStats();
        for (HistoryEntry entry : entries) {
            if (!entry.pairingKey().equals(key)) {
                continue;
            }
            stats.games++;
            stats.pointsA += entry.scoreOf(nameA);
            stats.pointsB += entry.scoreOf(nameB);
            if (nameA.equals(entry.winner)) {
                stats.winsA++;
                stats.schneiderA += entry.isSchneider() ? 1 : 0;
            } else if (nameB.equals(entry.winner)) {
                stats.winsB++;
                stats.schneiderB += entry.isSchneider() ? 1 : 0;
            } else {
                stats.draws++;
            }
        }
        return stats;
    }

    public String wins() {
        return winsA + " : " + winsB;
    }

    public int percentA() {
        int decisive = winsA + winsB;
        return decisive == 0 ? 0 : Math.round(winsA * 100f / decisive);
    }

    public int percentB() {
        return winsA + winsB == 0 ? 0 : 100 - percentA();
    }
}
