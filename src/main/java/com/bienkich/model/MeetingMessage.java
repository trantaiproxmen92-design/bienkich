package com.bienkich.model;

import com.bienkich.util.JsonCodec;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Represents a single utterance/handoff/critique/revision in an AI meeting room.
 */
public class MeetingMessage {
    private String id;
    private String senderType;    // USER, AGENT, SYSTEM
    private String agentId;
    private String senderName;
    private String senderSubtitle;
    private String color;
    private String badgeText;
    private String stageKey;
    private String stageLabel;
    private String deliverableKey; // stageKey:agentId when this message represents a stage deliverable
    private String messageRoleTag; // DRAFT, CRITIQUE, ARBITRATION, REVISION, HOST_EDIT, DISCUSSION, BRIEF
    private int versionNumber;     // >0 if associated with a deliverable version
    private String targetAgentId;
    private String content;
    private String createdAt;
    private String providerUsed;
    private long durationMs;
    private int estimatedInputTokens;
    private int estimatedOutputTokens;

    public MeetingMessage() {
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("senderType", senderType);
        map.put("agentId", agentId == null ? "" : agentId);
        map.put("senderName", senderName);
        map.put("senderSubtitle", senderSubtitle == null ? "" : senderSubtitle);
        map.put("color", color == null ? "#64748B" : color);
        map.put("badgeText", badgeText == null ? "" : badgeText);
        map.put("stageKey", stageKey == null ? "" : stageKey);
        map.put("stageLabel", stageLabel == null ? "" : stageLabel);
        map.put("deliverableKey", deliverableKey == null ? "" : deliverableKey);
        map.put("messageRoleTag", messageRoleTag == null ? "" : messageRoleTag);
        map.put("versionNumber", versionNumber);
        map.put("targetAgentId", targetAgentId == null ? "" : targetAgentId);
        map.put("content", content == null ? "" : content);
        map.put("createdAt", createdAt == null ? "" : createdAt);
        map.put("providerUsed", providerUsed == null ? "" : providerUsed);
        map.put("durationMs", durationMs);
        map.put("estimatedInputTokens", estimatedInputTokens);
        map.put("estimatedOutputTokens", estimatedOutputTokens);
        return map;
    }

    public static MeetingMessage fromMap(Map<String, Object> map) {
        MeetingMessage m = new MeetingMessage();
        m.id = JsonCodec.asString(map.get("id"), "");
        m.senderType = JsonCodec.asString(map.get("senderType"), "SYSTEM");
        m.agentId = JsonCodec.asString(map.get("agentId"), "");
        m.senderName = JsonCodec.asString(map.get("senderName"), "");
        m.senderSubtitle = JsonCodec.asString(map.get("senderSubtitle"), "");
        m.color = JsonCodec.asString(map.get("color"), "#64748B");
        m.badgeText = JsonCodec.asString(map.get("badgeText"), "");
        m.stageKey = JsonCodec.asString(map.get("stageKey"), "");
        m.stageLabel = JsonCodec.asString(map.get("stageLabel"), "");
        m.deliverableKey = JsonCodec.asString(map.get("deliverableKey"), "");
        m.messageRoleTag = JsonCodec.asString(map.get("messageRoleTag"), "");
        m.versionNumber = JsonCodec.asInt(map.get("versionNumber"), 0);
        m.targetAgentId = JsonCodec.asString(map.get("targetAgentId"), "");
        m.content = JsonCodec.asString(map.get("content"), "");
        m.createdAt = JsonCodec.asString(map.get("createdAt"), "");
        m.providerUsed = JsonCodec.asString(map.get("providerUsed"), "");
        m.durationMs = JsonCodec.asLong(map.get("durationMs"), 0L);
        m.estimatedInputTokens = JsonCodec.asInt(map.get("estimatedInputTokens"), 0);
        m.estimatedOutputTokens = JsonCodec.asInt(map.get("estimatedOutputTokens"), 0);
        return m;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getSenderType() { return senderType; }
    public void setSenderType(String senderType) { this.senderType = senderType; }

    public String getAgentId() { return agentId; }
    public void setAgentId(String agentId) { this.agentId = agentId; }

    public String getSenderName() { return senderName; }
    public void setSenderName(String senderName) { this.senderName = senderName; }

    public String getSenderSubtitle() { return senderSubtitle; }
    public void setSenderSubtitle(String senderSubtitle) { this.senderSubtitle = senderSubtitle; }

    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }

    public String getBadgeText() { return badgeText; }
    public void setBadgeText(String badgeText) { this.badgeText = badgeText; }

    public String getStageKey() { return stageKey; }
    public void setStageKey(String stageKey) { this.stageKey = stageKey; }

    public String getStageLabel() { return stageLabel; }
    public void setStageLabel(String stageLabel) { this.stageLabel = stageLabel; }

    public String getDeliverableKey() { return deliverableKey; }
    public void setDeliverableKey(String deliverableKey) { this.deliverableKey = deliverableKey; }

    public String getMessageRoleTag() { return messageRoleTag; }
    public void setMessageRoleTag(String messageRoleTag) { this.messageRoleTag = messageRoleTag; }

    public int getVersionNumber() { return versionNumber; }
    public void setVersionNumber(int versionNumber) { this.versionNumber = versionNumber; }

    public String getTargetAgentId() { return targetAgentId; }
    public void setTargetAgentId(String targetAgentId) { this.targetAgentId = targetAgentId; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }

    public String getProviderUsed() { return providerUsed; }
    public void setProviderUsed(String providerUsed) { this.providerUsed = providerUsed; }

    public long getDurationMs() { return durationMs; }
    public void setDurationMs(long durationMs) { this.durationMs = durationMs; }

    public int getEstimatedInputTokens() { return estimatedInputTokens; }
    public void setEstimatedInputTokens(int estimatedInputTokens) { this.estimatedInputTokens = estimatedInputTokens; }

    public int getEstimatedOutputTokens() { return estimatedOutputTokens; }
    public void setEstimatedOutputTokens(int estimatedOutputTokens) { this.estimatedOutputTokens = estimatedOutputTokens; }
}
