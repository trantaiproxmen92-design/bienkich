package com.bienkich.model;

import com.bienkich.util.JsonCodec;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Represents one immutable snapshot (v1, v2, Host Edit, etc.) of a stage deliverable.
 */
public class DeliverableVersion {
    private int version;
    private String label;      // e.g. "v1 — Nháp đầu", "v2 — Sau phản biện", "v3 — Chủ tọa chỉnh sửa"
    private String source;     // DRAFT, REVISION, HOST_EDIT, RERUN
    private String authorName;
    private String content;
    private String createdAt;

    public DeliverableVersion() {
    }

    public DeliverableVersion(int version, String label, String source, String authorName, String content, String createdAt) {
        this.version = version;
        this.label = label;
        this.source = source;
        this.authorName = authorName;
        this.content = content;
        this.createdAt = createdAt;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("version", version);
        map.put("label", label == null ? ("v" + version) : label);
        map.put("source", source == null ? "DRAFT" : source);
        map.put("authorName", authorName == null ? "" : authorName);
        map.put("content", content == null ? "" : content);
        map.put("createdAt", createdAt == null ? "" : createdAt);
        return map;
    }

    public static DeliverableVersion fromMap(Map<String, Object> map) {
        DeliverableVersion v = new DeliverableVersion();
        v.version = JsonCodec.asInt(map.get("version"), 1);
        v.label = JsonCodec.asString(map.get("label"), "v" + v.version);
        v.source = JsonCodec.asString(map.get("source"), "DRAFT");
        v.authorName = JsonCodec.asString(map.get("authorName"), "");
        v.content = JsonCodec.asString(map.get("content"), "");
        v.createdAt = JsonCodec.asString(map.get("createdAt"), "");
        return v;
    }

    public int getVersion() { return version; }
    public void setVersion(int version) { this.version = version; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public String getAuthorName() { return authorName; }
    public void setAuthorName(String authorName) { this.authorName = authorName; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
}
