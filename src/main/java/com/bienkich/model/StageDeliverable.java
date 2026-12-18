package com.bienkich.model;

import com.bienkich.util.JsonCodec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tracks all versions (v1, v2, Host Edits), active selection, approval lock, and stale state
 * for one department's output in a pipeline stage (key = stageKey + ":" + agentId).
 */
public class StageDeliverable {
    private String key;
    private String stageKey;
    private String stageLabel;
    private String agentId;
    private String agentName;
    private String color;
    private int activeVersion;
    private boolean approved;
    private boolean stale;
    private List<DeliverableVersion> versions = new ArrayList<>();

    public StageDeliverable() {
    }

    public static String makeKey(String stageKey, String agentId) {
        return stageKey + ":" + agentId;
    }

    public DeliverableVersion addVersion(String source, String labelSuffix, String authorName, String content, String createdAt) {
        int nextVer = versions.size() + 1;
        String label = "v" + nextVer + (labelSuffix == null || labelSuffix.isBlank() ? "" : " — " + labelSuffix);
        DeliverableVersion v = new DeliverableVersion(nextVer, label, source, authorName, content, createdAt);
        versions.add(v);
        this.activeVersion = nextVer;
        this.stale = false;
        return v;
    }

    public DeliverableVersion getActiveVersionObj() {
        for (DeliverableVersion v : versions) {
            if (v.getVersion() == activeVersion) {
                return v;
            }
        }
        return versions.isEmpty() ? null : versions.get(versions.size() - 1);
    }

    public String getActiveContent() {
        DeliverableVersion v = getActiveVersionObj();
        return v == null ? "" : v.getContent();
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("key", key);
        map.put("stageKey", stageKey);
        map.put("stageLabel", stageLabel == null ? "" : stageLabel);
        map.put("agentId", agentId);
        map.put("agentName", agentName == null ? "" : agentName);
        map.put("color", color == null ? "#64748B" : color);
        map.put("activeVersion", activeVersion);
        map.put("approved", approved);
        map.put("stale", stale);
        List<Map<String, Object>> verList = new ArrayList<>();
        for (DeliverableVersion v : versions) {
            verList.add(v.toMap());
        }
        map.put("versions", verList);
        return map;
    }

    public static StageDeliverable fromMap(Map<String, Object> map) {
        StageDeliverable d = new StageDeliverable();
        d.key = JsonCodec.asString(map.get("key"), "");
        d.stageKey = JsonCodec.asString(map.get("stageKey"), "");
        d.stageLabel = JsonCodec.asString(map.get("stageLabel"), "");
        d.agentId = JsonCodec.asString(map.get("agentId"), "");
        d.agentName = JsonCodec.asString(map.get("agentName"), "");
        d.color = JsonCodec.asString(map.get("color"), "#64748B");
        d.activeVersion = JsonCodec.asInt(map.get("activeVersion"), 1);
        d.approved = JsonCodec.asBoolean(map.get("approved"), false);
        d.stale = JsonCodec.asBoolean(map.get("stale"), false);
        d.versions = new ArrayList<>();
        for (Object item : JsonCodec.asList(map.get("versions"))) {
            d.versions.add(DeliverableVersion.fromMap(JsonCodec.asMap(item)));
        }
        return d;
    }

    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }

    public String getStageKey() { return stageKey; }
    public void setStageKey(String stageKey) { this.stageKey = stageKey; }

    public String getStageLabel() { return stageLabel; }
    public void setStageLabel(String stageLabel) { this.stageLabel = stageLabel; }

    public String getAgentId() { return agentId; }
    public void setAgentId(String agentId) { this.agentId = agentId; }

    public String getAgentName() { return agentName; }
    public void setAgentName(String agentName) { this.agentName = agentName; }

    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }

    public int getActiveVersion() { return activeVersion; }
    public void setActiveVersion(int activeVersion) { this.activeVersion = activeVersion; }

    public boolean isApproved() { return approved; }
    public void setApproved(boolean approved) { this.approved = approved; }

    public boolean isStale() { return stale; }
    public void setStale(boolean stale) { this.stale = stale; }

    public List<DeliverableVersion> getVersions() { return versions; }
    public void setVersions(List<DeliverableVersion> versions) { this.versions = versions; }
}
