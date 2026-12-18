package com.bienkich.model;

import com.bienkich.util.JsonCodec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Structured 16:9 Storyboard & Video Shot Card parsed from Stage 5 Shot List,
 * enriched with both Image Prompt (EN), Google Flow / Muse Video Prompt (EN),
 * reference Storyboard frame URL, and rendered/uploaded .mp4 video clip URL.
 */
public class StoryboardShot {
    private int shotNumber;
    private String shotSizeAndAngle;
    private String cameraMoveAndLens;
    private String visualBlocking;
    private String lightingAndMood;
    private String durationText;
    private List<String> paletteHexes = new ArrayList<>();
    private String imagePromptEn;
    private String flowVideoPromptEn; // Google Flow Scenebuilder / Muse video prompt (visual + motion + audio cues)
    private String imageUrl;          // /api/media/<roomId>/shot-1.svg|.png
    private String imageSource;       // NONE, DEMO_SVG, GEMINI_IMAGE, OPENAI_IMAGE, UPLOADED
    private String videoUrl;          // /api/media/<roomId>/shot-1.mp4
    private String videoSource;       // NONE, FLOW_UPLOAD, MUSE_API, VEO_API, ANIMATIC_FFMPEG
    private String videoStatus;       // IDLE, GENERATING, READY, ERROR
    private String videoError;
    private String updatedAt;

    public StoryboardShot() {
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("shotNumber", shotNumber);
        map.put("shotSizeAndAngle", safe(shotSizeAndAngle));
        map.put("cameraMoveAndLens", safe(cameraMoveAndLens));
        map.put("visualBlocking", safe(visualBlocking));
        map.put("lightingAndMood", safe(lightingAndMood));
        map.put("durationText", safe(durationText));
        map.put("paletteHexes", paletteHexes);
        map.put("imagePromptEn", safe(imagePromptEn));
        map.put("flowVideoPromptEn", safe(flowVideoPromptEn));
        map.put("imageUrl", safe(imageUrl));
        map.put("imageSource", imageSource == null ? "NONE" : imageSource);
        map.put("videoUrl", safe(videoUrl));
        map.put("videoSource", videoSource == null ? "NONE" : videoSource);
        map.put("videoStatus", videoStatus == null ? "IDLE" : videoStatus);
        map.put("videoError", safe(videoError));
        map.put("updatedAt", safe(updatedAt));
        return map;
    }

    public static StoryboardShot fromMap(Map<String, Object> map) {
        StoryboardShot s = new StoryboardShot();
        s.shotNumber = JsonCodec.asInt(map.get("shotNumber"), 1);
        s.shotSizeAndAngle = JsonCodec.asString(map.get("shotSizeAndAngle"), "");
        s.cameraMoveAndLens = JsonCodec.asString(map.get("cameraMoveAndLens"), "");
        s.visualBlocking = JsonCodec.asString(map.get("visualBlocking"), "");
        s.lightingAndMood = JsonCodec.asString(map.get("lightingAndMood"), "");
        s.durationText = JsonCodec.asString(map.get("durationText"), "");
        s.paletteHexes = JsonCodec.asStringList(map.get("paletteHexes"));
        s.imagePromptEn = JsonCodec.asString(map.get("imagePromptEn"), "");
        s.flowVideoPromptEn = JsonCodec.asString(map.get("flowVideoPromptEn"), "");
        s.imageUrl = JsonCodec.asString(map.get("imageUrl"), "");
        s.imageSource = JsonCodec.asString(map.get("imageSource"), "NONE");
        s.videoUrl = JsonCodec.asString(map.get("videoUrl"), "");
        s.videoSource = JsonCodec.asString(map.get("videoSource"), "NONE");
        s.videoStatus = JsonCodec.asString(map.get("videoStatus"), s.videoUrl.isBlank() ? "IDLE" : "READY");
        s.videoError = JsonCodec.asString(map.get("videoError"), "");
        s.updatedAt = JsonCodec.asString(map.get("updatedAt"), "");
        return s;
    }

    private static String safe(String v) {
        return v == null ? "" : v;
    }

    public int getShotNumber() { return shotNumber; }
    public void setShotNumber(int shotNumber) { this.shotNumber = shotNumber; }

    public String getShotSizeAndAngle() { return shotSizeAndAngle; }
    public void setShotSizeAndAngle(String shotSizeAndAngle) { this.shotSizeAndAngle = shotSizeAndAngle; }

    public String getCameraMoveAndLens() { return cameraMoveAndLens; }
    public void setCameraMoveAndLens(String cameraMoveAndLens) { this.cameraMoveAndLens = cameraMoveAndLens; }

    public String getVisualBlocking() { return visualBlocking; }
    public void setVisualBlocking(String visualBlocking) { this.visualBlocking = visualBlocking; }

    public String getLightingAndMood() { return lightingAndMood; }
    public void setLightingAndMood(String lightingAndMood) { this.lightingAndMood = lightingAndMood; }

    public String getDurationText() { return durationText; }
    public void setDurationText(String durationText) { this.durationText = durationText; }

    public List<String> getPaletteHexes() { return paletteHexes; }
    public void setPaletteHexes(List<String> paletteHexes) { this.paletteHexes = paletteHexes; }

    public String getImagePromptEn() { return imagePromptEn; }
    public void setImagePromptEn(String imagePromptEn) { this.imagePromptEn = imagePromptEn; }

    public String getFlowVideoPromptEn() { return flowVideoPromptEn; }
    public void setFlowVideoPromptEn(String flowVideoPromptEn) { this.flowVideoPromptEn = flowVideoPromptEn; }

    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    public String getImageSource() { return imageSource; }
    public void setImageSource(String imageSource) { this.imageSource = imageSource; }

    public String getVideoUrl() { return videoUrl; }
    public void setVideoUrl(String videoUrl) { this.videoUrl = videoUrl; }

    public String getVideoSource() { return videoSource; }
    public void setVideoSource(String videoSource) { this.videoSource = videoSource; }

    public String getVideoStatus() { return videoStatus; }
    public void setVideoStatus(String videoStatus) { this.videoStatus = videoStatus; }

    public String getVideoError() { return videoError; }
    public void setVideoError(String videoError) { this.videoError = videoError; }

    public String getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
}
