package com.bienkich.model;

import com.bienkich.util.JsonCodec;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * LLM, Image & Video Generation provider configuration supporting built-in Demo Simulator,
 * Google AI Studio API Key (Gemini Text + Gemini Image / Nano Banana + Veo Video),
 * and OpenAI-compatible APIs (+ OpenAI Images).
 */
public class LlmConfig {
    private String provider = "DEMO"; // DEMO, GEMINI, OPENAI_COMPATIBLE
    private String apiKey = "";
    private String baseUrl = "https://api.openai.com/v1";
    private String model = "gemini-2.5-flash";
    private String imageModel = "gemini-3.1-flash-image"; // gemini-3.1-flash-image, gemini-nano-banana-3, gemini-2.5-flash-image, imagen-3.0-generate-002
    private String videoModel = "veo-3.1-generate-preview"; // veo-3.1-generate-preview, veo-2.0-generate-001
    private double temperature = 0.7;
    private int maxTokens = 4096;
    private int minRequestIntervalMs = 2200; // Free-tier RPM pacing guard for hands-free multi-turn meetings

    public LlmConfig() {
    }

    public Map<String, Object> toMap(boolean maskKey) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("provider", provider);
        if (maskKey) {
            map.put("hasApiKey", apiKey != null && !apiKey.isBlank());
            map.put("apiKeyMasked", maskApiKey(apiKey));
        } else {
            map.put("apiKey", apiKey == null ? "" : apiKey);
        }
        map.put("baseUrl", baseUrl == null ? "" : baseUrl);
        map.put("model", model == null ? "" : model);
        map.put("imageModel", imageModel == null ? "" : imageModel);
        map.put("videoModel", videoModel == null ? "" : videoModel);
        map.put("temperature", temperature);
        map.put("maxTokens", maxTokens);
        map.put("minRequestIntervalMs", minRequestIntervalMs);
        return map;
    }

    public static LlmConfig fromMap(Map<String, Object> map) {
        LlmConfig cfg = new LlmConfig();
        cfg.provider = JsonCodec.asString(map.get("provider"), "DEMO").toUpperCase();
        cfg.apiKey = JsonCodec.asString(map.get("apiKey"), "");
        cfg.baseUrl = JsonCodec.asString(map.get("baseUrl"), "https://api.openai.com/v1");
        cfg.model = JsonCodec.asString(map.get("model"), "gemini-2.5-flash");
        cfg.imageModel = JsonCodec.asString(map.get("imageModel"), "gemini-3.1-flash-image");
        cfg.videoModel = JsonCodec.asString(map.get("videoModel"), "veo-3.1-generate-preview");
        cfg.temperature = JsonCodec.asDouble(map.get("temperature"), 0.7);
        cfg.maxTokens = JsonCodec.asInt(map.get("maxTokens"), 4096);
        cfg.minRequestIntervalMs = JsonCodec.asInt(map.get("minRequestIntervalMs"), 2200);
        return cfg;
    }

    private static String maskApiKey(String key) {
        if (key == null || key.isBlank()) {
            return "";
        }
        if (key.length() <= 8) {
            return "****";
        }
        return key.substring(0, 4) + "••••••••" + key.substring(key.length() - 4);
    }

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    public String getApiKey() { return apiKey; }
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }

    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }

    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }

    public String getImageModel() { return imageModel; }
    public void setImageModel(String imageModel) { this.imageModel = imageModel; }

    public String getVideoModel() { return videoModel; }
    public void setVideoModel(String videoModel) { this.videoModel = videoModel; }

    public double getTemperature() { return temperature; }
    public void setTemperature(double temperature) { this.temperature = temperature; }

    public int getMaxTokens() { return maxTokens; }
    public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }

    public int getMinRequestIntervalMs() { return minRequestIntervalMs; }
    public void setMinRequestIntervalMs(int minRequestIntervalMs) { this.minRequestIntervalMs = minRequestIntervalMs; }
}
