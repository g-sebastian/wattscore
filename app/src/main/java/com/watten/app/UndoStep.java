package com.watten.app;

/**
 * Ein einzelner Schritt, der rueckgaengig gemacht werden kann.
 *
 * Wird zusammen mit der GameSession per Gson gespeichert. Die Feldnamen
 * muessen deshalb stabil bleiben (siehe proguard-rules.pro).
 */
public class UndoStep {
    public int team;                    // 1 oder 2
    public int delta;                   // tatsaechlich gutgeschriebene Punkte
    public boolean winAnnouncedBefore;  // Wert von winAnnounced vor dem Schritt

    public UndoStep(int team, int delta, boolean winAnnouncedBefore) {
        this.team = team;
        this.delta = delta;
        this.winAnnouncedBefore = winAnnouncedBefore;
    }
}
