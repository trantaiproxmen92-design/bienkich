package com.bienkich.model;

import com.bienkich.util.JsonCodec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Film production AI meeting room entity with v2 capabilities:
 * - Two live meeting controls: autoDebateEnabled & pauseForApproval
 * - Full per-stage versioned deliverables with approval & STALE tracking
 * - Structured 16:9 Storyboard shots with EN image prompts & generated images
 * - Per-room LLM token & duration telemetry
 */
public class MeetingRoom {
    private String id;
    private String title;
    private String premise;
    private String targetDuration;
    private String targetAudience;
    private String productionScale;
    private String status; // IDLE, RUNNING, PAUSED, AWAITING_APPROVAL, COMPLETED
    private int nextStageIndex;
    private boolean autoDebateEnabled = true;
    private boolean pauseForApproval = false;
    private String executionMode = "AUTONOMOUS"; // AUTONOMOUS (default hands-free), AI_STUDIO_WEB, DEMO
    private String meetingDepth = "STANDARD_3_ACT"; // FAST, STANDARD_3_ACT, DEEP_DEBATE
    private String currentAct = "IDLE"; // IDLE, ACT_1_ROUNDTABLE, ACT_2_DELIVERABLES, ACT_3_GREENLIGHT, FINISHED
    private boolean roundtableDone = false;
    private String attachedReferenceText = "";
    private List<String> hostInterjections = new ArrayList<>();
    private Map<String, String> stageStatuses = new LinkedHashMap<>(); // PENDING, RUNNING, DONE, STALE, AWAITING_APPROVAL
    private Map<String, StageDeliverable> deliverables = new LinkedHashMap<>();
    private List<FlowIngredient> flowIngredients = new ArrayList<>();
    private List<StoryboardShot> storyboardShots = new ArrayList<>();
    private String finalVideoUrl = "";
    private OneClickState oneClickState = new OneClickState();
    private List<MeetingMessage> messages = new ArrayList<>();
    private int totalApiCalls;
    private int totalInputTokens;
    private int totalOutputTokens;
    private long totalDurationMs;
    private String createdAt;
    private String updatedAt;

    public MeetingRoom() {
    }

    public int countStaleStages() {
        int count = 0;
        for (String st : stageStatuses.values()) {
            if ("STALE".equals(st)) count++;
        }
        return count;
    }

    public Map<String, Object> usageStatsMap() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalApiCalls", totalApiCalls);
        stats.put("totalInputTokens", totalInputTokens);
        stats.put("totalOutputTokens", totalOutputTokens);
        stats.put("totalTokens", totalInputTokens + totalOutputTokens);
        stats.put("totalDurationMs", totalDurationMs);
        return stats;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("title", title);
        map.put("premise", premise == null ? "" : premise);
        map.put("targetDuration", targetDuration == null ? "" : targetDuration);
        map.put("targetAudience", targetAudience == null ? "" : targetAudience);
        map.put("productionScale", productionScale == null ? "" : productionScale);
        map.put("status", status == null ? "IDLE" : status);
        map.put("nextStageIndex", nextStageIndex);
        map.put("autoDebateEnabled", autoDebateEnabled);
        map.put("pauseForApproval", pauseForApproval);
        map.put("executionMode", executionMode == null ? "AUTONOMOUS" : executionMode);
        map.put("meetingDepth", meetingDepth == null ? "STANDARD_3_ACT" : meetingDepth);
        map.put("currentAct", currentAct == null ? "IDLE" : currentAct);
        map.put("roundtableDone", roundtableDone);
        map.put("attachedReferenceText", attachedReferenceText == null ? "" : attachedReferenceText);
        map.put("hostInterjections", hostInterjections);
        map.put("staleStageCount", countStaleStages());
        map.put("stageStatuses", stageStatuses);

        Map<String, Object> delMap = new LinkedHashMap<>();
        for (Map.Entry<String, StageDeliverable> e : deliverables.entrySet()) {
            delMap.put(e.getKey(), e.getValue().toMap());
        }
        map.put("deliverables", delMap);

        List<Map<String, Object>> ingList = new ArrayList<>();
        for (FlowIngredient ing : flowIngredients) {
            ingList.add(ing.toMap());
        }
        map.put("flowIngredients", ingList);

        List<Map<String, Object>> shotList = new ArrayList<>();
        for (StoryboardShot shot : storyboardShots) {
            shotList.add(shot.toMap());
        }
        map.put("storyboardShots", shotList);
        map.put("finalVideoUrl", finalVideoUrl == null ? "" : finalVideoUrl);
        map.put("oneClickState", (oneClickState == null ? new OneClickState() : oneClickState).toMap());

        List<Map<String, Object>> msgList = new ArrayList<>();
        for (MeetingMessage m : messages) {
            msgList.add(m.toMap());
        }
        map.put("messages", msgList);
        map.put("usageStats", usageStatsMap());
        map.put("createdAt", createdAt == null ? "" : createdAt);
        map.put("updatedAt", updatedAt == null ? "" : updatedAt);
        return map;
    }

    public Map<String, Object> toSummaryMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("title", title);
        map.put("premise", premise == null ? "" : premise);
        map.put("targetDuration", targetDuration == null ? "" : targetDuration);
        map.put("targetAudience", targetAudience == null ? "" : targetAudience);
        map.put("productionScale", productionScale == null ? "" : productionScale);
        map.put("status", status == null ? "IDLE" : status);
        map.put("nextStageIndex", nextStageIndex);
        map.put("autoDebateEnabled", autoDebateEnabled);
        map.put("pauseForApproval", pauseForApproval);
        map.put("executionMode", executionMode == null ? "AUTONOMOUS" : executionMode);
        map.put("meetingDepth", meetingDepth == null ? "STANDARD_3_ACT" : meetingDepth);
        map.put("currentAct", currentAct == null ? "IDLE" : currentAct);
        map.put("roundtableDone", roundtableDone);
        map.put("staleStageCount", countStaleStages());
        map.put("messageCount", messages.size());
        map.put("storyboardCount", storyboardShots.size());
        map.put("videoReadyCount", countReadyVideos());
        map.put("finalVideoUrl", finalVideoUrl == null ? "" : finalVideoUrl);
        map.put("oneClickState", (oneClickState == null ? new OneClickState() : oneClickState).toMap());
        map.put("stageStatuses", stageStatuses);
        map.put("usageStats", usageStatsMap());
        map.put("createdAt", createdAt == null ? "" : createdAt);
        map.put("updatedAt", updatedAt == null ? "" : updatedAt);
        return map;
    }

    public static MeetingRoom fromMap(Map<String, Object> map) {
        MeetingRoom r = new MeetingRoom();
        r.id = JsonCodec.asString(map.get("id"), "");
        r.title = JsonCodec.asString(map.get("title"), "");
        r.premise = JsonCodec.asString(map.get("premise"), "");
        r.targetDuration = JsonCodec.asString(map.get("targetDuration"), "");
        r.targetAudience = JsonCodec.asString(map.get("targetAudience"), "");
        r.productionScale = JsonCodec.asString(map.get("productionScale"), "");
        r.status = JsonCodec.asString(map.get("status"), "IDLE");
        r.nextStageIndex = JsonCodec.asInt(map.get("nextStageIndex"), 0);
        r.autoDebateEnabled = JsonCodec.asBoolean(map.get("autoDebateEnabled"), true);
        r.pauseForApproval = JsonCodec.asBoolean(map.get("pauseForApproval"), false);
        r.executionMode = JsonCodec.asString(map.get("executionMode"), "AUTONOMOUS");
        r.meetingDepth = JsonCodec.asString(map.get("meetingDepth"), "STANDARD_3_ACT");
        r.currentAct = JsonCodec.asString(map.get("currentAct"), "COMPLETED".equals(r.status) ? "FINISHED" : "IDLE");
        r.roundtableDone = JsonCodec.asBoolean(map.get("roundtableDone"), false);
        r.attachedReferenceText = JsonCodec.asString(map.get("attachedReferenceText"), "");
        r.hostInterjections = JsonCodec.asStringList(map.get("hostInterjections"));

        Map<String, Object> ss = JsonCodec.asMap(map.get("stageStatuses"));
        r.stageStatuses = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : ss.entrySet()) {
            r.stageStatuses.put(e.getKey(), JsonCodec.asString(e.getValue(), "PENDING"));
        }

        Map<String, Object> delMap = JsonCodec.asMap(map.get("deliverables"));
        r.deliverables = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : delMap.entrySet()) {
            r.deliverables.put(e.getKey(), StageDeliverable.fromMap(JsonCodec.asMap(e.getValue())));
        }

        r.flowIngredients = new ArrayList<>();
        for (Object item : JsonCodec.asList(map.get("flowIngredients"))) {
            r.flowIngredients.add(FlowIngredient.fromMap(JsonCodec.asMap(item)));
        }

        r.storyboardShots = new ArrayList<>();
        for (Object item : JsonCodec.asList(map.get("storyboardShots"))) {
            r.storyboardShots.add(StoryboardShot.fromMap(JsonCodec.asMap(item)));
        }
        r.finalVideoUrl = JsonCodec.asString(map.get("finalVideoUrl"), "");
        r.oneClickState = OneClickState.fromMap(JsonCodec.asMap(map.get("oneClickState")));

        r.messages = new ArrayList<>();
        for (Object item : JsonCodec.asList(map.get("messages"))) {
            r.messages.add(MeetingMessage.fromMap(JsonCodec.asMap(item)));
        }

        Map<String, Object> usage = JsonCodec.asMap(map.get("usageStats"));
        r.totalApiCalls = JsonCodec.asInt(usage.get("totalApiCalls"), 0);
        r.totalInputTokens = JsonCodec.asInt(usage.get("totalInputTokens"), 0);
        r.totalOutputTokens = JsonCodec.asInt(usage.get("totalOutputTokens"), 0);
        r.totalDurationMs = JsonCodec.asLong(usage.get("totalDurationMs"), 0L);

        r.createdAt = JsonCodec.asString(map.get("createdAt"), "");
        r.updatedAt = JsonCodec.asString(map.get("updatedAt"), "");

        // Backward compatibility: hydrate deliverables from legacy messages if empty
        if (r.deliverables.isEmpty() && !r.messages.isEmpty()) {
            r.hydrateLegacyDeliverables();
        }
        return r;
    }

    public void hydrateLegacyDeliverables() {
        for (MeetingMessage m : messages) {
            if ("AGENT".equals(m.getSenderType()) && m.getStageKey() != null && !m.getStageKey().isBlank()
                    && !"discussion".equals(m.getStageKey()) && !"error".equals(m.getStageKey())) {
                PipelineStage st = PipelineStage.byKey(m.getStageKey());
                if (st == null || !st.getAgentIds().contains(m.getAgentId())) {
                    continue;
                }
                String key = StageDeliverable.makeKey(m.getStageKey(), m.getAgentId());
                StageDeliverable del = deliverables.computeIfAbsent(key, k -> {
                    StageDeliverable sd = new StageDeliverable();
                    sd.setKey(k);
                    sd.setStageKey(m.getStageKey());
                    sd.setStageLabel(m.getStageLabel());
                    sd.setAgentId(m.getAgentId());
                    sd.setAgentName(m.getSenderName());
                    sd.setColor(m.getColor());
                    sd.setApproved("COMPLETED".equals(status));
                    return sd;
                });
                DeliverableVersion ver = del.addVersion("DRAFT", "Bản chuẩn", m.getSenderName(), m.getContent(), m.getCreatedAt());
                m.setDeliverableKey(key);
                if (m.getMessageRoleTag() == null || m.getMessageRoleTag().isBlank()) {
                    m.setMessageRoleTag("DRAFT");
                }
                if (m.getVersionNumber() <= 0) {
                    m.setVersionNumber(ver.getVersion());
                }
            }
        }
    }

    public void addUsage(int inputTokens, int outputTokens, long durationMs) {
        this.totalApiCalls++;
        this.totalInputTokens += Math.max(0, inputTokens);
        this.totalOutputTokens += Math.max(0, outputTokens);
        this.totalDurationMs += Math.max(0L, durationMs);
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getPremise() { return premise; }
    public void setPremise(String premise) { this.premise = premise; }

    public String getTargetDuration() { return targetDuration; }
    public void setTargetDuration(String targetDuration) { this.targetDuration = targetDuration; }

    public String getTargetAudience() { return targetAudience; }
    public void setTargetAudience(String targetAudience) { this.targetAudience = targetAudience; }

    public String getProductionScale() { return productionScale; }
    public void setProductionScale(String productionScale) { this.productionScale = productionScale; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public int getNextStageIndex() { return nextStageIndex; }
    public void setNextStageIndex(int nextStageIndex) { this.nextStageIndex = nextStageIndex; }

    public boolean isAutoDebateEnabled() { return autoDebateEnabled; }
    public void setAutoDebateEnabled(boolean autoDebateEnabled) { this.autoDebateEnabled = autoDebateEnabled; }

    public boolean isPauseForApproval() { return pauseForApproval; }
    public void setPauseForApproval(boolean pauseForApproval) { this.pauseForApproval = pauseForApproval; }

    public int countReadyVideos() {
        int c = 0;
        for (StoryboardShot s : storyboardShots) {
            if (s.getVideoUrl() != null && !s.getVideoUrl().isBlank()) c++;
        }
        return c;
    }

    public String getExecutionMode() { return executionMode; }
    public void setExecutionMode(String executionMode) { this.executionMode = executionMode; }

    public String getMeetingDepth() { return meetingDepth; }
    public void setMeetingDepth(String meetingDepth) { this.meetingDepth = meetingDepth; }

    public String getCurrentAct() { return currentAct; }
    public void setCurrentAct(String currentAct) { this.currentAct = currentAct; }

    public boolean isRoundtableDone() { return roundtableDone; }
    public void setRoundtableDone(boolean roundtableDone) { this.roundtableDone = roundtableDone; }

    public String getAttachedReferenceText() { return attachedReferenceText; }
    public void setAttachedReferenceText(String attachedReferenceText) { this.attachedReferenceText = attachedReferenceText; }

    public List<String> getHostInterjections() { return hostInterjections; }
    public void setHostInterjections(List<String> hostInterjections) { this.hostInterjections = hostInterjections; }

    public List<FlowIngredient> getFlowIngredients() { return flowIngredients; }
    public void setFlowIngredients(List<FlowIngredient> flowIngredients) { this.flowIngredients = flowIngredients; }

    public String getFinalVideoUrl() { return finalVideoUrl; }
    public void setFinalVideoUrl(String finalVideoUrl) { this.finalVideoUrl = finalVideoUrl; }

    public OneClickState getOneClickState() {
        if (oneClickState == null) oneClickState = new OneClickState();
        return oneClickState;
    }
    public void setOneClickState(OneClickState oneClickState) {
        this.oneClickState = oneClickState == null ? new OneClickState() : oneClickState;
    }

    public Map<String, String> getStageStatuses() { return stageStatuses; }
    public void setStageStatuses(Map<String, String> stageStatuses) { this.stageStatuses = stageStatuses; }

    public Map<String, StageDeliverable> getDeliverables() { return deliverables; }
    public void setDeliverables(Map<String, StageDeliverable> deliverables) { this.deliverables = deliverables; }

    public List<StoryboardShot> getStoryboardShots() { return storyboardShots; }
    public void setStoryboardShots(List<StoryboardShot> storyboardShots) { this.storyboardShots = storyboardShots; }

    public List<MeetingMessage> getMessages() { return messages; }
    public void setMessages(List<MeetingMessage> messages) { this.messages = messages; }

    public int getTotalApiCalls() { return totalApiCalls; }
    public void setTotalApiCalls(int totalApiCalls) { this.totalApiCalls = totalApiCalls; }

    public int getTotalInputTokens() { return totalInputTokens; }
    public void setTotalInputTokens(int totalInputTokens) { this.totalInputTokens = totalInputTokens; }

    public int getTotalOutputTokens() { return totalOutputTokens; }
    public void setTotalOutputTokens(int totalOutputTokens) { this.totalOutputTokens = totalOutputTokens; }

    public long getTotalDurationMs() { return totalDurationMs; }
    public void setTotalDurationMs(long totalDurationMs) { this.totalDurationMs = totalDurationMs; }

    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }

    public String getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
}
