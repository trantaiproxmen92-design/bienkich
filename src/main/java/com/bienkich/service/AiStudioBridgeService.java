package com.bienkich.service;

import com.bienkich.model.AgentRole;
import com.bienkich.model.DeliverableVersion;
import com.bienkich.model.MeetingMessage;
import com.bienkich.model.MeetingRoom;
import com.bienkich.model.PipelineStage;
import com.bienkich.model.StageDeliverable;
import com.bienkich.repository.StorageRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Orchestrates the semi-automatic Google AI Studio Web Bridge (https://aistudio.google.com/prompts/new_chat).
 * Packages exact role-separated prompts + upstream handoff context for 1-click Copy & Open,
 * and ingests pasted responses from Google AI Studio back into versioned deliverables,
 * debate threads, Google Flow Ingredients, and Storyboard Shot Cards.
 */
public class AiStudioBridgeService {

    public static final String AI_STUDIO_NEW_CHAT_URL = "https://aistudio.google.com/prompts/new_chat";

    private final StorageRepository storage;
    private final StoryboardService storyboardService;
    private final SseEventBus eventBus;

    public AiStudioBridgeService(StorageRepository storage,
                                 StoryboardService storyboardService,
                                 SseEventBus eventBus) {
        this.storage = storage;
        this.storyboardService = storyboardService;
        this.eventBus = eventBus;
    }

    /**
     * Computes the next recommended turn (or builds a packet for any user-selected stage/agent/turnType)
     * and returns 3 ready-to-copy prompt strings: combinedPrompt, systemPrompt, and handoffPrompt.
     */
    public Map<String, Object> buildPacket(MeetingRoom room,
                                           String requestedStageKey,
                                           String requestedAgentId,
                                           String requestedTurnType,
                                           String hostNote) {
        List<Map<String, Object>> suggestedTurns = computePendingTurns(room);

        String stageKey = requestedStageKey;
        String agentId = requestedAgentId;
        String turnType = requestedTurnType;

        if ((stageKey == null || stageKey.isBlank()) && (agentId == null || agentId.isBlank())) {
            if (!suggestedTurns.isEmpty()) {
                Map<String, Object> first = suggestedTurns.get(0);
                stageKey = String.valueOf(first.get("stageKey"));
                agentId = String.valueOf(first.get("agentId"));
                turnType = String.valueOf(first.get("turnType"));
            } else {
                stageKey = "discussion";
                agentId = "director";
                turnType = "DISCUSSION";
            }
        }

        PipelineStage stage = PipelineStage.byKey(stageKey);
        if (agentId == null || agentId.isBlank()) {
            agentId = (stage != null && !stage.getAgentIds().isEmpty()) ? stage.getAgentIds().get(0) : "director";
        }
        AgentRole agent = storage.getAgent(agentId);
        if (agent == null) {
            agent = storage.getAgent("director");
        }
        if (turnType == null || turnType.isBlank()) {
            turnType = (stage == null) ? "DISCUSSION" : "DRAFT";
        }
        turnType = turnType.toUpperCase();

        String systemPrompt = buildStrictSystemPrompt(agent);
        String handoffPrompt = buildTurnHandoffPrompt(room, agent, stage, turnType, hostNote);
        String combinedPrompt = buildCombinedSinglePastePrompt(agent, systemPrompt, handoffPrompt);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("aiStudioUrl", AI_STUDIO_NEW_CHAT_URL);
        out.put("stageKey", stage != null ? stage.getKey() : "discussion");
        out.put("stageLabel", stage != null ? stage.getLabel() : "Trao đổi / Phản biện trực tiếp");
        out.put("agentId", agent.getId());
        out.put("agentName", agent.getName());
        out.put("agentSubtitle", agent.getEnglishTitle());
        out.put("agentColor", agent.getColor());
        out.put("agentBadge", agent.getBadgeText());
        out.put("turnType", turnType);
        out.put("turnLabel", turnLabelFor(turnType, stage));
        out.put("allDone", suggestedTurns.isEmpty());
        out.put("pendingTurns", suggestedTurns);
        out.put("combinedPrompt", combinedPrompt);
        out.put("systemPrompt", systemPrompt);
        out.put("handoffPrompt", handoffPrompt);
        out.put("estimatedTokens", LlmClientService.estimateTokens(combinedPrompt));
        return out;
    }

    /**
     * Ingests the response copied by the user from Google AI Studio web chat, saves it into
     * the meeting room transcript + versioned StageDeliverable, advances pipeline state,
     * and auto-extracts Google Flow Ingredients & Storyboard Shots when appropriate.
     */
    public Map<String, Object> submitPastedResponse(MeetingRoom room,
                                                    String stageKey,
                                                    String agentId,
                                                    String turnType,
                                                    String pastedContent,
                                                    String hostNote) {
        if (pastedContent == null || pastedContent.isBlank()) {
            throw new IllegalArgumentException("Vui lòng dán nội dung câu trả lời từ Google AI Studio trước khi lưu.");
        }
        AgentRole agent = storage.getAgent(agentId);
        if (agent == null) {
            throw new IllegalArgumentException("Không tìm thấy vai trò AI: " + agentId);
        }
        PipelineStage stage = PipelineStage.byKey(stageKey);
        String normalizedTurn = (turnType == null || turnType.isBlank())
                ? (stage != null ? "DRAFT" : "DISCUSSION")
                : turnType.trim().toUpperCase();

        String now = Instant.now().toString();
        String trimmedContent = pastedContent.trim();
        int outTokens = LlmClientService.estimateTokens(trimmedContent);

        MeetingMessage msg = new MeetingMessage();
        msg.setId("msg-" + UUID.randomUUID().toString().substring(0, 8));
        msg.setSenderType("AGENT");
        msg.setAgentId(agent.getId());
        msg.setSenderName(agent.getName());
        msg.setSenderSubtitle(agent.getEnglishTitle());
        msg.setColor(agent.getColor());
        msg.setBadgeText(agent.getBadgeText());
        msg.setStageKey(stage != null ? stage.getKey() : "discussion");
        msg.setStageLabel(turnStageLabel(normalizedTurn, stage));
        msg.setMessageRoleTag(normalizedTurn);
        msg.setContent(trimmedContent);
        msg.setCreatedAt(now);
        msg.setProviderUsed("Google AI Studio Web");
        msg.setDurationMs(0L);
        msg.setEstimatedInputTokens(0);
        msg.setEstimatedOutputTokens(outTokens);

        StageDeliverable updatedDel = null;
        synchronized (room) {
            if (hostNote != null && !hostNote.isBlank() && "DISCUSSION".equals(normalizedTurn)) {
                MeetingMessage hostMsg = new MeetingMessage();
                hostMsg.setId("msg-" + UUID.randomUUID().toString().substring(0, 8));
                hostMsg.setSenderType("USER");
                hostMsg.setSenderName("Chủ tọa (Bạn)");
                hostMsg.setSenderSubtitle("Gửi qua Google AI Studio");
                hostMsg.setColor("#E2E8F0");
                hostMsg.setBadgeText("BẠN");
                hostMsg.setStageKey("discussion");
                hostMsg.setStageLabel("Gửi tới: " + agent.getName());
                hostMsg.setTargetAgentId(agent.getId());
                hostMsg.setMessageRoleTag("DISCUSSION");
                hostMsg.setContent(hostNote.trim());
                hostMsg.setCreatedAt(now);
                hostMsg.setProviderUsed("USER");
                room.getMessages().add(hostMsg);
                eventBus.publish(room.getId(), "message_added", hostMsg.toMap());
            }

            if (stage != null && ("DRAFT".equals(normalizedTurn) || "REVISION".equals(normalizedTurn))
                    && stage.getAgentIds().contains(agent.getId())) {
                String delKey = StageDeliverable.makeKey(stage.getKey(), agent.getId());
                StageDeliverable del = room.getDeliverables().computeIfAbsent(delKey, k -> {
                    StageDeliverable sd = new StageDeliverable();
                    sd.setKey(k);
                    sd.setStageKey(stage.getKey());
                    sd.setStageLabel(stage.getLabel());
                    sd.setAgentId(agent.getId());
                    sd.setAgentName(agent.getName());
                    sd.setColor(agent.getColor());
                    return sd;
                });
                String suffix = "REVISION".equals(normalizedTurn)
                        ? "Sau phản biện (AI Studio)"
                        : (del.getVersions().isEmpty() ? "AI Studio Web" : "Cập nhật (AI Studio)");
                DeliverableVersion ver = del.addVersion(normalizedTurn, suffix, agent.getName(), trimmedContent, now);
                del.setApproved(!room.isPauseForApproval());
                del.setStale(false);
                msg.setDeliverableKey(delKey);
                msg.setVersionNumber(ver.getVersion());
                updatedDel = del;

                // Check if all agents of this stage now have deliverables
                boolean allStageAgentsDone = true;
                for (String reqAid : stage.getAgentIds()) {
                    StageDeliverable d = room.getDeliverables().get(StageDeliverable.makeKey(stage.getKey(), reqAid));
                    if (d == null || d.getActiveContent().isBlank() || d.isStale()) {
                        allStageAgentsDone = false;
                        break;
                    }
                }
                if (allStageAgentsDone) {
                    boolean needsDebateFirst = room.isAutoDebateEnabled()
                            && isCoreDebateStage(stage)
                            && "DRAFT".equals(normalizedTurn)
                            && del.getVersions().size() == 1;

                    if (!needsDebateFirst) {
                        String newStatus = (room.isPauseForApproval() && stage.getIndex() < PipelineStage.values().length - 1)
                                ? "AWAITING_APPROVAL" : "DONE";
                        room.getStageStatuses().put(stage.getKey(), newStatus);
                        if (room.getNextStageIndex() <= stage.getIndex()) {
                            room.setNextStageIndex(stage.getIndex() + 1);
                        }
                        markDownstreamStaleIfAlreadyDone(room, stage);
                        eventBus.publish(room.getId(), "stage_updated", Map.of(
                                "stageKey", stage.getKey(),
                                "status", newStatus,
                                "parallel", stage.isParallel(),
                                "agentIds", stage.getAgentIds()
                        ));
                    }
                }
            }

            room.addUsage(0, outTokens, 0L);
            room.getMessages().add(msg);
            recomputeRoomStatus(room);
            room.setUpdatedAt(now);
            storage.saveRoom(room);
        }

        eventBus.publish(room.getId(), "message_added", msg.toMap());
        if (updatedDel != null) {
            eventBus.publish(room.getId(), "deliverable_updated", updatedDel.toMap());
        }
        eventBus.publish(room.getId(), "usage_updated", room.usageStatsMap());

        // Auto-extract Flow Ingredients after Stage 2, and Storyboard Shots + Flow Video Prompts after Stage 5!
        if (stage == PipelineStage.STAGE_2_WORLD_AND_CHARACTER) {
            try {
                storyboardService.extractFlowIngredients(room);
                eventBus.publish(room.getId(), "ingredients_updated", Map.of("ingredients", serializeIngredients(room)));
            } catch (Exception ignored) {
            }
        } else if (stage == PipelineStage.STAGE_5_STORYBOARD_DOP) {
            try {
                storyboardService.extractAndBuildPrompts(room, false);
                eventBus.publish(room.getId(), "storyboard_updated", Map.of("shots", serializeShots(room)));
                eventBus.publish(room.getId(), "ingredients_updated", Map.of("ingredients", serializeIngredients(room)));
            } catch (Exception ignored) {
            }
        }

        eventBus.publish(room.getId(), "room_updated", room.toSummaryMap());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("message", msg.toMap());
        if (updatedDel != null) result.put("deliverable", updatedDel.toMap());
        result.put("nextPacket", buildPacket(room, "", "", "", ""));
        return result;
    }

    /**
     * Builds a single One-Click Master Prompt covering all 7 role-separated AI agents
     * so the user can paste ONCE into Google AI Studio (aistudio.google.com/prompts/new_chat)
     * and paste back the full structured response to auto-populate all 7 stages + Flow Ingredients + Shot List!
     */
    public Map<String, Object> buildMasterPacket(MeetingRoom room, String hostNote) {
        StringBuilder sb = new StringBuilder();
        sb.append("# PHÒNG HỌP 7 AI LÀM PHIM — CHẠY TRỌN 7 CHẶNG TRONG 1 LƯỢT (CHIA ROLE RẠCH RÒI)\n\n");
        sb.append("Hãy đóng vai lần lượt 7 chuyên gia độc lập dưới đây. Mỗi vai trò chỉ làm đúng phạm vi chuyên môn, KHÔNG lấn sân.\n");
        sb.append("BẮT BUỘC giữ nguyên chính xác 8 dòng tiêu đề phân tách `=== [STAGE_...] ===` để hệ thống tự tách hồ sơ sang Google Flow!\n\n");
        sb.append("## THÔNG TIN DỰ ÁN\n");
        sb.append("- **Tên dự án:** ").append(room.getTitle()).append("\n");
        sb.append("- **Chủ đề / Ý tưởng:** ").append(room.getPremise()).append("\n");
        sb.append("- **Thời lượng mục tiêu:** ").append(orDefault(room.getTargetDuration(), "Đạo diễn tự đề xuất tối ưu")).append("\n");
        sb.append("- **Khán giả mục tiêu:** ").append(orDefault(room.getTargetAudience(), "Đạo diễn tự xác định")).append("\n");
        sb.append("- **Quy mô / Ngân sách:** ").append(orDefault(room.getProductionScale(), "Tinh gọn, khả thi cao")).append("\n");
        if (room.getAttachedReferenceText() != null && !room.getAttachedReferenceText().isBlank()) {
            sb.append("- **Tài liệu đính kèm:**\n").append(room.getAttachedReferenceText()).append("\n");
        }
        if (hostNote != null && !hostNote.isBlank()) {
            sb.append("- **Chỉ đạo bổ sung của Chủ tọa:** ").append(hostNote.trim()).append("\n");
        }
        sb.append("\n## YÊU CẦU ĐẦU RA (BẮT BUỘC ĐÚNG 8 KHỐI SAU)\n\n");
        sb.append("=== [STAGE_1: director] ===\n");
        sb.append("(Đạo diễn & Sản xuất: Logline, Thông điệp lõi, Visual Tone, Nhịp độ, cấu trúc 3 hồi & phân công 6 tổ)\n\n");
        sb.append("=== [STAGE_2A: character] ===\n");
        sb.append("(Nhân vật & Tâm lý: Hồ sơ Nhân vật chính — ngoại hình, trang phục chi tiết, vết xước tâm lý, hành vi nhỏ; KHÔNG viết thoại)\n\n");
        sb.append("=== [STAGE_2B: art] ===\n");
        sb.append("(Bối cảnh & Mỹ thuật: Không gian chính, bảng màu mã #HEX cụ thể cho 3 hồi, Hero Props biểu tượng & Phục trang — làm chuẩn Google Flow Ingredients; KHÔNG ghi góc máy)\n\n");
        sb.append("=== [STAGE_3: screenwriter] ===\n");
        sb.append("(Biên kịch & Thoại: Kịch bản chuẩn điện ảnh chia cảnh rõ ràng, hành động giàu subtext, thoại tinh gọn tự nhiên)\n\n");
        sb.append("=== [STAGE_4: audio_script] ===\n");
        sb.append("(Biên kịch & Âm thanh Tiền kỳ: Lời bình VO 130–150 từ/phút nếu cần, Sonic Motifs và thẻ `[AMB]` `[SFX]` `[MUSIC]` `[SILENCE]` khớp từng cảnh)\n\n");
        sb.append("=== [STAGE_5: cinematographer] ===\n");
        sb.append("(Storyboard & Quay phim DOP: BẮT BUỘC xuất bảng Markdown Shot List đúng 6 cột: `| Shot | Cỡ cảnh & Góc máy | Chuyển động máy & Ống kính | Hành động & Blocking trong khung | Ánh sáng & Tâm trạng | Thời lượng |` gồm 6–8 Shot liên kết mạch lạc để đưa thẳng sang Google Flow)\n\n");
        sb.append("=== [STAGE_6: editor] ===\n");
        sb.append("(Dựng phim & Âm thanh Hậu kỳ: Nhịp cắt Pacing, J-Cut/L-Cut, EQ/Ducking âm thanh & cảnh báo lỗi khó dựng nếu có)\n\n");
        sb.append("=== [STAGE_7: director] ===\n");
        sb.append("(Tổng duyệt Đạo diễn: Rà soát tính nhất quán 6 tổ, điểm nổi bật nhất và lệnh CHỐT BẤM MÁY / GREENLIT)\n");

        String masterPrompt = sb.toString();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("aiStudioUrl", AI_STUDIO_NEW_CHAT_URL);
        out.put("masterPrompt", masterPrompt);
        out.put("estimatedTokens", LlmClientService.estimateTokens(masterPrompt));
        return out;
    }

    /**
     * Parses a full 7-AI response pasted once from Google AI Studio, populates all matched stages,
     * auto-extracts Google Flow Ingredients (Nano Banana 3) + Shot List (Veo 3.1 Lite / Omni 1.2)
     * and generates 16:9 preview SVG frames so the Video Studio tab is immediately populated!
     */
    public Map<String, Object> submitMasterBundle(MeetingRoom room, String pastedBundle) {
        if (pastedBundle == null || pastedBundle.isBlank()) {
            throw new IllegalArgumentException("Vui lòng dán kết quả 7 AI từ Google AI Studio trước khi tách hồ sơ.");
        }
        String normalized = pastedBundle.replace("\r\n", "\n").trim();

        record SlotDef(String markerRegex, PipelineStage stage, String agentId) {}
        List<SlotDef> slots = List.of(
                new SlotDef("(?im)^\\s*(?:[#*`>\\-\\s]*)(?:===\\s*\\[?STAGE_1\\b[^\\n]*|CHẶNG\\s*1\\b[^\\n]*)", PipelineStage.STAGE_1_DIRECTOR_VISION, "director"),
                new SlotDef("(?im)^\\s*(?:[#*`>\\-\\s]*)(?:===\\s*\\[?STAGE_2A\\b[^\\n]*|CHẶNG\\s*2A\\b[^\\n]*|2A[.:\\-\\s]+.*NHÂN\\s*VẬT[^\\n]*)", PipelineStage.STAGE_2_WORLD_AND_CHARACTER, "character"),
                new SlotDef("(?im)^\\s*(?:[#*`>\\-\\s]*)(?:===\\s*\\[?STAGE_2B\\b[^\\n]*|CHẶNG\\s*2B\\b[^\\n]*|2B[.:\\-\\s]+.*(?:BỐI\\s*CẢNH|MỸ\\s*THUẬT)[^\\n]*)", PipelineStage.STAGE_2_WORLD_AND_CHARACTER, "art"),
                new SlotDef("(?im)^\\s*(?:[#*`>\\-\\s]*)(?:===\\s*\\[?STAGE_3\\b[^\\n]*|CHẶNG\\s*3\\b[^\\n]*)", PipelineStage.STAGE_3_SCREENPLAY_DIALOGUE, "screenwriter"),
                new SlotDef("(?im)^\\s*(?:[#*`>\\-\\s]*)(?:===\\s*\\[?STAGE_4\\b[^\\n]*|CHẶNG\\s*4\\b[^\\n]*)", PipelineStage.STAGE_4_AUDIO_SCRIPT, "audio_script"),
                new SlotDef("(?im)^\\s*(?:[#*`>\\-\\s]*)(?:===\\s*\\[?STAGE_5\\b[^\\n]*|CHẶNG\\s*5\\b[^\\n]*)", PipelineStage.STAGE_5_STORYBOARD_DOP, "cinematographer"),
                new SlotDef("(?im)^\\s*(?:[#*`>\\-\\s]*)(?:===\\s*\\[?STAGE_6\\b[^\\n]*|CHẶNG\\s*6\\b[^\\n]*)", PipelineStage.STAGE_6_POST_EDIT_SOUND, "editor"),
                new SlotDef("(?im)^\\s*(?:[#*`>\\-\\s]*)(?:===\\s*\\[?STAGE_7\\b[^\\n]*|CHẶNG\\s*7\\b[^\\n]*)", PipelineStage.STAGE_7_DIRECTOR_SIGNOFF, "director")
        );

        record Hit(int start, int contentStart, SlotDef slot) {}
        List<Hit> hits = new ArrayList<>();
        for (SlotDef slot : slots) {
            var m = java.util.regex.Pattern.compile(slot.markerRegex()).matcher(normalized);
            if (m.find()) {
                hits.add(new Hit(m.start(), m.end(), slot));
            }
        }
        hits.sort(java.util.Comparator.comparingInt(Hit::start));

        if (hits.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy các mốc phân tách `=== [STAGE_1: director] ===` ... `=== [STAGE_7: director] ===` trong đoạn vừa dán. Hãy dùng nút '📋 Copy Master Prompt 7 AI' hoặc chuyển sang tab '🎯 Từng chặng lẻ'.");
        }

        String now = Instant.now().toString();
        int importedCount = 0;
        List<String> importedStages = new ArrayList<>();

        synchronized (room) {
            for (int i = 0; i < hits.size(); i++) {
                Hit h = hits.get(i);
                int endIdx = (i + 1 < hits.size()) ? hits.get(i + 1).start() : normalized.length();
                String sectionText = normalized.substring(h.contentStart(), endIdx).trim();
                if (sectionText.isBlank()) continue;

                PipelineStage stage = h.slot().stage();
                AgentRole agent = storage.getAgent(h.slot().agentId());
                if (agent == null) continue;

                String delKey = StageDeliverable.makeKey(stage.getKey(), agent.getId());
                StageDeliverable del = room.getDeliverables().computeIfAbsent(delKey, k -> {
                    StageDeliverable sd = new StageDeliverable();
                    sd.setKey(k);
                    sd.setStageKey(stage.getKey());
                    sd.setStageLabel(stage.getLabel());
                    sd.setAgentId(agent.getId());
                    sd.setAgentName(agent.getName());
                    sd.setColor(agent.getColor());
                    return sd;
                });
                DeliverableVersion ver = del.addVersion("DRAFT", "AI Studio (1-lượt)", agent.getName(), sectionText, now);
                del.setApproved(true);
                del.setStale(false);

                MeetingMessage msg = new MeetingMessage();
                msg.setId("msg-" + UUID.randomUUID().toString().substring(0, 8));
                msg.setSenderType("AGENT");
                msg.setAgentId(agent.getId());
                msg.setSenderName(agent.getName());
                msg.setSenderSubtitle(agent.getEnglishTitle());
                msg.setColor(agent.getColor());
                msg.setBadgeText(agent.getBadgeText());
                msg.setStageKey(stage.getKey());
                msg.setStageLabel(stage.getLabel());
                msg.setDeliverableKey(delKey);
                msg.setMessageRoleTag("DRAFT");
                msg.setVersionNumber(ver.getVersion());
                msg.setContent(sectionText);
                msg.setCreatedAt(now);
                msg.setProviderUsed("Google AI Studio Web");
                int outTokens = LlmClientService.estimateTokens(sectionText);
                msg.setEstimatedOutputTokens(outTokens);

                room.addUsage(0, outTokens, 0L);
                room.getMessages().add(msg);
                room.getStageStatuses().put(stage.getKey(), "DONE");
                if (room.getNextStageIndex() <= stage.getIndex()) {
                    room.setNextStageIndex(stage.getIndex() + 1);
                }
                importedCount++;
                importedStages.add(stage.getKey());

                eventBus.publish(room.getId(), "message_added", msg.toMap());
                eventBus.publish(room.getId(), "deliverable_updated", del.toMap());
                eventBus.publish(room.getId(), "stage_updated", Map.of(
                        "stageKey", stage.getKey(),
                        "status", "DONE",
                        "parallel", stage.isParallel(),
                        "agentIds", stage.getAgentIds()
                ));
            }
            recomputeRoomStatus(room);
            room.setUpdatedAt(now);
            storage.saveRoom(room);
        }

        // Auto-extract Flow Ingredients + Storyboard Shot List + 16:9 SVG preview frames
        try {
            if (room.getDeliverables().containsKey(StageDeliverable.makeKey(PipelineStage.STAGE_5_STORYBOARD_DOP.getKey(), "cinematographer"))) {
                storyboardService.extractAndBuildPrompts(room, false);
                storyboardService.generateAllVisuals(room, true);
            } else if (room.getDeliverables().containsKey(StageDeliverable.makeKey(PipelineStage.STAGE_2_WORLD_AND_CHARACTER.getKey(), "art"))) {
                storyboardService.extractFlowIngredients(room);
            }
            eventBus.publish(room.getId(), "storyboard_updated", Map.of("shots", serializeShots(room)));
            eventBus.publish(room.getId(), "ingredients_updated", Map.of("ingredients", serializeIngredients(room)));
        } catch (Exception ignored) {
        }

        eventBus.publish(room.getId(), "usage_updated", room.usageStatsMap());
        eventBus.publish(room.getId(), "room_updated", room.toSummaryMap());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("importedSections", importedCount);
        out.put("importedStages", importedStages);
        out.put("shotsCount", room.getStoryboardShots().size());
        out.put("ingredientsCount", room.getFlowIngredients().size());
        out.put("nextPacket", buildPacket(room, "", "", "", ""));
        return out;
    }

    private static String orDefault(String val, String def) {
        return (val == null || val.isBlank()) ? def : val.trim();
    }

    /**
     * Scans the 7-stage pipeline and returns the ordered list of actionable turns right now
     * (supporting Parallel Stage 2 and Auto-Debate Critique -> Arbitration -> v2 Revision on Stages 3 & 5).
     */
    private List<Map<String, Object>> computePendingTurns(MeetingRoom room) {
        List<Map<String, Object>> turns = new ArrayList<>();
        for (PipelineStage stage : PipelineStage.values()) {
            String st = room.getStageStatuses().getOrDefault(stage.getKey(), "PENDING");
            if ("DONE".equals(st)) continue;

            if ("STALE".equals(st)) {
                for (String aid : stage.getAgentIds()) {
                    turns.add(makeTurnOption(stage, aid, "DRAFT", "🔄 Đồng bộ lại " + agentName(aid)));
                }
                return turns;
            }

            // Check missing draft agents in this stage
            List<String> missingDrafts = new ArrayList<>();
            for (String aid : stage.getAgentIds()) {
                StageDeliverable del = room.getDeliverables().get(StageDeliverable.makeKey(stage.getKey(), aid));
                if (del == null || del.getActiveContent().isBlank()) {
                    missingDrafts.add(aid);
                }
            }
            if (!missingDrafts.isEmpty()) {
                for (String aid : missingDrafts) {
                    turns.add(makeTurnOption(stage, aid, "DRAFT",
                            stage.isParallel() ? ("⚡ Song song: " + agentName(aid)) : ("Bản nháp v1 — " + agentName(aid))));
                }
                return turns;
            }

            // If autoDebateEnabled on Stages 3 & 5 and only v1 exists, queue Critique -> Arbitration -> v2!
            if (room.isAutoDebateEnabled() && isCoreDebateStage(stage)) {
                String authorId = stage.getAgentIds().get(0);
                StageDeliverable del = room.getDeliverables().get(StageDeliverable.makeKey(stage.getKey(), authorId));
                if (del != null && del.getVersions().size() == 1) {
                    List<String> critics = getCriticsForStage(stage);
                    for (String criticId : critics) {
                        if (!hasStageCritiqueFrom(room, stage.getKey(), criticId)) {
                            String tType = "director".equals(criticId) ? "ARBITRATION" : "CRITIQUE";
                            String lbl = "director".equals(criticId)
                                    ? "⚖ Đạo diễn phân xử"
                                    : ("⚔ Phản biện: " + agentName(criticId));
                            turns.add(makeTurnOption(stage, criticId, tType, lbl));
                            return turns;
                        }
                    }
                    // All critics done -> Author v2 revision!
                    turns.add(makeTurnOption(stage, authorId, "REVISION", "✨ Hoàn thiện v2 — " + agentName(authorId)));
                    return turns;
                }
            }
        }
        return turns;
    }

    private boolean hasStageCritiqueFrom(MeetingRoom room, String stageKey, String criticId) {
        for (MeetingMessage m : room.getMessages()) {
            if (stageKey.equals(m.getStageKey()) && criticId.equals(m.getAgentId())
                    && ("CRITIQUE".equals(m.getMessageRoleTag()) || "ARBITRATION".equals(m.getMessageRoleTag()))) {
                return true;
            }
        }
        return false;
    }

    private Map<String, Object> makeTurnOption(PipelineStage stage, String agentId, String turnType, String label) {
        AgentRole a = storage.getAgent(agentId);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("stageKey", stage.getKey());
        m.put("stageLabel", stage.getLabel());
        m.put("agentId", agentId);
        m.put("agentName", a != null ? a.getName() : agentId);
        m.put("color", a != null ? a.getColor() : "#f59e0b");
        m.put("badgeText", a != null ? a.getBadgeText() : "AI");
        m.put("turnType", turnType);
        m.put("label", label);
        return m;
    }

    private String buildStrictSystemPrompt(AgentRole agent) {
        StringBuilder sb = new StringBuilder();
        sb.append(agent.getSystemPrompt()).append("\n\n");
        sb.append("# NGUYÊN TẮC PHÒNG HỌP 7 AI (CHIA ROLE RẠCH RÒI)\n");
        sb.append("Bạn đang ngồi họp chung phòng với 6 chuyên gia khác:\n");
        for (AgentRole peer : storage.getAllAgents()) {
            sb.append("- ").append(peer.getName()).append(" (").append(peer.getDepartment()).append(")");
            if (peer.getId().equals(agent.getId())) sb.append("  <-- VAI TRÒ CỦA BẠN");
            sb.append("\n");
        }
        sb.append("\nQUY TẮC TUYỆT ĐỐI:\n");
        sb.append("1. Chỉ thực hiện đúng phần việc của [").append(agent.getName()).append("], KHÔNG lấn sân sang đầu việc của 6 tổ còn lại.\n");
        sb.append("2. Trả lời trực tiếp bằng tiếng Việt định dạng Markdown chuẩn theo ĐỊNH DẠNG ĐẦU RA của bạn (không viết lời chào rườm rà mở đầu).");
        return sb.toString();
    }

    private String buildTurnHandoffPrompt(MeetingRoom room, AgentRole agent, PipelineStage stage, String turnType, String hostNote) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== THÔNG TIN DỰ ÁN PHIM ===\n");
        sb.append("- Tên dự án: ").append(room.getTitle()).append("\n");
        sb.append("- Đề bài đầu vào: ").append(room.getPremise()).append("\n");
        sb.append("- Thời lượng mục tiêu: ").append(orUnspecified(room.getTargetDuration())).append("\n");
        sb.append("- Khán giả mục tiêu: ").append(orUnspecified(room.getTargetAudience())).append("\n");
        sb.append("- Quy mô / Ngân sách: ").append(orUnspecified(room.getProductionScale())).append("\n\n");

        if (stage != null && ("CRITIQUE".equals(turnType) || "ARBITRATION".equals(turnType))) {
            String authorId = stage.getAgentIds().get(0);
            StageDeliverable draftDel = room.getDeliverables().get(StageDeliverable.makeKey(stage.getKey(), authorId));
            if (draftDel != null) {
                sb.append("=== BẢN NHÁP CẦN PHẢN BIỆN CỦA [").append(draftDel.getAgentName()).append("] ===\n");
                sb.append(draftDel.getActiveContent()).append("\n\n");
            }
            for (MeetingMessage m : room.getMessages()) {
                if (stage.getKey().equals(m.getStageKey()) && "CRITIQUE".equals(m.getMessageRoleTag())) {
                    sb.append("=== PHẢN BIỆN TRƯỚC ĐÓ TỪ [").append(m.getSenderName()).append("] ===\n");
                    sb.append(m.getContent()).append("\n\n");
                }
            }
            sb.append("=== NHIỆM VỤ LƯỢT PHẢN BIỆN NÀY ===\n");
            if ("ARBITRATION".equals(turnType)) {
                sb.append("Với vai trò Đạo diễn & Sản xuất, hãy phân xử ngắn gọn: chốt điểm cần giữ nguyên và 2–3 điểm bắt buộc chỉnh ở bản v2, không viết thay tổ chuyên môn.");
            } else {
                sb.append("Với vai trò ").append(agent.getName()).append(", hãy phản biện sắc bén tối đa 3 điểm cụ thể trên bản nháp trên đúng phạm vi chuyên môn của bạn, không lấn sân viết thay.");
            }
        } else if (stage != null && "REVISION".equals(turnType)) {
            appendUpstreamDeliverables(sb, room, stage);
            StageDeliverable draftDel = room.getDeliverables().get(StageDeliverable.makeKey(stage.getKey(), agent.getId()));
            if (draftDel != null) {
                sb.append("=== BẢN NHÁP v1 TRƯỚC ĐÓ CỦA BẠN ===\n").append(draftDel.getActiveContent()).append("\n\n");
            }
            sb.append("=== PHẢN BIỆN & PHÂN XỬ CẦN TIẾP THU ===\n");
            for (MeetingMessage m : room.getMessages()) {
                if (stage.getKey().equals(m.getStageKey())
                        && ("CRITIQUE".equals(m.getMessageRoleTag()) || "ARBITRATION".equals(m.getMessageRoleTag()))) {
                    sb.append("--- [").append(m.getSenderName()).append("] ---\n").append(m.getContent()).append("\n\n");
                }
            }
            sb.append("=== NHIỆM VỤ ===\nHãy xuất **Bản hoàn thiện v2** tiếp thu đầy đủ các góp ý trên (giữ nguyên định dạng đầu ra chuẩn của bạn, cuối bài thêm mục '### ✨ Điểm nâng cấp ở bản v2').");
        } else if (stage != null) {
            appendUpstreamDeliverables(sb, room, stage);
            sb.append("=== NHIỆM VỤ LƯỢT PHÁT BIỂU NÀY ===\n");
            sb.append("Chặng: ").append(stage.getLabel()).append("\n");
            if (stage == PipelineStage.STAGE_7_DIRECTOR_SIGNOFF) {
                sb.append("Thực hiện TỔNG DUYỆT (Final Sign-off) toàn bộ 6 tổ phía trên: kiểm tra tính nhất quán, ranh giới vai trò, chấm điểm khả thi sản xuất và chốt điều kiện bấm máy.");
            } else {
                sb.append("Hãy hoàn thành trọn vẹn bản bàn giao vai trò **").append(agent.getName()).append("** khớp chặt với tầm nhìn và dữ liệu các chặng trước.");
            }
        } else {
            appendAllDeliverablesBrief(sb, room);
            sb.append("=== YÊU CẦU TRỰC TIẾP TỪ CHỦ TỌA ===\n");
            sb.append(hostNote == null || hostNote.isBlank() ? "Hãy phản hồi theo góc nhìn chuyên môn của vai trò bạn." : hostNote.trim());
        }

        if (stage != null && hostNote != null && !hostNote.isBlank()) {
            sb.append("\n\n=== CHỈ ĐẠO BỔ SUNG TỪ CHỦ TỌA ===\n").append(hostNote.trim());
        }
        return sb.toString();
    }

    private void appendUpstreamDeliverables(StringBuilder sb, MeetingRoom room, PipelineStage stage) {
        if (stage.getUpstreamStageKeys().isEmpty()) return;
        sb.append("=== HỒ SƠ BÀN GIAO CHÍNH THỨC TỪ CÁC CHẶNG TRƯỚC ===\n");
        for (String upKey : stage.getUpstreamStageKeys()) {
            PipelineStage up = PipelineStage.byKey(upKey);
            if (up == null) continue;
            for (String aid : up.getAgentIds()) {
                StageDeliverable del = room.getDeliverables().get(StageDeliverable.makeKey(up.getKey(), aid));
                if (del != null && !del.getActiveContent().isBlank()) {
                    sb.append("\n--- [").append(del.getAgentName()).append(" | ").append(up.getLabel())
                            .append(" | v").append(del.getActiveVersion()).append("] ---\n");
                    sb.append(del.getActiveContent()).append("\n");
                }
            }
        }
        sb.append("\n");
    }

    private void appendAllDeliverablesBrief(StringBuilder sb, MeetingRoom room) {
        sb.append("=== HỒ SƠ HIỆN CÓ TRONG PHÒNG HỌP ===\n");
        for (PipelineStage st : PipelineStage.values()) {
            for (String aid : st.getAgentIds()) {
                StageDeliverable del = room.getDeliverables().get(StageDeliverable.makeKey(st.getKey(), aid));
                if (del != null && !del.getActiveContent().isBlank()) {
                    sb.append("\n--- [").append(del.getAgentName()).append(" | v").append(del.getActiveVersion()).append("] ---\n");
                    sb.append(del.getActiveContent()).append("\n");
                }
            }
        }
        sb.append("\n");
    }

    private static String buildCombinedSinglePastePrompt(AgentRole agent, String systemPrompt, String handoffPrompt) {
        return """
[HƯỚNG DẪN NHẬP VAI — PHÒNG HỌP 7 AI SẢN XUẤT PHIM]
Hãy nhập vai tuyệt đối theo thiết lập sau đây:

%s

==================================================
%s
==================================================
(Hãy trả lời thẳng vào nội dung bản bàn giao chuẩn Markdown của vai trò %s.)"""
                .formatted(systemPrompt, handoffPrompt, agent.getName());
    }

    private void markDownstreamStaleIfAlreadyDone(MeetingRoom room, PipelineStage editedStage) {
        for (PipelineStage st : PipelineStage.values()) {
            if (st.getIndex() > editedStage.getIndex()) {
                String currentStatus = room.getStageStatuses().get(st.getKey());
                if ("DONE".equals(currentStatus) || "AWAITING_APPROVAL".equals(currentStatus)) {
                    room.getStageStatuses().put(st.getKey(), "STALE");
                    for (String aid : st.getAgentIds()) {
                        StageDeliverable d = room.getDeliverables().get(StageDeliverable.makeKey(st.getKey(), aid));
                        if (d != null) {
                            d.setStale(true);
                            eventBus.publish(room.getId(), "deliverable_updated", d.toMap());
                        }
                    }
                    eventBus.publish(room.getId(), "stage_updated", Map.of(
                            "stageKey", st.getKey(),
                            "status", "STALE",
                            "parallel", st.isParallel(),
                            "agentIds", st.getAgentIds()
                    ));
                }
            }
        }
    }

    private static void recomputeRoomStatus(MeetingRoom room) {
        boolean anyAwaiting = false;
        boolean allDone = true;
        for (PipelineStage st : PipelineStage.values()) {
            String s = room.getStageStatuses().getOrDefault(st.getKey(), "PENDING");
            if ("AWAITING_APPROVAL".equals(s)) anyAwaiting = true;
            if (!"DONE".equals(s)) allDone = false;
        }
        if (allDone) room.setStatus("COMPLETED");
        else if (anyAwaiting) room.setStatus("AWAITING_APPROVAL");
        else room.setStatus(room.getDeliverables().isEmpty() ? "IDLE" : "PAUSED");
    }

    private static boolean isCoreDebateStage(PipelineStage stage) {
        return stage == PipelineStage.STAGE_3_SCREENPLAY_DIALOGUE || stage == PipelineStage.STAGE_5_STORYBOARD_DOP;
    }

    private static List<String> getCriticsForStage(PipelineStage stage) {
        return switch (stage) {
            case STAGE_3_SCREENPLAY_DIALOGUE -> List.of("character", "director");
            case STAGE_5_STORYBOARD_DOP -> List.of("editor", "art");
            default -> List.of("director");
        };
    }

    private String agentName(String agentId) {
        AgentRole a = storage.getAgent(agentId);
        return a != null ? a.getName() : agentId;
    }

    private static String turnLabelFor(String turnType, PipelineStage stage) {
        return switch (turnType) {
            case "CRITIQUE" -> "⚔ Phản biện đối trọng";
            case "ARBITRATION" -> "⚖ Đạo diễn phân xử";
            case "REVISION" -> "✨ Hoàn thiện bản v2";
            case "DISCUSSION" -> "💬 Hỏi trực tiếp AI";
            default -> stage != null ? "📝 Bản bàn giao chính" : "💬 Phản hồi";
        };
    }

    private static String turnStageLabel(String turnType, PipelineStage stage) {
        if (stage == null) return "Phản hồi qua Google AI Studio";
        return switch (turnType) {
            case "CRITIQUE" -> "⚔ Phản biện đối trọng — " + stage.getLabel();
            case "ARBITRATION" -> "⚖ Đạo diễn phân xử — " + stage.getLabel();
            case "REVISION" -> stage.getLabel() + " (Bản v2 — AI Studio)";
            default -> stage.getLabel();
        };
    }

    private static List<Map<String, Object>> serializeShots(MeetingRoom room) {
        List<Map<String, Object>> out = new ArrayList<>();
        room.getStoryboardShots().forEach(s -> out.add(s.toMap()));
        return out;
    }

    private static List<Map<String, Object>> serializeIngredients(MeetingRoom room) {
        List<Map<String, Object>> out = new ArrayList<>();
        room.getFlowIngredients().forEach(i -> out.add(i.toMap()));
        return out;
    }

    private static String orUnspecified(String s) {
        return (s == null || s.isBlank()) ? "Chưa chỉ định" : s;
    }
}
