package com.bienkich.model;

import com.bienkich.util.JsonCodec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tracks the 4-Phase Silent One-Click Production pipeline state:
 * Phase 1: MEETING (7 AI silent meeting)
 * Phase 2: IMAGES  (16:9 Gemini Image / Nano Banana or SVG fallback)
 * Phase 3: VIDEOS  (Veo Image-to-Video / Muse Token / FFmpeg Ken Burns Animatic fallback)
 * Phase 4: STITCHING (FFmpeg Final-Cut.mp4 assembly)
 */
public class OneClickState {
    private boolean active = false;
    private String phase = "IDLE"; // IDLE, MEETING, IMAGES, VIDEOS, STITCHING, DONE, ERROR
    private String videoScope = "TOP_2"; // ALL_SHOTS, TOP_2, IMAGES_ONLY
    private String videoEngine = "AUTO"; // AUTO, VEO, MUSE, ANIMATIC
    private String currentStepText = "";
    private int completedUnits = 0;
    private int totalUnits = 0;
    private int progressPercent = 0;
    private boolean silentViewMode = false;
    private String summaryNotes = "";
    private List<String> warnings = new ArrayList<>();
    private String startedAt = "";
    private String finishedAt = "";

    public OneClickState() {
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("active", active);
        m.put("phase", phase == null ? "IDLE" : phase);
        m.put("videoScope", videoScope == null ? "TOP_2" : videoScope);
        m.put("videoEngine", videoEngine == null ? "AUTO" : videoEngine);
        m.put("currentStepText", currentStepText == null ? "" : currentStepText);
        m.put("completedUnits", completedUnits);
        m.put("totalUnits", totalUnits);
        m.put("progressPercent", progressPercent);
        m.put("silentViewMode", silentViewMode);
        m.put("summaryNotes", summaryNotes == null ? "" : summaryNotes);
        m.put("warnings", new ArrayList<>(warnings));
        m.put("startedAt", startedAt == null ? "" : startedAt);
        m.put("finishedAt", finishedAt == null ? "" : finishedAt);
        return m;
    }

    public static OneClickState fromMap(Map<String, Object> map) {
        OneClickState s = new OneClickState();
        if (map == null || map.isEmpty()) return s;
        s.active = JsonCodec.asBoolean(map.get("active"), false);
        s.phase = JsonCodec.asString(map.get("phase"), "IDLE");
        s.videoScope = JsonCodec.asString(map.get("videoScope"), "TOP_2");
        s.videoEngine = JsonCodec.asString(map.get("videoEngine"), "AUTO");
        s.currentStepText = JsonCodec.asString(map.get("currentStepText"), "");
        s.completedUnits = JsonCodec.asInt(map.get("completedUnits"), 0);
        s.totalUnits = JsonCodec.asInt(map.get("totalUnits"), 0);
        s.progressPercent = JsonCodec.asInt(map.get("progressPercent"), 0);
        s.silentViewMode = JsonCodec.asBoolean(map.get("silentViewMode"), false);
        s.summaryNotes = JsonCodec.asString(map.get("summaryNotes"), "");
        s.warnings = JsonCodec.asStringList(map.get("warnings"));
        s.startedAt = JsonCodec.asString(map.get("startedAt"), "");
        s.finishedAt = JsonCodec.asString(map.get("finishedAt"), "");
        return s;
    }

    public void addWarning(String warning) {
        if (warning != null && !warning.isBlank() && !warnings.contains(warning)) {
            warnings.add(warning);
        }
    }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public String getPhase() { return phase; }
    public void setPhase(String phase) { this.phase = phase; }

    public String getVideoScope() { return videoScope; }
    public void setVideoScope(String videoScope) { this.videoScope = videoScope; }

    public String getVideoEngine() { return videoEngine; }
    public void setVideoEngine(String videoEngine) { this.videoEngine = videoEngine; }

    public String getCurrentStepText() { return currentStepText; }
    public void setCurrentStepText(String currentStepText) { this.currentStepText = currentStepText; }

    public int getCompletedUnits() { return completedUnits; }
    public void setCompletedUnits(int completedUnits) { this.completedUnits = completedUnits; }

    public int getTotalUnits() { return totalUnits; }
    public void setTotalUnits(int totalUnits) { this.totalUnits = totalUnits; }

    public int getProgressPercent() { return progressPercent; }
    public void setProgressPercent(int progressPercent) { this.progressPercent = Math.max(0, Math.min(100, progressPercent)); }

    public boolean isSilentViewMode() { return silentViewMode; }
    public void setSilentViewMode(boolean silentViewMode) { this.silentViewMode = silentViewMode; }

    public String getSummaryNotes() { return summaryNotes; }
    public void setSummaryNotes(String summaryNotes) { this.summaryNotes = summaryNotes; }

    public List<String> getWarnings() { return warnings; }
    public void setWarnings(List<String> warnings) { this.warnings = warnings != null ? warnings : new ArrayList<>(); }

    public String getStartedAt() { return startedAt; }
    public void setStartedAt(String startedAt) { this.startedAt = startedAt; }

    public String getFinishedAt() { return finishedAt; }
    public void setFinishedAt(String finishedAt) { this.finishedAt = finishedAt; }
}
