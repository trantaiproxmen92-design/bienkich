package com.bienkich.web;

import com.bienkich.model.AgentRole;
import com.bienkich.model.FlowIngredient;
import com.bienkich.model.LlmConfig;
import com.bienkich.model.MeetingRoom;
import com.bienkich.model.PipelineStage;
import com.bienkich.model.StageDeliverable;
import com.bienkich.model.StoryboardShot;
import com.bienkich.model.VideoConfig;
import com.bienkich.repository.StorageRepository;
import com.bienkich.service.AiStudioBridgeService;
import com.bienkich.service.LlmClientService;
import com.bienkich.service.MeetingOrchestrator;
import com.bienkich.service.OneClickProductionService;
import com.bienkich.service.SseEventBus;
import com.bienkich.service.StoryboardService;
import com.bienkich.service.VideoStudioService;
import com.bienkich.util.JsonCodec;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Handles all /api/** REST endpoints, HTTP Range 206 media streaming for video/images,
 * Google AI Studio Web Bridge endpoints, Google Flow / Muse Video Studio endpoints,
 * FFmpeg stitching, exports, and SSE streams.
 */
public class ApiController {

    private final StorageRepository storage;
    private final LlmClientService llmClient;
    private final StoryboardService storyboardService;
    private final AiStudioBridgeService aiStudioBridge;
    private final VideoStudioService videoStudio;
    private final MeetingOrchestrator orchestrator;
    private final OneClickProductionService oneClickService;
    private final SseEventBus eventBus;

    public ApiController(StorageRepository storage,
                         LlmClientService llmClient,
                         StoryboardService storyboardService,
                         AiStudioBridgeService aiStudioBridge,
                         VideoStudioService videoStudio,
                         MeetingOrchestrator orchestrator,
                         OneClickProductionService oneClickService,
                         SseEventBus eventBus) {
        this.storage = storage;
        this.llmClient = llmClient;
        this.storyboardService = storyboardService;
        this.aiStudioBridge = aiStudioBridge;
        this.videoStudio = videoStudio;
        this.orchestrator = orchestrator;
        this.oneClickService = oneClickService;
        this.eventBus = eventBus;
    }

    public void handle(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange);
        String method = exchange.getRequestMethod().toUpperCase();
        if ("OPTIONS".equals(method)) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }

        String path = exchange.getRequestURI().getPath();
        try {
            route(exchange, method, path);
        } catch (IllegalArgumentException e) {
            sendJson(exchange, 400, Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            sendJson(exchange, 409, Map.of("error", e.getMessage()));
        } catch (Exception e) {
            e.printStackTrace();
            sendJson(exchange, 500, Map.of("error", "Lỗi hệ thống: " + e.getMessage()));
        }
    }

    private void route(HttpExchange exchange, String method, String path) throws Exception {
        if ("GET".equals(method) && "/api/health".equals(path)) {
            sendJson(exchange, 200, Map.of(
                    "status", "UP",
                    "app", "AI Film Studio Meeting Room v5",
                    "javaVersion", System.getProperty("java.version"),
                    "agentsCount", storage.getAllAgents().size(),
                    "roomsCount", storage.listRooms().size(),
                    "ffmpegAvailable", videoStudio.detectFfmpegExecutable() != null
            ));
            return;
        }

        if ("GET".equals(method) && "/api/bootstrap".equals(path)) {
            sendJson(exchange, 200, buildBootstrapPayload());
            return;
        }

        // Media serving with HTTP Range (206 Partial Content) support for smooth <video> seeking
        if (("GET".equals(method) || "HEAD".equals(method)) && path.startsWith("/api/media/")) {
            handleMediaRequest(exchange, method, path);
            return;
        }

        // Agents endpoints
        if ("GET".equals(method) && "/api/agents".equals(path)) {
            sendJson(exchange, 200, Map.of("agents", serializeAgents(storage.getAllAgents())));
            return;
        }
        if ("POST".equals(method) && "/api/agents/reset".equals(path)) {
            List<AgentRole> reset = storage.resetDefaultAgents();
            sendJson(exchange, 200, Map.of("agents", serializeAgents(reset)));
            return;
        }
        if ("PUT".equals(method) && path.startsWith("/api/agents/")) {
            String id = decodeSegment(path.substring("/api/agents/".length()));
            Map<String, Object> body = readJsonBody(exchange);
            AgentRole updated = storage.updateAgent(id, body);
            if (updated == null) {
                sendJson(exchange, 404, Map.of("error", "Không tìm thấy Agent: " + id));
                return;
            }
            sendJson(exchange, 200, Map.of("agent", updated.toMap()));
            return;
        }

        // LLM Config endpoints
        if ("GET".equals(method) && "/api/config".equals(path)) {
            sendJson(exchange, 200, Map.of("config", storage.getLlmConfig().toMap(true)));
            return;
        }
        if ("PUT".equals(method) && "/api/config".equals(path)) {
            Map<String, Object> body = readJsonBody(exchange);
            LlmConfig updated = storage.updateLlmConfig(body);
            sendJson(exchange, 200, Map.of("config", updated.toMap(true)));
            return;
        }
        if ("POST".equals(method) && "/api/config/test".equals(path)) {
            Map<String, Object> body = readJsonBodyOptional(exchange);
            LlmConfig cfg = storage.getLlmConfig();
            if (!body.isEmpty()) {
                LlmConfig temp = LlmConfig.fromMap(cfg.toMap(false));
                if (body.containsKey("provider")) temp.setProvider(JsonCodec.asString(body.get("provider"), temp.getProvider()));
                if (body.containsKey("apiKey")) {
                    String k = JsonCodec.asString(body.get("apiKey"), "");
                    if (!"__KEEP__".equals(k)) temp.setApiKey(k);
                }
                if (body.containsKey("baseUrl")) temp.setBaseUrl(JsonCodec.asString(body.get("baseUrl"), temp.getBaseUrl()));
                if (body.containsKey("model")) temp.setModel(JsonCodec.asString(body.get("model"), temp.getModel()));
                if (body.containsKey("imageModel")) temp.setImageModel(JsonCodec.asString(body.get("imageModel"), temp.getImageModel()));
                if (body.containsKey("videoModel")) temp.setVideoModel(JsonCodec.asString(body.get("videoModel"), temp.getVideoModel()));
                cfg = temp;
            }
            sendJson(exchange, 200, llmClient.testConnection(cfg));
            return;
        }

        // Video / Muse Token Config endpoints
        if ("GET".equals(method) && "/api/video-config".equals(path)) {
            sendJson(exchange, 200, Map.of(
                    "videoConfig", storage.getVideoConfig().toMap(true),
                    "ffmpegAvailable", videoStudio.detectFfmpegExecutable() != null
            ));
            return;
        }
        if ("PUT".equals(method) && "/api/video-config".equals(path)) {
            Map<String, Object> body = readJsonBody(exchange);
            VideoConfig updated = storage.updateVideoConfig(body);
            sendJson(exchange, 200, Map.of("videoConfig", updated.toMap(true)));
            return;
        }
        if ("POST".equals(method) && "/api/video-config/test".equals(path)) {
            Map<String, Object> body = readJsonBodyOptional(exchange);
            VideoConfig cfg = storage.getVideoConfig();
            if (!body.isEmpty()) {
                VideoConfig temp = VideoConfig.fromMap(cfg.toMap(false));
                if (body.containsKey("provider")) temp.setProvider(JsonCodec.asString(body.get("provider"), temp.getProvider()));
                if (body.containsKey("flowProjectUrl")) temp.setFlowProjectUrl(JsonCodec.asString(body.get("flowProjectUrl"), temp.getFlowProjectUrl()));
                if (body.containsKey("flowVideoModel")) temp.setFlowVideoModel(JsonCodec.asString(body.get("flowVideoModel"), temp.getFlowVideoModel()));
                if (body.containsKey("museCookie")) {
                    String c = JsonCodec.asString(body.get("museCookie"), "");
                    if (!"__KEEP__".equals(c)) temp.setMuseCookie(c);
                }
                if (body.containsKey("museEndpointUrl")) temp.setMuseEndpointUrl(JsonCodec.asString(body.get("museEndpointUrl"), temp.getMuseEndpointUrl()));
                if (body.containsKey("promptFieldName")) temp.setPromptFieldName(JsonCodec.asString(body.get("promptFieldName"), temp.getPromptFieldName()));
                if (body.containsKey("museWebUrl")) temp.setMuseWebUrl(JsonCodec.asString(body.get("museWebUrl"), temp.getMuseWebUrl()));
                cfg = temp;
            }
            sendJson(exchange, 200, videoStudio.testVideoConfig(cfg));
            return;
        }

        // Rooms collection endpoints
        if ("GET".equals(method) && "/api/rooms".equals(path)) {
            sendJson(exchange, 200, Map.of("rooms", serializeRoomSummaries()));
            return;
        }
        if ("POST".equals(method) && "/api/rooms/one-click-launch".equals(path)) {
            Map<String, Object> body = readJsonBody(exchange);
            String title = JsonCodec.asString(body.get("title"), "");
            String premise = JsonCodec.asString(body.get("premise"), JsonCodec.asString(body.get("topic"), ""));
            if (premise.isBlank()) {
                throw new IllegalArgumentException("Vui lòng nhập chủ đề hoặc ý tưởng phim để chạy One-Click.");
            }
            String duration = JsonCodec.asString(body.get("targetDuration"), "");
            String audience = JsonCodec.asString(body.get("targetAudience"), "");
            String scale = JsonCodec.asString(body.get("productionScale"), "");
            String meetingDepth = JsonCodec.asString(body.get("meetingDepth"), "FAST").toUpperCase();
            String attachedRef = JsonCodec.asString(body.get("attachedReferenceText"), "");
            String videoScope = JsonCodec.asString(body.get("videoScope"), "TOP_2").toUpperCase();
            String videoEngine = JsonCodec.asString(body.get("videoEngine"), "AUTO").toUpperCase();

            MeetingRoom room = orchestrator.createRoom(title, premise, duration, audience, scale,
                    "DEEP_DEBATE".equals(meetingDepth), false, "AUTONOMOUS", meetingDepth, attachedRef);
            oneClickService.startOneClickAsync(room.getId(), videoScope, videoEngine, true);

            Map<String, Object> roomMap = room.toMap();
            roomMap.put("running", true);
            sendJson(exchange, 201, Map.of("room", roomMap, "started", true, "videoScope", videoScope));
            return;
        }

        if ("POST".equals(method) && "/api/rooms".equals(path)) {
            Map<String, Object> body = readJsonBody(exchange);
            String title = JsonCodec.asString(body.get("title"), "");
            String premise = JsonCodec.asString(body.get("premise"), JsonCodec.asString(body.get("topic"), ""));
            if (premise.isBlank()) {
                throw new IllegalArgumentException("Vui lòng nhập chủ đề hoặc ý tưởng phim cho phòng họp.");
            }
            String duration = JsonCodec.asString(body.get("targetDuration"), "");
            String audience = JsonCodec.asString(body.get("targetAudience"), "");
            String scale = JsonCodec.asString(body.get("productionScale"), "");
            String meetingDepth = JsonCodec.asString(body.get("meetingDepth"), "STANDARD_3_ACT").toUpperCase();
            String attachedRef = JsonCodec.asString(body.get("attachedReferenceText"), "");
            boolean autoDebate = body.containsKey("autoDebateEnabled")
                    ? JsonCodec.asBoolean(body.get("autoDebateEnabled"), true)
                    : "DEEP_DEBATE".equals(meetingDepth);
            boolean pauseApprove = JsonCodec.asBoolean(body.get("pauseForApproval"), false);
            String executionMode = JsonCodec.asString(body.get("executionMode"), "AI_STUDIO_WEB").toUpperCase();
            String startMode = JsonCodec.asString(body.get("startMode"),
                    "AI_STUDIO_WEB".equals(executionMode) ? "none" : "full").toLowerCase();

            MeetingRoom room = orchestrator.createRoom(title, premise, duration, audience, scale,
                    autoDebate, pauseApprove, executionMode, meetingDepth, attachedRef);
            if (!"AI_STUDIO_WEB".equals(executionMode)) {
                if ("full".equals(startMode)) {
                    orchestrator.startFullPipelineAsync(room.getId());
                } else if ("step".equals(startMode)) {
                    orchestrator.startNextStageAsync(room.getId());
                }
            }
            Map<String, Object> roomMap = room.toMap();
            roomMap.put("running", orchestrator.isRoomRunning(room.getId()));
            sendJson(exchange, 201, Map.of("room", roomMap));
            return;
        }

        // Single room & sub-resources: /api/rooms/{id}/...
        if (path.startsWith("/api/rooms/")) {
            String remainder = path.substring("/api/rooms/".length());
            int slash = remainder.indexOf('/');
            String roomId = decodeSegment(slash < 0 ? remainder : remainder.substring(0, slash));
            String action = slash < 0 ? "" : remainder.substring(slash + 1);

            if (action.isEmpty()) {
                if ("GET".equals(method)) {
                    MeetingRoom room = storage.getRoom(roomId);
                    if (room == null) {
                        sendJson(exchange, 404, Map.of("error", "Không tìm thấy phòng họp: " + roomId));
                        return;
                    }
                    // Auto-populate Ingredients & Storyboard Shots + Flow Video Prompts for pre-seeded/completed rooms
                    boolean hasStage5 = room.getDeliverables().containsKey(StageDeliverable.makeKey(PipelineStage.STAGE_5_STORYBOARD_DOP.getKey(), "cinematographer"));
                    boolean missingFlowPrompt = !room.getStoryboardShots().isEmpty()
                            && (room.getStoryboardShots().get(0).getFlowVideoPromptEn() == null
                            || room.getStoryboardShots().get(0).getFlowVideoPromptEn().isBlank());
                    if (hasStage5 && (room.getStoryboardShots().isEmpty() || room.getFlowIngredients().isEmpty() || missingFlowPrompt)) {
                        try {
                            storyboardService.extractAndBuildPrompts(room, false);
                        } catch (Exception ignored) {
                        }
                    } else if (room.getFlowIngredients().isEmpty()
                            && room.getDeliverables().containsKey(StageDeliverable.makeKey(PipelineStage.STAGE_2_WORLD_AND_CHARACTER.getKey(), "art"))) {
                        try {
                            storyboardService.extractFlowIngredients(room);
                        } catch (Exception ignored) {
                        }
                    }

                    Map<String, Object> roomMap = room.toMap();
                    roomMap.put("running", orchestrator.isRoomRunning(roomId) || oneClickService.isOneClickRunning(roomId));
                    sendJson(exchange, 200, Map.of("room", roomMap));
                    return;
                }
                if ("DELETE".equals(method)) {
                    oneClickService.stopOneClick(roomId);
                    orchestrator.stopMeeting(roomId);
                    boolean deleted = storage.deleteRoom(roomId);
                    if (!deleted) {
                        sendJson(exchange, 404, Map.of("error", "Không tìm thấy phòng họp: " + roomId));
                        return;
                    }
                    sendJson(exchange, 200, Map.of("deleted", true, "id", roomId));
                    return;
                }
            }

            // Google AI Studio Web Bridge endpoints
            if ("aistudio/packet".equals(action) && "GET".equals(method)) {
                MeetingRoom room = requireRoom(roomId);
                Map<String, String> q = parseQuery(exchange.getRequestURI().getRawQuery());
                Map<String, Object> packet = aiStudioBridge.buildPacket(
                        room,
                        q.getOrDefault("stageKey", ""),
                        q.getOrDefault("agentId", ""),
                        q.getOrDefault("turnType", ""),
                        q.getOrDefault("note", "")
                );
                sendJson(exchange, 200, Map.of("packet", packet));
                return;
            }
            if ("aistudio/submit".equals(action) && "POST".equals(method)) {
                MeetingRoom room = requireRoom(roomId);
                Map<String, Object> body = readJsonBody(exchange);
                Map<String, Object> res = aiStudioBridge.submitPastedResponse(
                        room,
                        JsonCodec.asString(body.get("stageKey"), ""),
                        JsonCodec.asString(body.get("agentId"), ""),
                        JsonCodec.asString(body.get("turnType"), ""),
                        JsonCodec.asString(body.get("content"), ""),
                        JsonCodec.asString(body.get("hostNote"), "")
                );
                sendJson(exchange, 200, res);
                return;
            }
            if ("aistudio/master-packet".equals(action) && "GET".equals(method)) {
                MeetingRoom room = requireRoom(roomId);
                Map<String, String> q = parseQuery(exchange.getRequestURI().getRawQuery());
                Map<String, Object> packet = aiStudioBridge.buildMasterPacket(room, q.getOrDefault("note", ""));
                sendJson(exchange, 200, Map.of("packet", packet));
                return;
            }
            if ("aistudio/submit-master".equals(action) && "POST".equals(method)) {
                MeetingRoom room = requireRoom(roomId);
                Map<String, Object> body = readJsonBody(exchange);
                Map<String, Object> res = aiStudioBridge.submitMasterBundle(room, JsonCodec.asString(body.get("content"), ""));
                sendJson(exchange, 200, res);
                return;
            }

            // Room settings (executionMode + meetingDepth + 2 live toggles)
            if ("PUT".equals(method) && "settings".equals(action)) {
                Map<String, Object> body = readJsonBody(exchange);
                Boolean autoDebate = body.containsKey("autoDebateEnabled")
                        ? JsonCodec.asBoolean(body.get("autoDebateEnabled"), true) : null;
                Boolean pauseApprove = body.containsKey("pauseForApproval")
                        ? JsonCodec.asBoolean(body.get("pauseForApproval"), false) : null;
                String execMode = body.containsKey("executionMode")
                        ? JsonCodec.asString(body.get("executionMode"), "") : null;
                String depth = body.containsKey("meetingDepth")
                        ? JsonCodec.asString(body.get("meetingDepth"), "") : null;
                MeetingRoom updated = orchestrator.updateRoomSettings(roomId, autoDebate, pauseApprove, execMode, depth);
                sendJson(exchange, 200, Map.of("room", updated.toSummaryMap()));
                return;
            }

            // Live Mid-Meeting Host Interjection
            if ("POST".equals(method) && "interject".equals(action)) {
                Map<String, Object> body = readJsonBody(exchange);
                var msg = orchestrator.interjectLive(roomId, JsonCodec.asString(body.get("message"), ""));
                sendJson(exchange, 200, Map.of("message", msg.toMap()));
                return;
            }

            // Stage debate & approval
            if ("POST".equals(method) && action.startsWith("stages/")) {
                String sub = action.substring("stages/".length());
                int idx = sub.indexOf('/');
                if (idx > 0) {
                    String stageKey = decodeSegment(sub.substring(0, idx));
                    String subAction = sub.substring(idx + 1);
                    if ("debate".equals(subAction)) {
                        orchestrator.triggerDebateForStageAsync(roomId, stageKey);
                        sendJson(exchange, 202, Map.of("started", true, "stageKey", stageKey, "roomId", roomId));
                        return;
                    }
                    if ("approve".equals(subAction)) {
                        Map<String, Object> body = readJsonBodyOptional(exchange);
                        boolean continueNext = JsonCodec.asBoolean(body.get("continueNext"), false);
                        orchestrator.approveStage(roomId, stageKey, continueNext);
                        sendJson(exchange, 200, Map.of("approved", true, "stageKey", stageKey, "continueNext", continueNext));
                        return;
                    }
                }
            }

            // Deliverable Host edit & version switching
            if (action.startsWith("deliverables/")) {
                String sub = action.substring("deliverables/".length());
                if ("PUT".equals(method) && !sub.contains("/")) {
                    String delKey = decodeSegment(sub);
                    Map<String, Object> body = readJsonBody(exchange);
                    StageDeliverable updated = orchestrator.saveHostEdit(
                            roomId, delKey,
                            JsonCodec.asString(body.get("content"), ""),
                            JsonCodec.asString(body.get("editNote"), ""));
                    sendJson(exchange, 200, Map.of("deliverable", updated.toMap()));
                    return;
                }
                if ("POST".equals(method) && sub.endsWith("/select-version")) {
                    String delKey = decodeSegment(sub.substring(0, sub.length() - "/select-version".length()));
                    Map<String, Object> body = readJsonBody(exchange);
                    StageDeliverable updated = orchestrator.selectDeliverableVersion(roomId, delKey, JsonCodec.asInt(body.get("version"), 1));
                    sendJson(exchange, 200, Map.of("deliverable", updated.toMap()));
                    return;
                }
            }

            // Storyboard endpoints
            if (action.startsWith("storyboard/")) {
                MeetingRoom room = requireRoom(roomId);
                if ("POST".equals(method) && "storyboard/extract".equals(action)) {
                    Map<String, Object> body = readJsonBodyOptional(exchange);
                    boolean enhance = JsonCodec.asBoolean(body.get("enhanceWithLlm"), false);
                    List<StoryboardShot> shots = storyboardService.extractAndBuildPrompts(room, enhance);
                    List<Map<String, Object>> list = serializeShots(shots);
                    List<Map<String, Object>> ings = serializeIngredients(room.getFlowIngredients());
                    eventBus.publish(roomId, "storyboard_updated", Map.of("shots", list));
                    eventBus.publish(roomId, "ingredients_updated", Map.of("ingredients", ings));
                    sendJson(exchange, 200, Map.of("shots", list, "ingredients", ings));
                    return;
                }
                if ("POST".equals(method) && "storyboard/generate-all".equals(action)) {
                    Map<String, Object> body = readJsonBodyOptional(exchange);
                    boolean forceSvg = JsonCodec.asBoolean(body.get("forceDemoSvg"), false);
                    List<StoryboardShot> shots = storyboardService.generateAllVisuals(room, forceSvg);
                    List<Map<String, Object>> list = serializeShots(shots);
                    eventBus.publish(roomId, "storyboard_updated", Map.of("shots", list));
                    sendJson(exchange, 200, Map.of("shots", list));
                    return;
                }
                if ("POST".equals(method) && action.startsWith("storyboard/shots/") && action.endsWith("/upload-image")) {
                    String numStr = action.substring("storyboard/shots/".length(), action.length() - "/upload-image".length());
                    int shotNum = Integer.parseInt(numStr);
                    Map<String, String> q = parseQuery(exchange.getRequestURI().getRawQuery());
                    byte[] rawImg = readRawBytes(exchange);
                    StoryboardShot updatedShot = videoStudio.uploadShotImage(room, shotNum, rawImg, q.getOrDefault("ext", "png"));
                    sendJson(exchange, 200, Map.of("shot", updatedShot.toMap()));
                    return;
                }
                if ("POST".equals(method) && action.startsWith("storyboard/shots/") && action.endsWith("/generate-image")) {
                    String numStr = action.substring("storyboard/shots/".length(), action.length() - "/generate-image".length());
                    int shotNum = Integer.parseInt(numStr);
                    Map<String, Object> body = readJsonBodyOptional(exchange);
                    StoryboardShot updatedShot = storyboardService.generateShotVisual(
                            room, shotNum,
                            JsonCodec.asString(body.get("promptEn"), ""),
                            JsonCodec.asBoolean(body.get("forceDemoSvg"), false));
                    eventBus.publish(roomId, "storyboard_updated", Map.of("shots", serializeShots(room.getStoryboardShots())));
                    sendJson(exchange, 200, Map.of("shot", updatedShot.toMap()));
                    return;
                }
            }

            // Video Studio endpoints (Google Flow upload, Ingredients image upload, Muse Token generate, FFmpeg stitch)
            if (action.startsWith("video/")) {
                MeetingRoom room = requireRoom(roomId);
                if ("POST".equals(method) && action.startsWith("video/upload/")) {
                    int shotNum = Integer.parseInt(action.substring("video/upload/".length()));
                    Map<String, String> q = parseQuery(exchange.getRequestURI().getRawQuery());
                    byte[] rawVideo = readRawBytes(exchange);
                    StoryboardShot updatedShot = videoStudio.uploadShotVideo(room, shotNum, rawVideo,
                            q.getOrDefault("ext", "mp4"), q.getOrDefault("model", ""));
                    sendJson(exchange, 200, Map.of("shot", updatedShot.toMap()));
                    return;
                }
                if ("POST".equals(method) && action.startsWith("video/ingredients/") && action.endsWith("/upload")) {
                    String ingId = decodeSegment(action.substring("video/ingredients/".length(), action.length() - "/upload".length()));
                    Map<String, String> q = parseQuery(exchange.getRequestURI().getRawQuery());
                    byte[] rawImg = readRawBytes(exchange);
                    FlowIngredient updatedIng = videoStudio.uploadIngredientImage(room, ingId, rawImg, q.getOrDefault("ext", "png"));
                    sendJson(exchange, 200, Map.of("ingredient", updatedIng.toMap()));
                    return;
                }
                if ("POST".equals(method) && action.startsWith("video/shots/") && action.endsWith("/generate-muse")) {
                    String numStr = action.substring("video/shots/".length(), action.length() - "/generate-muse".length());
                    int shotNum = Integer.parseInt(numStr);
                    Map<String, Object> body = readJsonBodyOptional(exchange);
                    videoStudio.generateMuseVideoAsync(room, shotNum, JsonCodec.asString(body.get("videoPromptEn"), ""));
                    sendJson(exchange, 202, Map.of("started", true, "shotNumber", shotNum));
                    return;
                }
                if ("POST".equals(method) && action.startsWith("video/shots/") && action.endsWith("/generate-veo")) {
                    String numStr = action.substring("video/shots/".length(), action.length() - "/generate-veo".length());
                    int shotNum = Integer.parseInt(numStr);
                    Map<String, Object> body = readJsonBodyOptional(exchange);
                    videoStudio.generateVeoVideoAsync(room, shotNum, JsonCodec.asString(body.get("videoPromptEn"), ""));
                    sendJson(exchange, 202, Map.of("started", true, "shotNumber", shotNum, "engine", "VEO"));
                    return;
                }
                if ("POST".equals(method) && action.startsWith("video/shots/") && action.endsWith("/generate-animatic")) {
                    String numStr = action.substring("video/shots/".length(), action.length() - "/generate-animatic".length());
                    int shotNum = Integer.parseInt(numStr);
                    StoryboardShot updatedShot = videoStudio.generateAnimaticMp4FromShot(room, shotNum);
                    sendJson(exchange, 200, Map.of("shot", updatedShot.toMap()));
                    return;
                }
                if ("POST".equals(method) && "video/stitch".equals(action)) {
                    Map<String, Object> res = videoStudio.stitchFinalVideo(room);
                    sendJson(exchange, 200, res);
                    return;
                }
            }

            switch (action) {
                case "stream" -> {
                    if ("GET".equals(method)) { handleSseStream(exchange, roomId); return; }
                }
                case "run-all" -> {
                    if ("POST".equals(method)) {
                        orchestrator.startFullPipelineAsync(roomId);
                        sendJson(exchange, 202, Map.of("started", true, "mode", "full", "roomId", roomId));
                        return;
                    }
                }
                case "run-next" -> {
                    if ("POST".equals(method)) {
                        orchestrator.startNextStageAsync(roomId);
                        sendJson(exchange, 202, Map.of("started", true, "mode", "step", "roomId", roomId));
                        return;
                    }
                }
                case "rerun-stage" -> {
                    if ("POST".equals(method)) {
                        Map<String, Object> body = readJsonBody(exchange);
                        orchestrator.rerunStageAsync(roomId,
                                JsonCodec.asString(body.get("stageKey"), ""),
                                JsonCodec.asString(body.get("hostNote"), ""));
                        sendJson(exchange, 202, Map.of("started", true, "roomId", roomId));
                        return;
                    }
                }
                case "sync-stale" -> {
                    if ("POST".equals(method)) {
                        orchestrator.syncStaleStagesAsync(roomId);
                        sendJson(exchange, 202, Map.of("started", true, "mode", "sync-stale", "roomId", roomId));
                        return;
                    }
                }
                case "one-click" -> {
                    if ("POST".equals(method)) {
                        Map<String, Object> body = readJsonBodyOptional(exchange);
                        String videoScope = JsonCodec.asString(body.get("videoScope"), "TOP_2");
                        String videoEngine = JsonCodec.asString(body.get("videoEngine"), "AUTO");
                        boolean rerunMeeting = JsonCodec.asBoolean(body.get("rerunMeeting"), false);
                        oneClickService.startOneClickAsync(roomId, videoScope, videoEngine, rerunMeeting);
                        sendJson(exchange, 202, Map.of("started", true, "mode", "one-click", "roomId", roomId, "videoScope", videoScope));
                        return;
                    }
                }
                case "one-click/stop" -> {
                    if ("POST".equals(method)) {
                        oneClickService.stopOneClick(roomId);
                        sendJson(exchange, 200, Map.of("stopped", true, "roomId", roomId));
                        return;
                    }
                }
                case "stop" -> {
                    if ("POST".equals(method)) {
                        oneClickService.stopOneClick(roomId);
                        orchestrator.stopMeeting(roomId);
                        sendJson(exchange, 200, Map.of("stopped", true, "roomId", roomId));
                        return;
                    }
                }
                case "chat" -> {
                    if ("POST".equals(method)) {
                        Map<String, Object> body = readJsonBody(exchange);
                        orchestrator.sendHostChatAsync(roomId,
                                JsonCodec.asString(body.get("targetAgentId"), "auto"),
                                JsonCodec.asString(body.get("message"), ""));
                        sendJson(exchange, 202, Map.of("accepted", true, "roomId", roomId));
                        return;
                    }
                }
                case "audit" -> {
                    if ("POST".equals(method)) {
                        Map<String, Object> body = readJsonBody(exchange);
                        orchestrator.runCrossAuditAsync(roomId, JsonCodec.asString(body.get("auditType"), ""));
                        sendJson(exchange, 202, Map.of("accepted", true, "roomId", roomId));
                        return;
                    }
                }
                case "export" -> {
                    if ("GET".equals(method)) {
                        byte[] bytes = orchestrator.exportProductionBibleMarkdown(roomId).getBytes(StandardCharsets.UTF_8);
                        exchange.getResponseHeaders().set("Content-Type", "text/markdown; charset=utf-8");
                        exchange.getResponseHeaders().set("Content-Disposition",
                                "attachment; filename=\"Production-Bible-" + safeFile(roomId) + ".md\"");
                        exchange.sendResponseHeaders(200, bytes.length);
                        try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
                        return;
                    }
                }
                case "export/csv" -> {
                    if ("GET".equals(method)) {
                        byte[] bytes = orchestrator.exportShotListCsv(roomId).getBytes(StandardCharsets.UTF_8);
                        exchange.getResponseHeaders().set("Content-Type", "text/csv; charset=utf-8");
                        exchange.getResponseHeaders().set("Content-Disposition",
                                "attachment; filename=\"Shot-List-" + safeFile(roomId) + ".csv\"");
                        exchange.sendResponseHeaders(200, bytes.length);
                        try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
                        return;
                    }
                }
                case "export/print" -> {
                    if ("GET".equals(method)) {
                        byte[] bytes = orchestrator.exportPrintableHtml(roomId).getBytes(StandardCharsets.UTF_8);
                        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
                        exchange.sendResponseHeaders(200, bytes.length);
                        try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
                        return;
                    }
                }
                default -> {
                }
            }
        }

        sendJson(exchange, 404, Map.of("error", "Không tìm thấy endpoint: " + method + " " + path));
    }

    private void handleMediaRequest(HttpExchange exchange, String method, String path) throws IOException {
        String rest = path.substring("/api/media/".length());
        int slash = rest.indexOf('/');
        if (slash <= 0 || slash >= rest.length() - 1) {
            sendJson(exchange, 404, Map.of("error", "Đường dẫn media không hợp lệ."));
            return;
        }
        String roomId = decodeSegment(rest.substring(0, slash));
        String fileName = decodeSegment(rest.substring(slash + 1));
        Path file = storage.resolveMediaFile(roomId, fileName);
        if (file == null || !Files.isRegularFile(file)) {
            sendJson(exchange, 404, Map.of("error", "Không tìm thấy tệp media: " + fileName));
            return;
        }

        long totalLen = Files.size(file);
        exchange.getResponseHeaders().set("Content-Type", mediaContentType(fileName));
        exchange.getResponseHeaders().set("Accept-Ranges", "bytes");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");

        String rangeHeader = exchange.getRequestHeaders().getFirst("Range");
        if (rangeHeader != null && rangeHeader.startsWith("bytes=") && totalLen > 0) {
            String spec = rangeHeader.substring("bytes=".length()).split(",")[0].trim();
            long start = 0;
            long end = totalLen - 1;
            int dash = spec.indexOf('-');
            if (dash >= 0) {
                String startPart = spec.substring(0, dash).trim();
                String endPart = spec.substring(dash + 1).trim();
                if (!startPart.isEmpty()) start = Long.parseLong(startPart);
                if (!endPart.isEmpty()) end = Math.min(totalLen - 1, Long.parseLong(endPart));
            }
            if (start < 0 || start > end || start >= totalLen) {
                exchange.getResponseHeaders().set("Content-Range", "bytes */" + totalLen);
                exchange.sendResponseHeaders(416, -1);
                exchange.close();
                return;
            }
            long sliceLen = end - start + 1;
            exchange.getResponseHeaders().set("Content-Range", "bytes " + start + "-" + end + "/" + totalLen);
            if ("HEAD".equals(method)) {
                exchange.sendResponseHeaders(206, -1);
                exchange.close();
                return;
            }
            exchange.sendResponseHeaders(206, sliceLen);
            try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r");
                 OutputStream os = exchange.getResponseBody()) {
                raf.seek(start);
                byte[] buf = new byte[16384];
                long remaining = sliceLen;
                while (remaining > 0) {
                    int read = raf.read(buf, 0, (int) Math.min(buf.length, remaining));
                    if (read < 0) break;
                    os.write(buf, 0, read);
                    remaining -= read;
                }
            }
            return;
        }

        if ("HEAD".equals(method)) {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
            return;
        }
        byte[] allBytes = Files.readAllBytes(file);
        exchange.sendResponseHeaders(200, allBytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(allBytes);
        }
    }

    private void handleSseStream(HttpExchange exchange, String roomId) throws IOException {
        MeetingRoom room = storage.getRoom(roomId);
        if (room == null) {
            sendJson(exchange, 404, Map.of("error", "Không tìm thấy phòng họp: " + roomId));
            return;
        }
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.getResponseHeaders().set("Connection", "keep-alive");
        exchange.getResponseHeaders().set("X-Accel-Buffering", "no");
        exchange.sendResponseHeaders(200, 0);

        OutputStream os = exchange.getResponseBody();
        SseEventBus.SseClient client = eventBus.subscribe(roomId, os);
        try {
            while (!client.isClosed()) {
                Thread.sleep(1000);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            eventBus.unsubscribe(roomId, client);
        }
    }

    private Map<String, Object> buildBootstrapPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("agents", serializeAgents(storage.getAllAgents()));

        List<Map<String, Object>> stages = new ArrayList<>();
        for (PipelineStage st : PipelineStage.values()) stages.add(st.toMap());
        payload.put("pipelineStages", stages);
        payload.put("rooms", serializeRoomSummaries());
        payload.put("config", storage.getLlmConfig().toMap(true));
        payload.put("videoConfig", storage.getVideoConfig().toMap(true));
        payload.put("ffmpegAvailable", videoStudio.detectFfmpegExecutable() != null);
        payload.put("aiStudioUrl", AiStudioBridgeService.AI_STUDIO_NEW_CHAT_URL);
        payload.put("googleFlowUrl", storage.getVideoConfig().getFlowProjectUrl());
        return payload;
    }

    private MeetingRoom requireRoom(String roomId) {
        MeetingRoom r = storage.getRoom(roomId);
        if (r == null) throw new IllegalArgumentException("Không tìm thấy phòng họp: " + roomId);
        return r;
    }

    private List<Map<String, Object>> serializeAgents(List<AgentRole> agents) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (AgentRole a : agents) out.add(a.toMap());
        return out;
    }

    private List<Map<String, Object>> serializeShots(List<StoryboardShot> shots) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (StoryboardShot s : shots) out.add(s.toMap());
        return out;
    }

    private List<Map<String, Object>> serializeIngredients(List<FlowIngredient> ings) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (FlowIngredient i : ings) out.add(i.toMap());
        return out;
    }

    private List<Map<String, Object>> serializeRoomSummaries() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (MeetingRoom r : storage.listRooms()) {
            Map<String, Object> summary = r.toSummaryMap();
            summary.put("running", orchestrator.isRoomRunning(r.getId()) || oneClickService.isOneClickRunning(r.getId()));
            out.add(summary);
        }
        return out;
    }

    private static String mediaContentType(String fileName) {
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".webm")) return "video/webm";
        if (lower.endsWith(".mov")) return "video/quicktime";
        if (lower.endsWith(".svg")) return "image/svg+xml; charset=utf-8";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        return "application/octet-stream";
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> out = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) return out;
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                out.put(decodeSegment(pair.substring(0, eq)), decodeSegment(pair.substring(eq + 1)));
            }
        }
        return out;
    }

    private static byte[] readRawBytes(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            return is.readAllBytes();
        }
    }

    private static String safeFile(String id) {
        return id.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static Map<String, Object> readJsonBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            String raw = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            if (raw.isBlank()) throw new IllegalArgumentException("Body JSON không được để trống.");
            return JsonCodec.parseObject(raw);
        }
    }

    private static Map<String, Object> readJsonBodyOptional(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            String raw = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            if (raw.isBlank()) return new LinkedHashMap<>();
            return JsonCodec.parseObject(raw);
        }
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] bytes = JsonCodec.stringify(payload).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
    }

    private static void addCorsHeaders(HttpExchange exchange) {
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, Authorization, Range");
    }

    private static String decodeSegment(String s) {
        return URLDecoder.decode(s, StandardCharsets.UTF_8);
    }
}
