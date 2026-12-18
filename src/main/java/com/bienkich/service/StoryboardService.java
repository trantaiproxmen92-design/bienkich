package com.bienkich.service;

import com.bienkich.model.FlowIngredient;
import com.bienkich.model.LlmConfig;
import com.bienkich.model.MeetingRoom;
import com.bienkich.model.PipelineStage;
import com.bienkich.model.StageDeliverable;
import com.bienkich.model.StoryboardShot;
import com.bienkich.repository.StorageRepository;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts structured 16:9 Storyboard Shot Cards from Stage 5 (Storyboard & DOP),
 * builds consistent English Image Generation prompts merging Character + Visual Bible + Shot,
 * and generates either real AI images (Gemini Imagen / OpenAI Images) or rich annotated
 * 16:9 cinematic SVG storyboard frames in Demo Mode.
 */
public class StoryboardService {

    private static final Pattern HEX_PATTERN = Pattern.compile("#[0-9A-Fa-f]{6}");

    private final StorageRepository storage;
    private final LlmClientService llmClient;

    public StoryboardService(StorageRepository storage, LlmClientService llmClient) {
        this.storage = storage;
        this.llmClient = llmClient;
    }

    public List<StoryboardShot> extractAndBuildPrompts(MeetingRoom room, boolean enhanceWithLlm) {
        String shotMarkdown = getDeliverableContent(room, PipelineStage.STAGE_5_STORYBOARD_DOP, "cinematographer");
        if (shotMarkdown.isBlank()) {
            throw new IllegalStateException("Chặng 5 (Storyboard & Quay phim) chưa có bảng Shot List để tách Storyboard.");
        }
        String artContent = getDeliverableContent(room, PipelineStage.STAGE_2_WORLD_AND_CHARACTER, "art");
        String charContent = getDeliverableContent(room, PipelineStage.STAGE_2_WORLD_AND_CHARACTER, "character");
        String audioContent = getDeliverableContent(room, PipelineStage.STAGE_4_AUDIO_SCRIPT, "audio_script");

        extractFlowIngredientsInternal(room, charContent, artContent);

        List<String> allHexes = extractHexColors(artContent);
        if (allHexes.isEmpty()) {
            allHexes = List.of("#1E293B", "#334155", "#C0392B", "#E67E22", "#F59E0B");
        }

        Map<Integer, StoryboardShot> existingByNum = new LinkedHashMap<>();
        for (StoryboardShot s : room.getStoryboardShots()) {
            existingByNum.put(s.getShotNumber(), s);
        }

        List<StoryboardShot> parsed = parseMarkdownShotTable(shotMarkdown);
        if (parsed.isEmpty()) {
            throw new IllegalStateException("Không tìm thấy dòng bảng Shot List hợp lệ trong đầu ra Chặng 5.");
        }

        String now = Instant.now().toString();
        int total = parsed.size();
        for (int i = 0; i < total; i++) {
            StoryboardShot shot = parsed.get(i);
            List<String> shotPalette = pickActPalette(allHexes, i, total);
            shot.setPaletteHexes(shotPalette);
            shot.setImagePromptEn(buildDeterministicEnglishPrompt(room, shot, shotPalette, charContent, artContent));
            shot.setFlowVideoPromptEn(buildFlowVideoPrompt(room, shot, shotPalette, audioContent, artContent));
            shot.setUpdatedAt(now);

            StoryboardShot prev = existingByNum.get(shot.getShotNumber());
            if (prev != null) {
                if (prev.getImageUrl() != null && !prev.getImageUrl().isBlank()) {
                    shot.setImageUrl(prev.getImageUrl());
                    shot.setImageSource(prev.getImageSource());
                } else {
                    shot.setImageUrl("");
                    shot.setImageSource("NONE");
                }
                if (prev.getVideoUrl() != null && !prev.getVideoUrl().isBlank()) {
                    shot.setVideoUrl(prev.getVideoUrl());
                    shot.setVideoSource(prev.getVideoSource());
                    shot.setVideoStatus(prev.getVideoStatus());
                }
            } else {
                shot.setImageUrl("");
                shot.setImageSource("NONE");
            }
        }

        // Optionally enrich prompts via real LLM if configured & requested
        LlmConfig cfg = storage.getLlmConfig();
        if (enhanceWithLlm && !"DEMO".equalsIgnoreCase(cfg.getProvider())) {
            try {
                enrichPromptsWithLlm(room, cfg, parsed, charContent, artContent);
            } catch (Exception ignored) {
                // Keep deterministic English prompts as reliable fallback
            }
        }

        room.setStoryboardShots(parsed);
        room.setUpdatedAt(now);
        storage.saveRoom(room);
        return parsed;
    }

    public StoryboardShot generateShotVisual(MeetingRoom room, int shotNumber, String customPromptEn, boolean forceDemoSvg) throws Exception {
        StoryboardShot target = null;
        for (StoryboardShot s : room.getStoryboardShots()) {
            if (s.getShotNumber() == shotNumber) {
                target = s;
                break;
            }
        }
        if (target == null) {
            throw new IllegalArgumentException("Không tìm thấy Shot #" + shotNumber + " trong Storyboard.");
        }
        if (customPromptEn != null && !customPromptEn.isBlank()) {
            target.setImagePromptEn(customPromptEn.trim());
        }

        LlmConfig cfg = storage.getLlmConfig();
        boolean useRemote = !forceDemoSvg && !"DEMO".equalsIgnoreCase(cfg.getProvider());

        String fileName;
        String source;
        if (useRemote) {
            LlmClientService.ImageResult img = llmClient.generateImage(cfg, target.getImagePromptEn());
            fileName = "shot-" + shotNumber + "." + img.extension();
            storage.saveMediaFile(room.getId(), fileName, img.bytes());
            source = img.sourceLabel();
        } else {
            String svg = renderCinematicStoryboardSvg(room.getTitle(), target);
            fileName = "shot-" + shotNumber + ".svg";
            storage.saveMediaFile(room.getId(), fileName, svg.getBytes(StandardCharsets.UTF_8));
            source = "DEMO_SVG";
        }

        target.setImageUrl("/api/media/" + room.getId() + "/" + fileName + "?v=" + System.currentTimeMillis());
        target.setImageSource(source);
        target.setUpdatedAt(Instant.now().toString());
        room.setUpdatedAt(target.getUpdatedAt());
        storage.saveRoom(room);
        return target;
    }

    public List<StoryboardShot> generateAllVisuals(MeetingRoom room, boolean forceDemoSvg) throws Exception {
        if (room.getStoryboardShots().isEmpty()) {
            extractAndBuildPrompts(room, false);
        }
        for (StoryboardShot shot : room.getStoryboardShots()) {
            generateShotVisual(room, shot.getShotNumber(), null, forceDemoSvg);
        }
        return room.getStoryboardShots();
    }

    private void enrichPromptsWithLlm(MeetingRoom room, LlmConfig cfg, List<StoryboardShot> shots,
                                      String charContent, String artContent) throws Exception {
        StringBuilder userPrompt = new StringBuilder();
        userPrompt.append("Create consistent English cinematic image-generation prompts (suitable for Imagen 3 / Midjourney v6 / Flux, 16:9 widescreen) for each shot below.\n");
        userPrompt.append("Keep character appearance, wardrobe, Hero Props, and color palette 100% consistent across all shots.\n");
        userPrompt.append("Output EXACTLY one line per shot in format: SHOT_1: <prompt>\n\n");
        userPrompt.append("=== PROJECT ===\n").append(room.getTitle()).append(" — ").append(room.getPremise()).append("\n\n");
        if (!charContent.isBlank()) {
            userPrompt.append("=== CHARACTER BIBLE ===\n").append(truncate(charContent, 900)).append("\n\n");
        }
        if (!artContent.isBlank()) {
            userPrompt.append("=== VISUAL BIBLE & COLOR PALETTE ===\n").append(truncate(artContent, 900)).append("\n\n");
        }
        userPrompt.append("=== SHOTS ===\n");
        for (StoryboardShot s : shots) {
            userPrompt.append("SHOT_").append(s.getShotNumber()).append(" | ")
                    .append(s.getShotSizeAndAngle()).append(" | ")
                    .append(s.getCameraMoveAndLens()).append(" | ")
                    .append(s.getVisualBlocking()).append(" | ")
                    .append(s.getLightingAndMood()).append("\n");
        }

        LlmClientService.LlmResult res = llmClient.generate(
                cfg,
                null,
                "You are a cinematic storyboard prompt director. Write vivid, concrete English visual prompts with camera lens, lighting, color grading, and composition. No explanations, only SHOT_N: lines.",
                userPrompt.toString()
        );
        room.addUsage(res.inputTokens(), res.outputTokens(), res.durationMs());

        for (String line : res.text().split("\n")) {
            Matcher m = Pattern.compile("^\\s*SHOT[_\\s#]*(\\d+)\\s*[:\\-]\\s*(.+)$", Pattern.CASE_INSENSITIVE).matcher(line.trim());
            if (m.matches()) {
                int num = Integer.parseInt(m.group(1));
                String prompt = m.group(2).trim();
                for (StoryboardShot s : shots) {
                    if (s.getShotNumber() == num && prompt.length() > 25) {
                        s.setImagePromptEn(prompt);
                    }
                }
            }
        }
    }

    private List<StoryboardShot> parseMarkdownShotTable(String md) {
        List<StoryboardShot> shots = new ArrayList<>();
        String[] lines = md.replace("\r\n", "\n").split("\n");
        int autoNum = 1;
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (!line.contains("|")) continue;
            // Skip separator line like | :--- | :--- |
            if (line.matches("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)+\\|?$")) continue;
            List<String> cells = splitCells(line);
            if (cells.size() < 4) continue;

            String c0 = cells.get(0).replaceAll("[*`]", "").trim();
            if (c0.toLowerCase().contains("shot") && !c0.matches(".*\\d+.*")) {
                continue; // Header row
            }
            Matcher numMatcher = Pattern.compile("(\\d+)").matcher(c0);
            int shotNum = numMatcher.find() ? Integer.parseInt(numMatcher.group(1)) : autoNum;

            StoryboardShot shot = new StoryboardShot();
            shot.setShotNumber(shotNum);
            shot.setShotSizeAndAngle(cleanCell(cells, 1));
            shot.setCameraMoveAndLens(cleanCell(cells, 2));
            shot.setVisualBlocking(cleanCell(cells, 3));
            shot.setLightingAndMood(cleanCell(cells, 4));
            shot.setDurationText(cells.size() > 5 ? cleanCell(cells, 5) : "5s");
            shots.add(shot);
            autoNum = shotNum + 1;
        }
        return shots;
    }

    private static List<String> splitCells(String line) {
        String s = line.trim();
        if (s.startsWith("|")) s = s.substring(1);
        if (s.endsWith("|")) s = s.substring(0, s.length() - 1);
        String[] parts = s.split("\\|");
        List<String> out = new ArrayList<>();
        for (String p : parts) {
            out.add(p.trim());
        }
        return out;
    }

    private static String cleanCell(List<String> cells, int idx) {
        if (idx >= cells.size()) return "";
        return cells.get(idx).replaceAll("\\*\\*", "").trim();
    }

    private static List<String> extractHexColors(String text) {
        Set<String> hexes = new LinkedHashSet<>();
        Matcher m = HEX_PATTERN.matcher(text == null ? "" : text);
        while (m.find()) {
            hexes.add(m.group().toUpperCase());
        }
        return new ArrayList<>(hexes);
    }

    private static List<String> pickActPalette(List<String> allHexes, int index, int total) {
        if (allHexes.size() <= 2) return new ArrayList<>(allHexes);
        double progress = total <= 1 ? 0.0 : (double) index / (total - 1);
        int startIdx;
        if (progress < 0.35) {
            startIdx = 0;
        } else if (progress < 0.7) {
            startIdx = Math.min(allHexes.size() - 2, allHexes.size() / 3);
        } else {
            startIdx = Math.max(0, allHexes.size() - 2);
        }
        List<String> picked = new ArrayList<>();
        picked.add(allHexes.get(startIdx));
        if (startIdx + 1 < allHexes.size()) {
            picked.add(allHexes.get(startIdx + 1));
        }
        return picked;
    }

    private static String buildDeterministicEnglishPrompt(MeetingRoom room, StoryboardShot shot,
                                                          List<String> palette, String charContent, String artContent) {
        String framing = translateFramingHint(shot.getShotSizeAndAngle());
        String lensMove = shot.getCameraMoveAndLens();
        String colors = palette.isEmpty() ? "cinematic moody color grading" : ("color palette " + String.join(" and ", palette));
        String vietnamSetting = (room.getPremise() + " " + artContent).toLowerCase().contains("hà nội")
                ? "authentic Hanoi Vietnam night street atmosphere, "
                : ((room.getPremise() + " " + artContent).toLowerCase().contains("sài gòn")
                ? "authentic Ho Chi Minh City early morning alley atmosphere, "
                : "authentic contemporary Vietnamese urban cinema atmosphere, ");

        return "Cinematic 35mm film still for \"" + room.getTitle() + "\", Shot #" + shot.getShotNumber()
                + ", " + framing + " (" + shot.getShotSizeAndAngle() + "), camera " + lensMove
                + ". Scene action: " + shot.getVisualBlocking()
                + ". Lighting & mood: " + shot.getLightingAndMood()
                + ". " + vietnamSetting + colors
                + ", natural film grain, shallow depth of field, motivated practical lighting, ultra-detailed minimalist realism, 16:9 widescreen composition --ar 16:9";
    }

    public List<FlowIngredient> extractFlowIngredients(MeetingRoom room) {
        String artContent = getDeliverableContent(room, PipelineStage.STAGE_2_WORLD_AND_CHARACTER, "art");
        String charContent = getDeliverableContent(room, PipelineStage.STAGE_2_WORLD_AND_CHARACTER, "character");
        extractFlowIngredientsInternal(room, charContent, artContent);
        room.setUpdatedAt(Instant.now().toString());
        storage.saveRoom(room);
        return room.getFlowIngredients();
    }

    private void extractFlowIngredientsInternal(MeetingRoom room, String charContent, String artContent) {
        Map<String, String> existingRefs = new LinkedHashMap<>();
        for (FlowIngredient prev : room.getFlowIngredients()) {
            if (prev.getRefImageUrl() != null && !prev.getRefImageUrl().isBlank()) {
                existingRefs.put(prev.getId(), prev.getRefImageUrl());
            }
        }

        List<String> hexes = extractHexColors(artContent);
        String colorHint = hexes.isEmpty() ? "cinematic warm-cold contrast palette" : ("consistent color palette " + String.join(", ", hexes));
        String title = room.getTitle();
        String premiseLower = (room.getPremise() + " " + artContent + " " + charContent).toLowerCase();
        String settingHint = premiseLower.contains("hà nội")
                ? "authentic Hanoi Vietnam night urban realism"
                : (premiseLower.contains("sài gòn")
                ? "authentic Saigon Ho Chi Minh City early morning alley realism"
                : "authentic contemporary Vietnamese cinema realism");

        String charSummary = extractBulletSnippet(charContent, "Nhân vật", "Bản sắc lõi");
        if (charSummary.isBlank()) charSummary = "Nhân vật trung tâm của dự án \"" + title + "\" với tạo hình & trang phục nhất quán.";
        String costumeSnippet = extractBulletSnippet(artContent, "Phục trang", "Minh:");
        String propSnippet = extractBulletSnippet(artContent, "Hero Props", "Hero Prop");
        if (propSnippet.isBlank()) propSnippet = "Đạo cụ biểu tượng trung tâm gắn với cú chuyển cảm xúc cuối phim.";
        String setSnippet = extractBulletSnippet(artContent, "Văn phòng", "Không gian chính");
        if (setSnippet.isBlank()) setSnippet = "Bối cảnh chính của dự án \"" + title + "\" với ánh sáng thực (practical lights).";

        List<FlowIngredient> items = new ArrayList<>();
        FlowIngredient ingChar = new FlowIngredient(
                "ing-character",
                "CHARACTER",
                "Nhân vật chính (Character Ingredient)",
                truncate(charSummary + (costumeSnippet.isBlank() ? "" : " | " + costumeSnippet), 220),
                "Character reference sheet for Google Flow Ingredient, front and 3/4 portrait, neutral expression, authentic Vietnamese young adult protagonist for \""
                        + title + "\". Details: " + truncate(charSummary + " " + costumeSnippet, 260)
                        + ". " + settingHint + ", natural skin texture, 35mm film grain, clean studio reference lighting, 16:9 --ar 16:9"
        );
        FlowIngredient ingLocation = new FlowIngredient(
                "ing-location",
                "LOCATION",
                "Bối cảnh & Ánh sáng (Location Ingredient)",
                truncate(setSnippet, 220),
                "Location environment reference for Google Flow Ingredient, empty wide establishing frame, no actors, for \""
                        + title + "\". Space details: " + truncate(setSnippet, 260)
                        + ". " + settingHint + ", " + colorHint + ", motivated practical lighting, rich surface textures, 35mm cinema still, 16:9 --ar 16:9"
        );
        FlowIngredient ingProp = new FlowIngredient(
                "ing-prop",
                "HERO_PROP",
                "Đạo cụ biểu tượng (Hero Prop Ingredient)",
                truncate(propSnippet, 220),
                "Hero Prop macro reference for Google Flow Ingredient, isolated detailed close-up, for \""
                        + title + "\". Object details: " + truncate(propSnippet, 260)
                        + ". Authentic lived-in patina and surface texture, " + colorHint + ", warm practical rim light, 85mm lens shallow depth of field, 16:9 --ar 16:9"
        );

        items.add(ingChar);
        items.add(ingLocation);
        items.add(ingProp);
        for (FlowIngredient ing : items) {
            if (existingRefs.containsKey(ing.getId())) {
                ing.setRefImageUrl(existingRefs.get(ing.getId()));
            }
        }
        room.setFlowIngredients(items);
    }

    private static String buildFlowVideoPrompt(MeetingRoom room, StoryboardShot shot,
                                               List<String> palette, String audioContent, String artContent) {
        String framing = translateFramingHint(shot.getShotSizeAndAngle());
        String colors = palette.isEmpty() ? "cinematic natural color grading" : ("color tones " + String.join(" & ", palette));
        String audioHint = extractAudioHint(audioContent, shot.getShotNumber());
        String setting = (room.getPremise() + " " + artContent).toLowerCase().contains("hà nội")
                ? "Hanoi night urban atmosphere"
                : ((room.getPremise() + " " + artContent).toLowerCase().contains("sài gòn")
                ? "Saigon early morning alley atmosphere"
                : "contemporary Vietnamese cinema atmosphere");

        return "[Shot #" + shot.getShotNumber() + " | " + shot.getDurationText() + "] "
                + framing + " (" + shot.getShotSizeAndAngle() + "), camera motion: " + shot.getCameraMoveAndLens() + ". "
                + "Motion & action: " + shot.getVisualBlocking() + " "
                + "Lighting & mood: " + shot.getLightingAndMood() + ", " + colors + ", " + setting + ". "
                + "Audio & ambience cue: " + audioHint + " "
                + "35mm live-action film texture, natural realistic human micro-expressions, smooth cinematic pacing, no text overlay, 16:9 widescreen.";
    }

    private static String extractAudioHint(String audioContent, int shotNum) {
        if (audioContent == null || audioContent.isBlank()) {
            return "Natural realistic room tone and subtle foley matching the action, no artificial music swell.";
        }
        String lower = audioContent.toLowerCase();
        if (shotNum <= 3 && lower.contains("gõ phím")) {
            return "Close-mic mechanical keyboard typing, distant rain on glass, subtle telephone voice ambience.";
        }
        if (shotNum >= 6 && lower.contains("piano")) {
            return "Subtle soft foley followed by 2 seconds of quiet stillness, then a single warm minimalist piano note.";
        }
        if (lower.contains("xe máy")) {
            return "Wet footsteps on alley asphalt, dripping water, distant muffled old motorbike engine fading away.";
        }
        return "Natural diegetic ambience and subtle realistic foley synchronized with character motion.";
    }

    private static String extractBulletSnippet(String text, String key1, String key2) {
        if (text == null || text.isBlank()) return "";
        for (String line : text.replace("\r\n", "\n").split("\n")) {
            String t = line.trim();
            if (t.contains(key1) || t.contains(key2)) {
                return t.replaceAll("^[#\\-*\\s]+", "").replaceAll("\\*\\*", "").trim();
            }
        }
        return "";
    }

    private static String translateFramingHint(String raw) {
        String up = (raw == null ? "" : raw).toUpperCase();
        if (up.contains("ECU")) return "extreme close-up macro framing";
        if (up.contains("OTS")) return "over-the-shoulder medium framing";
        if (up.contains("WS")) return "wide establishing cinematic shot";
        if (up.contains("CU")) return "intimate close-up portrait framing";
        if (up.contains("INSERT")) return "insert detail shot transitioning to close-up";
        return "medium cinematic shot";
    }

    /**
     * Generates a rich, high-craft 16:9 cinematic annotated Storyboard SVG frame
     * reflecting the shot's exact color palette, framing type (WS/MS/CU/ECU/OTS), lens & lighting.
     */
    private static String renderCinematicStoryboardSvg(String projectTitle, StoryboardShot shot) {
        String c1 = shot.getPaletteHexes().isEmpty() ? "#1E293B" : shot.getPaletteHexes().get(0);
        String c2 = shot.getPaletteHexes().size() > 1 ? shot.getPaletteHexes().get(1) : "#F59E0B";
        String up = (shot.getShotSizeAndAngle() == null ? "" : shot.getShotSizeAndAngle()).toUpperCase();

        String subjectSvg;
        if (up.contains("ECU") || up.contains("INSERT")) {
            // Macro focal object + subtle spotlight ring
            subjectSvg = """
                <circle cx="480" cy="255" r="105" fill="none" stroke="%s" stroke-opacity="0.35" stroke-width="2" stroke-dasharray="8 6"/>
                <rect x="385" y="185" width="190" height="135" rx="14" fill="rgba(15,23,42,0.72)" stroke="%s" stroke-width="2.5"/>
                <circle cx="480" cy="252" r="34" fill="%s" fill-opacity="0.45"/>
                <circle cx="480" cy="252" r="14" fill="#F8FAFC" fill-opacity="0.85"/>
                """.formatted(c2, c2, c2);
        } else if (up.contains("WS")) {
            // Wide corridor / street perspective vanishing lines + solitary silhouette
            subjectSvg = """
                <polygon points="0,420 420,250 540,250 960,420" fill="rgba(255,255,255,0.05)"/>
                <line x1="0" y1="115" x2="420" y2="250" stroke="%s" stroke-opacity="0.28" stroke-width="1.5"/>
                <line x1="960" y1="115" x2="540" y2="250" stroke="%s" stroke-opacity="0.28" stroke-width="1.5"/>
                <circle cx="480" cy="238" r="18" fill="%s" fill-opacity="0.65"/>
                <circle cx="330" cy="282" r="14" fill="#E2E8F0" fill-opacity="0.85"/>
                <path d="M312,358 C312,315 348,315 348,358 Z" fill="#E2E8F0" fill-opacity="0.82"/>
                """.formatted(c2, c2, c2);
        } else if (up.contains("CU")) {
            // Intimate portrait silhouette on rule-of-thirds intersection
            subjectSvg = """
                <ellipse cx="480" cy="220" rx="68" ry="84" fill="#0F172A" fill-opacity="0.72" stroke="%s" stroke-width="2.5"/>
                <path d="M345,425 C355,330 605,330 615,425 Z" fill="#0F172A" fill-opacity="0.76" stroke="%s" stroke-opacity="0.5" stroke-width="2"/>
                <circle cx="545" cy="185" r="78" fill="%s" fill-opacity="0.16"/>
                """.formatted(c2, c2, c2);
        } else {
            // Medium / OTS framing with foreground shoulder + midground subject
            subjectSvg = """
                <path d="M90,430 C110,275 270,275 290,430 Z" fill="#090C12" fill-opacity="0.86"/>
                <circle cx="575" cy="215" r="38" fill="#0F172A" fill-opacity="0.75" stroke="%s" stroke-width="2"/>
                <path d="M495,410 C505,285 645,285 655,410 Z" fill="#0F172A" fill-opacity="0.78" stroke="%s" stroke-opacity="0.45" stroke-width="2"/>
                """.formatted(c2, c2);
        }

        String blockingLine1 = xmlEscape(truncate(shot.getVisualBlocking(), 78));
        String blockingLine2 = shot.getVisualBlocking().length() > 78
                ? xmlEscape(truncate(shot.getVisualBlocking().substring(78).trim(), 78))
                : xmlEscape(truncate(shot.getLightingAndMood(), 78));

        return """
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 960 540" width="960" height="540">
  <defs>
    <linearGradient id="bgGrad" x1="0%%" y1="0%%" x2="100%%" y2="100%%">
      <stop offset="0%%" stop-color="%s"/>
      <stop offset="55%%" stop-color="#0B0F18"/>
      <stop offset="100%%" stop-color="%s" stop-opacity="0.65"/>
    </linearGradient>
    <radialGradient id="keyLight" cx="72%%" cy="28%%" r="55%%">
      <stop offset="0%%" stop-color="%s" stop-opacity="0.38"/>
      <stop offset="100%%" stop-color="#000000" stop-opacity="0"/>
    </radialGradient>
  </defs>

  <!-- Base Frame -->
  <rect width="960" height="540" fill="url(#bgGrad)"/>
  <rect width="960" height="540" fill="url(#keyLight)"/>

  <!-- Rule of Thirds Viewfinder Grid -->
  <g stroke="#FFFFFF" stroke-opacity="0.11" stroke-width="1">
    <line x1="320" y1="54" x2="320" y2="432"/>
    <line x1="640" y1="54" x2="640" y2="432"/>
    <line x1="0" y1="180" x2="960" y2="180"/>
    <line x1="0" y1="306" x2="960" y2="306"/>
  </g>

  <!-- Stylized Blocking / Framing Sketch -->
  %s

  <!-- Viewfinder Corner Brackets -->
  <g stroke="#F8FAFC" stroke-opacity="0.45" stroke-width="2" fill="none">
    <path d="M28,84 L28,64 L54,64"/>
    <path d="M932,84 L932,64 L906,64"/>
    <path d="M28,402 L28,422 L54,422"/>
    <path d="M932,402 L932,422 L906,422"/>
  </g>

  <!-- Top Cinema Letterbox Bar -->
  <rect x="0" y="0" width="960" height="52" fill="#070A10" fill-opacity="0.92"/>
  <rect x="22" y="13" width="94" height="26" rx="6" fill="#F59E0B"/>
  <text x="69" y="31" text-anchor="middle" font-family="Segoe UI, Arial, sans-serif" font-size="13" font-weight="800" fill="#090C12">SHOT #%d</text>
  <text x="132" y="31" font-family="Segoe UI, Arial, sans-serif" font-size="13" font-weight="700" fill="#F8FAFC">%s</text>
  <text x="938" y="31" text-anchor="end" font-family="Consolas, monospace" font-size="12.5" fill="#94A3B8">%s  |  %s</text>

  <!-- Bottom Cinema Caption & Palette Strip -->
  <rect x="0" y="432" width="960" height="108" fill="#070A10" fill-opacity="0.94"/>
  <rect x="22" y="446" width="16" height="16" rx="4" fill="%s" stroke="#FFFFFF" stroke-opacity="0.4"/>
  <rect x="44" y="446" width="16" height="16" rx="4" fill="%s" stroke="#FFFFFF" stroke-opacity="0.4"/>
  <text x="72" y="459" font-family="Consolas, monospace" font-size="12" fill="#FBBF24">%s  •  %s</text>
  <text x="22" y="489" font-family="Segoe UI, Arial, sans-serif" font-size="14" font-weight="600" fill="#F1F5F9">%s</text>
  <text x="22" y="514" font-family="Segoe UI, Arial, sans-serif" font-size="12.5" fill="#94A3B8">%s</text>
  <text x="938" y="459" text-anchor="end" font-family="Segoe UI, Arial, sans-serif" font-size="11.5" fill="#64748B">DEMO STORYBOARD 16:9 • %s</text>
</svg>"""
                .formatted(
                        c1, c2, c2,
                        subjectSvg,
                        shot.getShotNumber(),
                        xmlEscape(truncate(shot.getShotSizeAndAngle(), 34)),
                        xmlEscape(truncate(shot.getCameraMoveAndLens(), 28)),
                        xmlEscape(shot.getDurationText()),
                        c1, c2,
                        xmlEscape(c1 + " / " + c2),
                        xmlEscape(truncate(shot.getLightingAndMood(), 42)),
                        blockingLine1,
                        blockingLine2,
                        xmlEscape(truncate(projectTitle, 26))
                );
    }

    private static String getDeliverableContent(MeetingRoom room, PipelineStage stage, String agentId) {
        String key = StageDeliverable.makeKey(stage.getKey(), agentId);
        StageDeliverable del = room.getDeliverables().get(key);
        if (del != null && !del.getActiveContent().isBlank()) {
            return del.getActiveContent();
        }
        return "";
    }

    private static String xmlEscape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max - 1) + "…";
    }
}
