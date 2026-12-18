package com.bienkich.model;

import com.bienkich.util.JsonCodec;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Clean, zero-clutter Video & Image Studio configuration supporting ONLY:
 * 1. Google Flow (flow.google.com project):
 *    - Image generation: Nano Banana 3 (16:9)
 *    - Video generation (3 options): Omni 1.2 | Veo 3.1 Lite | Veo 3.1 Lite [Lower Priority] (default)
 * 2. Muse (Login Cookie authentication)
 */
public class VideoConfig {

    public static final String DEFAULT_FLOW_PROJECT_URL =
            "https://flow.google.com/u/5/project/a54a8096-11c9-41b7-8756-217001f1a348/chat/new";
    public static final String FLOW_IMAGE_MODEL = "Nano Banana 3";
    public static final String VIDEO_MODEL_OMNI_1_2 = "Omni 1.2";
    public static final String VIDEO_MODEL_VEO_3_1_LITE = "Veo 3.1 Lite";
    public static final String VIDEO_MODEL_VEO_3_1_LITE_LP = "Veo 3.1 Lite [Lower Priority]";
    public static final List<String> FLOW_VIDEO_MODEL_OPTIONS = List.of(
            VIDEO_MODEL_OMNI_1_2,
            VIDEO_MODEL_VEO_3_1_LITE,
            VIDEO_MODEL_VEO_3_1_LITE_LP
    );

    private String provider = "GOOGLE_FLOW"; // GOOGLE_FLOW or MUSE_COOKIE
    private String flowProjectUrl = DEFAULT_FLOW_PROJECT_URL;
    private String flowImageModel = FLOW_IMAGE_MODEL;
    private String flowVideoModel = VIDEO_MODEL_VEO_3_1_LITE_LP;
    private String museCookie = "";
    private String museEndpointUrl = "";
    private String museWebUrl = "https://muse.ai";
    private String promptFieldName = "prompt";
    private String aspectRatio = "16:9";
    private int defaultDurationSec = 8;

    public VideoConfig() {
    }

    public static String normalizeVideoModel(String raw) {
        if (raw == null || raw.isBlank()) return VIDEO_MODEL_VEO_3_1_LITE_LP;
        String trimmed = raw.trim();
        for (String opt : FLOW_VIDEO_MODEL_OPTIONS) {
            if (opt.equalsIgnoreCase(trimmed)) return opt;
        }
        String lower = trimmed.toLowerCase();
        if (lower.contains("omni") || lower.contains("ommi")) return VIDEO_MODEL_OMNI_1_2;
        if (lower.contains("lower") || lower.contains("priority")) return VIDEO_MODEL_VEO_3_1_LITE_LP;
        if (lower.contains("veo")) return VIDEO_MODEL_VEO_3_1_LITE;
        return VIDEO_MODEL_VEO_3_1_LITE_LP;
    }

    public Map<String, Object> toMap(boolean maskSecret) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("provider", provider);
        map.put("flowProjectUrl", flowProjectUrl == null || flowProjectUrl.isBlank() ? DEFAULT_FLOW_PROJECT_URL : flowProjectUrl);
        map.put("flowImageModel", FLOW_IMAGE_MODEL);
        map.put("flowVideoModel", normalizeVideoModel(flowVideoModel));
        map.put("flowVideoModelOptions", FLOW_VIDEO_MODEL_OPTIONS);
        if (maskSecret) {
            map.put("hasMuseCookie", museCookie != null && !museCookie.isBlank());
            map.put("museCookieMasked", maskSecretValue(museCookie));
        } else {
            map.put("museCookie", safe(museCookie));
        }
        map.put("museEndpointUrl", safe(museEndpointUrl));
        map.put("museWebUrl", safe(museWebUrl).isBlank() ? "https://muse.ai" : museWebUrl);
        map.put("promptFieldName", safe(promptFieldName).isBlank() ? "prompt" : promptFieldName);
        map.put("aspectRatio", safe(aspectRatio).isBlank() ? "16:9" : aspectRatio);
        map.put("defaultDurationSec", defaultDurationSec);
        return map;
    }

    public static VideoConfig fromMap(Map<String, Object> map) {
        VideoConfig cfg = new VideoConfig();
        if (map == null || map.isEmpty()) return cfg;
        String rawProv = JsonCodec.asString(map.get("provider"), "GOOGLE_FLOW").trim().toUpperCase();
        if ("MUSE_COOKIE".equals(rawProv) || rawProv.startsWith("MUSE")) {
            cfg.provider = "MUSE_COOKIE";
        } else {
            cfg.provider = "GOOGLE_FLOW";
        }
        String flowUrl = JsonCodec.asString(map.get("flowProjectUrl"), DEFAULT_FLOW_PROJECT_URL).trim();
        cfg.flowProjectUrl = flowUrl.isBlank() ? DEFAULT_FLOW_PROJECT_URL : flowUrl;
        cfg.flowImageModel = FLOW_IMAGE_MODEL;
        cfg.flowVideoModel = normalizeVideoModel(JsonCodec.asString(map.get("flowVideoModel"), VIDEO_MODEL_VEO_3_1_LITE_LP));

        String cookie = JsonCodec.asString(map.get("museCookie"), "");
        if (cookie.isBlank() && map.containsKey("token")) {
            cookie = JsonCodec.asString(map.get("token"), "");
        }
        cfg.museCookie = cookie;
        String ep = JsonCodec.asString(map.get("museEndpointUrl"), "");
        if (ep.isBlank() && map.containsKey("endpointUrl")) {
            String legacyEp = JsonCodec.asString(map.get("endpointUrl"), "");
            if (!legacyEp.contains("fal.run")) ep = legacyEp;
        }
        cfg.museEndpointUrl = ep;
        cfg.museWebUrl = JsonCodec.asString(map.get("museWebUrl"), "https://muse.ai");
        cfg.promptFieldName = JsonCodec.asString(map.get("promptFieldName"), "prompt");
        cfg.aspectRatio = JsonCodec.asString(map.get("aspectRatio"), "16:9");
        cfg.defaultDurationSec = JsonCodec.asInt(map.get("defaultDurationSec"), 8);
        return cfg;
    }

    private static String maskSecretValue(String secret) {
        if (secret == null || secret.isBlank()) return "";
        if (secret.length() <= 10) return "••••••••";
        return secret.substring(0, 5) + "••••••••" + secret.substring(secret.length() - 4);
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    public String getFlowProjectUrl() { return flowProjectUrl; }
    public void setFlowProjectUrl(String flowProjectUrl) { this.flowProjectUrl = flowProjectUrl; }

    public String getFlowImageModel() { return flowImageModel; }
    public void setFlowImageModel(String flowImageModel) { this.flowImageModel = FLOW_IMAGE_MODEL; }

    public String getFlowVideoModel() { return flowVideoModel; }
    public void setFlowVideoModel(String flowVideoModel) { this.flowVideoModel = normalizeVideoModel(flowVideoModel); }

    public String getMuseCookie() { return museCookie; }
    public void setMuseCookie(String museCookie) { this.museCookie = museCookie; }

    public String getMuseEndpointUrl() { return museEndpointUrl; }
    public void setMuseEndpointUrl(String museEndpointUrl) { this.museEndpointUrl = museEndpointUrl; }

    public String getMuseWebUrl() { return museWebUrl; }
    public void setMuseWebUrl(String museWebUrl) { this.museWebUrl = museWebUrl; }

    public String getPromptFieldName() { return promptFieldName; }
    public void setPromptFieldName(String promptFieldName) { this.promptFieldName = promptFieldName; }

    public String getAspectRatio() { return aspectRatio; }
    public void setAspectRatio(String aspectRatio) { this.aspectRatio = aspectRatio; }

    public int getDefaultDurationSec() { return defaultDurationSec; }
    public void setDefaultDurationSec(int defaultDurationSec) { this.defaultDurationSec = defaultDurationSec; }
}
