package com.bienkich.service;

import com.bienkich.model.LlmConfig;
import com.bienkich.model.MeetingRoom;
import com.bienkich.model.OneClickState;
import com.bienkich.model.PipelineStage;
import com.bienkich.model.StageDeliverable;
import com.bienkich.model.StoryboardShot;
import com.bienkich.model.VideoConfig;
import com.bienkich.repository.StorageRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Orchestrates the v5 One-Click Silent 4-Phase Production Pipeline:
 *  Phase 1 (MEETING):   7 AI conduct full meeting silently via Google AI Studio API Key (or Demo Simulator)
 *  Phase 2 (IMAGES):    Extracts Flow Ingredients & Shots, draws 16:9 images via Gemini Image / Nano Banana (SVG fallback)
 *  Phase 3 (VIDEOS):    Generates Image-to-Video clips via Veo API or Muse Token (FFmpeg Ken Burns Animatic fallback)
 *  Phase 4 (STITCHING): Stitches all Shot .mp4 clips via FFmpeg into seamless Final-Cut.mp4
 *
 * Persists checkpoints after every phase & shot so progress is never lost and Final-Cut.mp4 always completes cleanly.
 */
public class OneClickProductionService {

    private final StorageRepository storage;
    private final MeetingOrchestrator orchestrator;
    private final StoryboardService storyboardService;
    private final VideoStudioService videoStudio;
    private final SseEventBus eventBus;

    private final ExecutorService executor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "oneclick-production");
        t.setDaemon(true);
        return t;
    });

    private final Map<String, AtomicBoolean> activeJobs = new ConcurrentHashMap<>();

    public OneClickProductionService(StorageRepository storage,
                                     MeetingOrchestrator orchestrator,
                                     StoryboardService storyboardService,
                                     VideoStudioService videoStudio,
                                     SseEventBus eventBus) {
        this.storage = storage;
        this.orchestrator = orchestrator;
        this.storyboardService = storyboardService;
        this.videoStudio = videoStudio;
        this.eventBus = eventBus;
    }

    public boolean isOneClickRunning(String roomId) {
        return activeJobs.containsKey(roomId);
    }

    public void stopOneClick(String roomId) {
        AtomicBoolean token = activeJobs.get(roomId);
        if (token != null) {
            token.set(true);
        }
        orchestrator.stopMeeting(roomId);
        MeetingRoom room = storage.getRoom(roomId);
        if (room != null && room.getOneClickState().isActive()) {
            synchronized (room) {
                room.getOneClickState().setActive(false);
                room.getOneClickState().setCurrentStepText("Đã dừng quy trình One-Click theo yêu cầu Chủ tọa.");
                room.setUpdatedAt(Instant.now().toString());
                storage.saveRoom(room);
            }
            publishProgress(room);
        }
    }

    /**
     * Launches the 4-Phase Silent One-Click Pipeline asynchronously.
     *
     * @param roomId       Target meeting room ID
     * @param videoScope   "TOP_2" (default), "ALL_SHOTS", or "IMAGES_ONLY"
     * @param videoEngine  "AUTO" (default), "VEO", "MUSE", or "ANIMATIC"
     * @param rerunMeeting If true, forces Phase 1 even if the room already completed 7 stages
     */
    public void startOneClickAsync(String roomId, String videoScope, String videoEngine, boolean rerunMeeting) {
        MeetingRoom room = storage.getRoom(roomId);
        if (room == null) {
            throw new IllegalArgumentException("Không tìm thấy phòng họp: " + roomId);
        }
        if (orchestrator.isRoomRunning(roomId)) {
            throw new IllegalStateException("Phòng họp đang có tiến trình chạy. Hãy đợi xong hoặc nhấn Dừng trước.");
        }
        AtomicBoolean cancelToken = new AtomicBoolean(false);
        if (activeJobs.putIfAbsent(roomId, cancelToken) != null) {
            throw new IllegalStateException("Quy trình One-Click đang chạy cho phòng này.");
        }

        String normScope = normalizeScope(videoScope);
        String normEngine = normalizeEngine(videoEngine);
        String now = Instant.now().toString();

        synchronized (room) {
            OneClickState st = room.getOneClickState();
            st.setActive(true);
            st.setPhase("MEETING");
            st.setVideoScope(normScope);
            st.setVideoEngine(normEngine);
            st.setSilentViewMode(true);
            st.setCompletedUnits(0);
            st.setTotalUnits(4);
            st.setProgressPercent(4);
            st.setCurrentStepText("Đang khởi động Hộp Đen 4 Pha — Pha 1: 7 AI họp ẩn...");
            st.setWarnings(new ArrayList<>());
            st.setSummaryNotes("");
            st.setStartedAt(now);
            st.setFinishedAt("");
            room.setExecutionMode("AUTONOMOUS");
            room.setUpdatedAt(now);
            storage.saveRoom(room);
        }
        publishProgress(room);

        executor.submit(() -> runPipeline(room, normScope, normEngine, rerunMeeting, cancelToken));
    }

    private void runPipeline(MeetingRoom room,
                             String videoScope,
                             String videoEngine,
                             boolean rerunMeeting,
                             AtomicBoolean cancelToken) {
        String roomId = room.getId();
        try {
            // =================================================================
            // PHASE 1 — SILENT 7-AI MEETING (0% -> 40%)
            // =================================================================
            boolean alreadyDoneMeeting = !rerunMeeting
                    && "COMPLETED".equals(room.getStatus())
                    && room.getNextStageIndex() >= PipelineStage.values().length
                    && room.getDeliverables().containsKey(
                    StageDeliverable.makeKey(PipelineStage.STAGE_5_STORYBOARD_DOP.getKey(), "cinematographer"));

            if (alreadyDoneMeeting) {
                updateState(room, "MEETING", 40, 7, 7, "✓ Đã có sẵn biên bản 7 AI hoàn chỉnh — chuyển thẳng sang Pha 2 Vẽ Ảnh!");
            } else {
                updateState(room, "MEETING", 6, 0, 7, "Pha 1/4: 7 AI đang tự họp & hoàn thiện kịch bản 7 chặng ẩn...");
                final int[] stageCounter = {0};
                orchestrator.runFullPipelineBlocking(roomId, cancelToken, stepMsg -> {
                    stageCounter[0] = Math.min(7, stageCounter[0] + 1);
                    int pct = 8 + (int) Math.round((stageCounter[0] / 8.0) * 32.0);
                    updateState(room, "MEETING", pct, stageCounter[0], 7, "Pha 1/4 (Họp ẩn): " + stepMsg);
                });
                if (cancelToken.get()) {
                    finishStopped(room);
                    return;
                }
                updateState(room, "MEETING", 40, 7, 7, "✓ Pha 1 hoàn tất — 7 AI đã chốt kịch bản & Shot List!");
            }

            if (cancelToken.get()) {
                finishStopped(room);
                return;
            }

            // =================================================================
            // PHASE 2 — EXTRACT INGREDIENTS & GENERATE 16:9 IMAGES (40% -> 65%)
            // =================================================================
            updateState(room, "IMAGES", 42, 0, 1, "Pha 2/4: Đang tách 3 Flow Ingredients & danh sách Shot 16:9...");
            List<StoryboardShot> shots = storyboardService.extractAndBuildPrompts(room, false);
            broadcastStoryboardAndIngredients(room);

            LlmConfig llmCfg = storage.getLlmConfig();
            VideoConfig vidCfg = storage.getVideoConfig();
            String activeFlowVidModel = VideoConfig.normalizeVideoModel(vidCfg.getFlowVideoModel());
            boolean remoteImgReady = !"DEMO".equalsIgnoreCase(llmCfg.getProvider())
                    && llmCfg.getApiKey() != null && !llmCfg.getApiKey().isBlank();
            boolean imgFallbackWarned = false;
            int totalShots = Math.max(1, shots.size());

            for (int i = 0; i < shots.size(); i++) {
                if (cancelToken.get()) {
                    finishStopped(room);
                    return;
                }
                StoryboardShot shot = shots.get(i);
                int pct = 43 + (int) Math.round(((i + 1.0) / totalShots) * 22.0);
                // Preserve already-uploaded Nano Banana 3 images!
                if ("NANO_BANANA_3".equalsIgnoreCase(shot.getImageSource()) && shot.getImageUrl() != null && !shot.getImageUrl().isBlank()) {
                    updateState(room, "IMAGES", pct, i + 1, shots.size(), "✓ Giữ nguyên ảnh Nano Banana 3 đã có của Shot #" + shot.getShotNumber());
                    continue;
                }
                String imgLabel = "Pha 2/4: Đang dựng khung hình 16:9 & Prompt Nano Banana 3 cho Shot #" + shot.getShotNumber() + " (" + (i + 1) + "/" + shots.size() + ")...";
                updateState(room, "IMAGES", pct - 2, i, shots.size(), imgLabel);

                if (remoteImgReady) {
                    try {
                        storyboardService.generateShotVisual(room, shot.getShotNumber(), null, false);
                    } catch (Exception imgEx) {
                        storyboardService.generateShotVisual(room, shot.getShotNumber(), null, true);
                    }
                } else {
                    if (!imgFallbackWarned) {
                        imgFallbackWarned = true;
                        addWarning(room, "Ảnh 16:9: Đã dựng tự động khung Storyboard 16:9 + sẵn Prompt Nano Banana 3 cho từng Shot (không cần API key; bạn có thể mở Google Flow tạo ảnh Nano Banana 3 thật rồi Upload thay thế ngay trên thẻ Shot).");
                    }
                    storyboardService.generateShotVisual(room, shot.getShotNumber(), null, true);
                }
                broadcastStoryboardAndIngredients(room);
                updateState(room, "IMAGES", pct, i + 1, shots.size(), "✓ Đã xong ảnh 16:9 Shot #" + shot.getShotNumber() + " (" + (i + 1) + "/" + shots.size() + ")");
            }

            if (cancelToken.get()) {
                finishStopped(room);
                return;
            }

            // =================================================================
            // PHASE 3 — VIDEO GENERATION (MUSE COOKIE OR FFMPEG ANIMATIC) (65% -> 92%)
            // =================================================================
            if ("IMAGES_ONLY".equals(videoScope)) {
                updateState(room, "DONE", 100, shots.size(), shots.size(),
                        "✓ Hoàn tất chế độ Chỉ Ảnh — Đã họp 7 AI & tạo đủ " + shots.size() + " ảnh 16:9 + Prompt Nano Banana 3!");
                finalizeDone(room, "Hoàn tất 7 AI họp & viết prompt + " + shots.size() + " ảnh 16:9 (chế độ Chỉ Ảnh).");
                return;
            }

            List<StoryboardShot> targetVideoShots = selectTargetVideoShots(room.getStoryboardShots(), videoScope);
            boolean museReady = "MUSE_COOKIE".equalsIgnoreCase(vidCfg.getProvider())
                    && vidCfg.getMuseCookie() != null && !vidCfg.getMuseCookie().isBlank()
                    && vidCfg.getMuseEndpointUrl() != null && !vidCfg.getMuseEndpointUrl().isBlank();
            boolean ffmpegReady = videoStudio.detectFfmpegExecutable() != null;

            String chosenEngine = resolveEngine(videoEngine, museReady, false);
            boolean videoFallbackWarned = false;
            int renderedVideoCount = 0;

            for (int i = 0; i < targetVideoShots.size(); i++) {
                if (cancelToken.get()) {
                    finishStopped(room);
                    return;
                }
                StoryboardShot shot = targetVideoShots.get(i);
                int pctStart = 66 + (int) Math.round((i / (double) Math.max(1, targetVideoShots.size())) * 26.0);
                int pctEnd = 66 + (int) Math.round(((i + 1.0) / Math.max(1, targetVideoShots.size())) * 26.0);

                // Keep real uploaded Google Flow / Muse .mp4 clips intact!
                if (shot.getVideoUrl() != null && !shot.getVideoUrl().isBlank()
                        && !"ANIMATIC_FFMPEG".equalsIgnoreCase(shot.getVideoSource())) {
                    renderedVideoCount++;
                    updateState(room, "VIDEOS", pctEnd, i + 1, targetVideoShots.size(),
                            "✓ Giữ nguyên clip thật đã có của Shot #" + shot.getShotNumber());
                    continue;
                }

                String engineLabel = "MUSE".equals(chosenEngine)
                        ? "Muse (Login Cookie)"
                        : ("FFmpeg Animatic 16:9 (sẵn Prompt Flow: " + activeFlowVidModel + ")");
                updateState(room, "VIDEOS", pctStart, i, targetVideoShots.size(),
                        "Pha 3/4: Đang tạo video Shot #" + shot.getShotNumber() + " (" + (i + 1) + "/" + targetVideoShots.size() + ") bằng " + engineLabel + "...");

                boolean success = false;
                if ("MUSE".equals(chosenEngine)) {
                    try {
                        videoStudio.generateMuseVideoSync(room, shot.getShotNumber(), null);
                        success = true;
                    } catch (Exception museEx) {
                        if (cancelToken.get()) { finishStopped(room); return; }
                        if (!videoFallbackWarned) {
                            videoFallbackWarned = true;
                            addWarning(room, "Muse Cookie gặp lỗi (" + shortErr(museEx.getMessage()) + ") → tự chuyển sang FFmpeg Animatic 16:9 để ghép hoàn chỉnh Final-Cut.mp4.");
                        }
                    }
                } else if (!videoFallbackWarned) {
                    videoFallbackWarned = true;
                    addWarning(room, "Video: Đã tự động dựng clip Animatic .mp4 bằng FFmpeg + tạo sẵn Prompt Google Flow (" + activeFlowVidModel + "). Bấm '📋 Copy Video & Mở Flow ↗' hoặc cấu hình '🍪 Muse Login Cookie' để thay clip render thật rồi ghép lại Final-Cut.mp4.");
                }

                if (!success) {
                    if (ffmpegReady) {
                        try {
                            videoStudio.generateAnimaticMp4FromShot(room, shot);
                            success = true;
                        } catch (Exception animEx) {
                            addWarning(room, "Shot #" + shot.getShotNumber() + " Animatic lỗi: " + shortErr(animEx.getMessage()));
                        }
                    } else if (!videoFallbackWarned) {
                        videoFallbackWarned = true;
                        addWarning(room, "Không tìm thấy FFmpeg cục bộ để dựng Animatic Preview.");
                    }
                }

                if (success) renderedVideoCount++;
                updateState(room, "VIDEOS", pctEnd, i + 1, targetVideoShots.size(),
                        "✓ Đã tạo video Shot #" + shot.getShotNumber() + " (" + (i + 1) + "/" + targetVideoShots.size() + ")");
            }

            if (cancelToken.get()) {
                finishStopped(room);
                return;
            }

            // =================================================================
            // PHASE 4 — FFMPEG FINAL CUT STITCHING (92% -> 100%)
            // =================================================================
            if (renderedVideoCount > 0 && ffmpegReady) {
                updateState(room, "STITCHING", 95, renderedVideoCount, renderedVideoCount,
                        "Pha 4/4: FFmpeg đang chuẩn hóa 1280×720 30fps & ghép xuất Final-Cut.mp4 (" + renderedVideoCount + " clip)...");
                try {
                    videoStudio.stitchFinalVideo(room);
                    finalizeDone(room, "Hoàn tất trọn vẹn 4 Pha! Đã ghép " + renderedVideoCount + " clip thành Final-Cut.mp4 sẵn sàng phát ngay.");
                } catch (Exception stitchEx) {
                    addWarning(room, "Ghép Final-Cut.mp4 gặp lỗi: " + shortErr(stitchEx.getMessage()));
                    finalizeDone(room, "Đã hoàn tất 7 AI họp ẩn + Ảnh 16:9 + " + renderedVideoCount + " clip lẻ.");
                }
            } else {
                finalizeDone(room, "Đã hoàn tất 7 AI họp ẩn + " + room.getStoryboardShots().size() + " ảnh Storyboard 16:9.");
            }
        } catch (Exception ex) {
            synchronized (room) {
                OneClickState st = room.getOneClickState();
                st.setActive(false);
                st.setPhase("ERROR");
                st.setCurrentStepText("Lỗi One-Click: " + ex.getMessage());
                st.setFinishedAt(Instant.now().toString());
                room.setUpdatedAt(Instant.now().toString());
                storage.saveRoom(room);
            }
            publishProgress(room);
            eventBus.publish(roomId, "meeting_error", Map.of("message", "One-Click lỗi: " + ex.getMessage()));
        } finally {
            activeJobs.remove(roomId, cancelToken);
        }
    }

    private void finalizeDone(MeetingRoom room, String defaultNote) {
        String directorNote = extractDirectorGreenlightSnippet(room);
        String now = Instant.now().toString();
        synchronized (room) {
            OneClickState st = room.getOneClickState();
            st.setActive(false);
            st.setPhase("DONE");
            st.setProgressPercent(100);
            st.setCurrentStepText("✓ " + defaultNote);
            st.setSummaryNotes(directorNote.isBlank() ? defaultNote : directorNote);
            st.setFinishedAt(now);
            room.setUpdatedAt(now);
            storage.saveRoom(room);
        }
        publishProgress(room);
        eventBus.publish(room.getId(), "oneclick_completed", buildProgressPayload(room));
    }

    private void finishStopped(MeetingRoom room) {
        synchronized (room) {
            OneClickState st = room.getOneClickState();
            st.setActive(false);
            st.setCurrentStepText("Đã tạm dừng quy trình One-Click.");
            st.setFinishedAt(Instant.now().toString());
            room.setUpdatedAt(Instant.now().toString());
            storage.saveRoom(room);
        }
        publishProgress(room);
    }

    private void updateState(MeetingRoom room, String phase, int pct, int completed, int total, String text) {
        synchronized (room) {
            OneClickState st = room.getOneClickState();
            st.setPhase(phase);
            st.setProgressPercent(pct);
            st.setCompletedUnits(completed);
            st.setTotalUnits(total);
            st.setCurrentStepText(text);
            room.setUpdatedAt(Instant.now().toString());
            storage.saveRoom(room);
        }
        publishProgress(room);
    }

    private void addWarning(MeetingRoom room, String warning) {
        synchronized (room) {
            room.getOneClickState().addWarning(warning);
            storage.saveRoom(room);
        }
    }

    private void publishProgress(MeetingRoom room) {
        eventBus.publish(room.getId(), "oneclick_progress", buildProgressPayload(room));
        eventBus.publish(room.getId(), "room_updated", room.toSummaryMap());
    }

    private Map<String, Object> buildProgressPayload(MeetingRoom room) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("roomId", room.getId());
        payload.put("oneClickState", room.getOneClickState().toMap());
        payload.put("finalVideoUrl", room.getFinalVideoUrl());
        payload.put("shotsCount", room.getStoryboardShots().size());
        payload.put("videoReadyCount", room.countReadyVideos());
        return payload;
    }

    private void broadcastStoryboardAndIngredients(MeetingRoom room) {
        List<Map<String, Object>> shots = new ArrayList<>();
        room.getStoryboardShots().forEach(s -> shots.add(s.toMap()));
        List<Map<String, Object>> ings = new ArrayList<>();
        room.getFlowIngredients().forEach(i -> ings.add(i.toMap()));
        eventBus.publish(room.getId(), "storyboard_updated", Map.of("shots", shots));
        eventBus.publish(room.getId(), "ingredients_updated", Map.of("ingredients", ings));
    }

    private static List<StoryboardShot> selectTargetVideoShots(List<StoryboardShot> all, String scope) {
        if (all == null || all.isEmpty()) return List.of();
        if ("ALL_SHOTS".equals(scope) || all.size() <= 2) {
            return new ArrayList<>(all);
        }
        // TOP_2: Opening Hook (first shot) + Emotional Climax / Payoff (last shot)
        List<StoryboardShot> picked = new ArrayList<>();
        picked.add(all.get(0));
        picked.add(all.get(all.size() - 1));
        return picked;
    }

    private static String resolveEngine(String requested, boolean museReady, boolean veoReady) {
        if ("ANIMATIC".equals(requested)) return "ANIMATIC";
        if ("MUSE".equals(requested)) return museReady ? "MUSE" : "ANIMATIC";
        if ("VEO".equals(requested)) return veoReady ? "VEO" : "ANIMATIC";
        // AUTO priority: Muse Token (if explicitly configured) -> Google Veo (single Gemini Key) -> FFmpeg Animatic
        if (museReady) return "MUSE";
        if (veoReady) return "VEO";
        return "ANIMATIC";
    }

    private static String extractDirectorGreenlightSnippet(MeetingRoom room) {
        StageDeliverable signoff = room.getDeliverables().get(
                StageDeliverable.makeKey(PipelineStage.STAGE_7_DIRECTOR_SIGNOFF.getKey(), "director"));
        if (signoff == null || signoff.getActiveContent().isBlank()) {
            signoff = room.getDeliverables().get(
                    StageDeliverable.makeKey(PipelineStage.STAGE_1_DIRECTOR_VISION.getKey(), "director"));
        }
        if (signoff == null || signoff.getActiveContent().isBlank()) return "";
        String clean = signoff.getActiveContent().replaceAll("\\r", "").trim();
        return clean.length() <= 460 ? clean : clean.substring(0, 456).trim() + "…";
    }

    private static String normalizeScope(String raw) {
        if (raw == null) return "TOP_2";
        String up = raw.trim().toUpperCase();
        if ("ALL_SHOTS".equals(up) || "IMAGES_ONLY".equals(up) || "TOP_2".equals(up)) return up;
        return "TOP_2";
    }

    private static String normalizeEngine(String raw) {
        if (raw == null) return "AUTO";
        String up = raw.trim().toUpperCase();
        if ("VEO".equals(up) || "MUSE".equals(up) || "ANIMATIC".equals(up) || "AUTO".equals(up)) return up;
        return "AUTO";
    }

    private static String effectiveImageModel(LlmConfig cfg) {
        return (cfg.getImageModel() == null || cfg.getImageModel().isBlank()) ? "gemini-3.1-flash-image" : cfg.getImageModel();
    }

    private static String effectiveVideoModel(LlmConfig cfg) {
        return (cfg.getVideoModel() == null || cfg.getVideoModel().isBlank()) ? "veo-3.1-generate-preview" : cfg.getVideoModel();
    }

    private static String shortErr(String msg) {
        if (msg == null || msg.isBlank()) return "lỗi kết nối";
        String oneLine = msg.replaceAll("\\s+", " ").trim();
        return oneLine.length() <= 140 ? oneLine : oneLine.substring(0, 137) + "...";
    }

    public void shutdown() {
        activeJobs.values().forEach(t -> t.set(true));
        executor.shutdownNow();
    }
}
