package com.bienkich.model;

import com.bienkich.util.JsonCodec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Defines one of the 7 strictly separated AI roles in the film production meeting room.
 */
public class AgentRole {
    private String id;
    private int order;
    private String name;
    private String englishTitle;
    private String shortTag;
    private String department;
    private String phase;
    private String color;
    private String badgeText;
    private String summary;
    private List<String> owns = new ArrayList<>();
    private List<String> boundaries = new ArrayList<>();
    private String outputFormatSummary;
    private String systemPrompt;
    private String customModel = "";

    public AgentRole() {
    }

    public AgentRole copy() {
        AgentRole c = new AgentRole();
        c.id = this.id;
        c.order = this.order;
        c.name = this.name;
        c.englishTitle = this.englishTitle;
        c.shortTag = this.shortTag;
        c.department = this.department;
        c.phase = this.phase;
        c.color = this.color;
        c.badgeText = this.badgeText;
        c.summary = this.summary;
        c.owns = new ArrayList<>(this.owns);
        c.boundaries = new ArrayList<>(this.boundaries);
        c.outputFormatSummary = this.outputFormatSummary;
        c.systemPrompt = this.systemPrompt;
        c.customModel = this.customModel;
        return c;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("order", order);
        map.put("name", name);
        map.put("englishTitle", englishTitle);
        map.put("shortTag", shortTag);
        map.put("department", department);
        map.put("phase", phase);
        map.put("color", color);
        map.put("badgeText", badgeText);
        map.put("summary", summary);
        map.put("owns", owns);
        map.put("boundaries", boundaries);
        map.put("outputFormatSummary", outputFormatSummary);
        map.put("systemPrompt", systemPrompt);
        map.put("customModel", customModel == null ? "" : customModel);
        return map;
    }

    public static AgentRole fromMap(Map<String, Object> map) {
        AgentRole r = new AgentRole();
        r.id = JsonCodec.asString(map.get("id"), "");
        r.order = JsonCodec.asInt(map.get("order"), 0);
        r.name = JsonCodec.asString(map.get("name"), "");
        r.englishTitle = JsonCodec.asString(map.get("englishTitle"), "");
        r.shortTag = JsonCodec.asString(map.get("shortTag"), "");
        r.department = JsonCodec.asString(map.get("department"), "");
        r.phase = JsonCodec.asString(map.get("phase"), "");
        r.color = JsonCodec.asString(map.get("color"), "#3B82F6");
        r.badgeText = JsonCodec.asString(map.get("badgeText"), "AI");
        r.summary = JsonCodec.asString(map.get("summary"), "");
        r.owns = JsonCodec.asStringList(map.get("owns"));
        r.boundaries = JsonCodec.asStringList(map.get("boundaries"));
        r.outputFormatSummary = JsonCodec.asString(map.get("outputFormatSummary"), "");
        r.systemPrompt = JsonCodec.asString(map.get("systemPrompt"), "");
        r.customModel = JsonCodec.asString(map.get("customModel"), "");
        return r;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public int getOrder() { return order; }
    public void setOrder(int order) { this.order = order; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getEnglishTitle() { return englishTitle; }
    public void setEnglishTitle(String englishTitle) { this.englishTitle = englishTitle; }

    public String getShortTag() { return shortTag; }
    public void setShortTag(String shortTag) { this.shortTag = shortTag; }

    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }

    public String getPhase() { return phase; }
    public void setPhase(String phase) { this.phase = phase; }

    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }

    public String getBadgeText() { return badgeText; }
    public void setBadgeText(String badgeText) { this.badgeText = badgeText; }

    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }

    public List<String> getOwns() { return owns; }
    public void setOwns(List<String> owns) { this.owns = owns; }

    public List<String> getBoundaries() { return boundaries; }
    public void setBoundaries(List<String> boundaries) { this.boundaries = boundaries; }

    public String getOutputFormatSummary() { return outputFormatSummary; }
    public void setOutputFormatSummary(String outputFormatSummary) { this.outputFormatSummary = outputFormatSummary; }

    public String getSystemPrompt() { return systemPrompt; }
    public void setSystemPrompt(String systemPrompt) { this.systemPrompt = systemPrompt; }

    public String getCustomModel() { return customModel; }
    public void setCustomModel(String customModel) { this.customModel = customModel; }
}
