package com.bienkich.service;

import com.bienkich.model.AgentRole;
import com.bienkich.model.DeliverableVersion;
import com.bienkich.model.LlmConfig;
import com.bienkich.model.MeetingMessage;
import com.bienkich.model.MeetingRoom;
import com.bienkich.model.PipelineStage;
import com.bienkich.model.StageDeliverable;
import com.bienkich.model.StoryboardShot;
import com.bienkich.repository.StorageRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Multi-Agent Meeting Orchestrator v2:
 * - Strict 7-agent role separation & parallel Stage 2 (Character + Art)
 * - Counterpart Critique + Director Arbitration -> Author v2 Revision (auto on Stages 3 & 5, manual on any stage)
 * - Full per-stage deliverable version history (v1, v2, Host Edit), version switching & approval locking
 * - Downstream STALE detection & 1-click Sync Stale Stages
 * - Real token-by-token SSE streaming (Gemini, OpenAI, and Demo Simulator) + token/time usage stats
 * - Automatic Storyboard Shot extraction + Markdown, UTF-8 BOM Excel CSV & Printable PDF Book exports
 */
public class MeetingOrchestrator {

    private final StorageRepository storage;
    private final LlmClientService llmClient;
    private final DemoSimulatorService demoSimulator;
    private final StoryboardService storyboardService;
    private final SseEventBus eventBus;

    private final ExecutorService pipelineExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "meeting-orchestrator");
        t.setDaemon(true);
        return t;
    });

    private final Map<String, AtomicBoolean> activeCancelTokens = new ConcurrentHashMap<>();
    private final Map<String, ConcurrentLinkedQueue<String>> pendingInterjections = new ConcurrentHashMap<>();

    public MeetingOrchestrator(StorageRepository storage,
                               LlmClientService llmClient,
                               DemoSimulatorService demoSimulator,
                               StoryboardService storyboardService,
                               SseEventBus eventBus) {
        this.storage = storage;
        this.llmClient = llmClient;
        this.demoSimulator = demoSimulator;
        this.storyboardService = storyboardService;
        this.eventBus = eventBus;
    }

    public MeetingRoom createRoom(String title, String premise, String targetDuration,
                                  String targetAudience, String productionScale,
                                  boolean autoDebateEnabled, boolean pauseForApproval,
                                  String executionMode) {
        return createRoom(title, premise, targetDuration, targetAudience, productionScale,
                autoDebateEnabled, pauseForApproval, executionMode, "STANDARD_3_ACT", "");
    }

    public MeetingRoom createRoom(String title, String premise, String targetDuration,
                                  String targetAudience, String productionScale,
                                  boolean autoDebateEnabled, boolean pauseForApproval,
                                  String executionMode, String meetingDepth, String attachedReferenceText) {
        String now = Instant.now().toString();
        String cleanPremise = premise == null ? "" : premise.trim();
        String cleanTitle = (title == null || title.isBlank()) ? deriveTitleFromTopic(cleanPremise) : title.trim();
        String depth = (meetingDepth == null || meetingDepth.isBlank()) ? "STANDARD_3_ACT" : meetingDepth.trim().toUpperCase();
        String exec = (executionMode == null || executionMode.isBlank()) ? "AUTONOMOUS" : executionMode.trim().toUpperCase();

        MeetingRoom room = new MeetingRoom();
        room.setId("room-" + UUID.randomUUID().toString().substring(0, 8));
        room.setTitle(cleanTitle);
        room.setPremise(cleanPremise);
        room.setTargetDuration((targetDuration == null || targetDuration.isBlank()) ? "Đạo diễn tự đề xuất tối ưu" : targetDuration.trim());
        room.setTargetAudience((targetAudience == null || targetAudience.isBlank()) ? "Đạo diễn tự xác định theo chủ đề" : targetAudience.trim());
        room.setProductionScale((productionScale == null || productionScale.isBlank()) ? "Tinh gọn, khả thi cao" : productionScale.trim());
        room.setAutoDebateEnabled(autoDebateEnabled);
        room.setPauseForApproval(pauseForApproval);
        room.setExecutionMode(exec);
        room.setMeetingDepth(depth);
        room.setCurrentAct("IDLE");
        room.setRoundtableDone("FAST".equals(depth));
        room.setAttachedReferenceText(attachedReferenceText == null ? "" : attachedReferenceText.trim());
        room.setStatus("IDLE");
        room.setNextStageIndex(0);
        room.setCreatedAt(now);
        room.setUpdatedAt(now);

        Map<String, String> statuses = new LinkedHashMap<>();
        for (PipelineStage stage : PipelineStage.values()) {
            statuses.put(stage.getKey(), "PENDING");
        }
        room.setStageStatuses(statuses);

        StringBuilder briefMd = new StringBuilder();
        briefMd.append("**Chủ đề Chủ tọa giao cho Phòng Họp 7 AI:** ").append(cleanPremise).append("\n\n");
        briefMd.append("- **Mức độ sâu:** ").append(depthLabel(depth)).append("\n");
        briefMd.append("- **Thời lượng mục tiêu:** ").append(room.getTargetDuration()).append("\n");
        briefMd.append("- **Khán giả mục tiêu:** ").append(room.getTargetAudience()).append("\n");
        briefMd.append("- **Quy mô / Ngân sách:** ").append(room.getProductionScale());
        if (!room.getAttachedReferenceText().isBlank()) {
            briefMd.append("\n- **Tài liệu đính kèm:** Đã nạp `").append(room.getAttachedReferenceText().length()).append("` ký tự tham khảo.");
        }

        MeetingMessage briefMsg = createHostMessage(briefMd.toString(), "brief", "Chủ đề mở phòng họp", "");
        briefMsg.setMessageRoleTag("BRIEF");
        room.getMessages().add(briefMsg);

        storage.saveRoom(room);
        return room;
    }

    public MeetingRoom updateRoomSettings(String roomId, Boolean autoDebateEnabled, Boolean pauseForApproval, String executionMode) {
        return updateRoomSettings(roomId, autoDebateEnabled, pauseForApproval, executionMode, null);
    }

    public MeetingRoom updateRoomSettings(String roomId, Boolean autoDebateEnabled, Boolean pauseForApproval,
                                          String executionMode, String meetingDepth) {
        MeetingRoom room = requireRoom(roomId);
        synchronized (room) {
            if (autoDebateEnabled != null) room.setAutoDebateEnabled(autoDebateEnabled);
            if (pauseForApproval != null) room.setPauseForApproval(pauseForApproval);
            if (executionMode != null && !executionMode.isBlank()) {
                String m = executionMode.trim().toUpperCase();
                if ("AUTONOMOUS".equals(m) || "AI_STUDIO_WEB".equals(m) || "DEMO".equals(m)) {
                    room.setExecutionMode(m);
                }
            }
            if (meetingDepth != null && !meetingDepth.isBlank()) {
                String d = meetingDepth.trim().toUpperCase();
                if ("FAST".equals(d) || "STANDARD_3_ACT".equals(d) || "DEEP_DEBATE".equals(d)) {
                    room.setMeetingDepth(d);
                    if ("DEEP_DEBATE".equals(d)) room.setAutoDebateEnabled(true);
                }
            }
            room.setUpdatedAt(Instant.now().toString());
            storage.saveRoom(room);
        }
        eventBus.publish(roomId, "room_updated", room.toSummaryMap());
        return room;
    }

    /**
     * Live Mid-Meeting Host Interjection: injects the Host's direction into the currently running
     * meeting without stopping or resetting it; the very next AI turn immediately acknowledges and pivots!
     */
    public MeetingMessage interjectLive(String roomId, String text) {
        MeetingRoom room = requireRoom(roomId);
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Nội dung phát biểu xen ngang không được để trống.");
        }
        String clean = text.trim();
        MeetingMessage msg = createHostMessage(clean, "interjection", "🎤 Chủ tọa phát biểu xen ngang", "all");
        msg.setMessageRoleTag("INTERJECTION");
        msg.setColor("#F59E0B");
        synchronized (room) {
            room.getHostInterjections().add(clean);
            room.getMessages().add(msg);
            room.setUpdatedAt(Instant.now().toString());
            storage.saveRoom(room);
        }
        pendingInterjections.computeIfAbsent(roomId, k -> new ConcurrentLinkedQueue<>()).add(clean);
        eventBus.publish(roomId, "message_added", msg.toMap());
        eventBus.publish(roomId, "room_updated", room.toSummaryMap());
        return msg;
    }

    public boolean isRoomRunning(String roomId) {
        return activeCancelTokens.containsKey(roomId);
    }

    public void stopMeeting(String roomId) {
        AtomicBoolean token = activeCancelTokens.get(roomId);
        if (token != null) {
            token.set(true);
        }
        MeetingRoom room = storage.getRoom(roomId);
        if (room != null && "RUNNING".equals(room.getStatus())) {
            room.setStatus("PAUSED");
            room.setUpdatedAt(Instant.now().toString());
            storage.saveRoom(room);
            eventBus.publish(roomId, "room_updated", room.toSummaryMap());
        }
    }

    /**
     * Runs pipeline from nextStageIndex through Stage 7.
     * Honors room.isPauseForApproval() (pauses after current stage for Host review/edit/approve)
     * and room.isAutoDebateEnabled() (runs counterpart critique -> v2 on Stages 3 and 5).
     */
    public void startFullPipelineAsync(String roomId) {
        MeetingRoom room = requireRoom(roomId);
        AtomicBoolean cancelToken = acquireRunLock(roomId);

        if (room.getNextStageIndex() >= PipelineStage.values().length) {
            room.setNextStageIndex(0);
            room.setRoundtableDone("FAST".equalsIgnoreCase(room.getMeetingDepth()));
            for (PipelineStage st : PipelineStage.values()) {
                room.getStageStatuses().put(st.getKey(), "PENDING");
            }
        }

        room.setStatus("RUNNING");
        room.setUpdatedAt(Instant.now().toString());
        storage.saveRoom(room);
        eventBus.publish(roomId, "room_updated", room.toSummaryMap());

        pipelineExecutor.submit(() -> {
            runPipelineCore(room, cancelToken, false, false, null);
        });
    }

    /**
     * Synchronous full-pipeline runner invoked by OneClickProductionService (Phase 1 — Silent 7-AI Meeting).
     * Never pauses for manual stage approval and delegates Storyboard/Image/Video creation to Phases 2-4.
     */
    public void runFullPipelineBlocking(String roomId,
                                        AtomicBoolean externalCancelToken,
                                        java.util.function.Consumer<String> progressCallback) {
        MeetingRoom room = requireRoom(roomId);
        AtomicBoolean cancelToken = externalCancelToken != null ? externalCancelToken : new AtomicBoolean(false);
        if (activeCancelTokens.putIfAbsent(roomId, cancelToken) != null) {
            throw new IllegalStateException("Phòng họp này đang chạy. Hãy đợi xong hoặc nhấn Dừng trước.");
        }
        if (room.getNextStageIndex() >= PipelineStage.values().length) {
            room.setNextStageIndex(0);
            room.setRoundtableDone("FAST".equalsIgnoreCase(room.getMeetingDepth()));
            for (PipelineStage st : PipelineStage.values()) {
                room.getStageStatuses().put(st.getKey(), "PENDING");
            }
        }
        room.setStatus("RUNNING");
        room.setUpdatedAt(Instant.now().toString());
        storage.saveRoom(room);
        eventBus.publish(roomId, "room_updated", room.toSummaryMap());
        runPipelineCore(room, cancelToken, true, true, progressCallback);
    }

    private void runPipelineCore(MeetingRoom room,
                                 AtomicBoolean cancelToken,
                                 boolean skipPauseForApproval,
                                 boolean skipAutoSvgPrep,
                                 java.util.function.Consumer<String> progressCallback) {
        String roomId = room.getId();
        try {
            // ACT 1 — LIVE AUTONOMOUS 7-AI ROUNDTABLE DISCUSSION (for STANDARD_3_ACT & DEEP_DEBATE)
            if (!"FAST".equalsIgnoreCase(room.getMeetingDepth()) && !room.isRoundtableDone() && room.getNextStageIndex() == 0) {
                room.setCurrentAct("ACT_1_ROUNDTABLE");
                storage.saveRoom(room);
                eventBus.publish(roomId, "room_updated", room.toSummaryMap());
                if (progressCallback != null) progressCallback.accept("Hồi 1: 7 AI đang họp bàn tròn ý tưởng ẩn...");
                runAct1Roundtable(room, cancelToken);
                if (cancelToken.get()) {
                    room.setStatus("PAUSED");
                    storage.saveRoom(room);
                    eventBus.publish(roomId, "room_updated", room.toSummaryMap());
                    return;
                }
                room.setRoundtableDone(true);
                storage.saveRoom(room);
            }

            // ACT 2 & ACT 3 — 7-STAGE PRODUCTION DELIVERABLES, COUNTERPART DEBATES & DIRECTOR GREENLIGHT
            int startIdx = room.getNextStageIndex();
            for (int i = startIdx; i < PipelineStage.values().length; i++) {
                if (cancelToken.get()) break;
                PipelineStage stage = PipelineStage.byIndex(i);
                room.setCurrentAct(stage == PipelineStage.STAGE_7_DIRECTOR_SIGNOFF ? "ACT_3_GREENLIGHT" : "ACT_2_DELIVERABLES");
                storage.saveRoom(room);
                eventBus.publish(roomId, "room_updated", room.toSummaryMap());
                if (progressCallback != null) {
                    progressCallback.accept("Chặng " + (i + 1) + "/7: " + stage.getLabel() + "...");
                }

                boolean runAutoDebate = (room.isAutoDebateEnabled() || "DEEP_DEBATE".equalsIgnoreCase(room.getMeetingDepth()))
                        && isCoreDebateStage(stage);
                executeStageInternal(room, stage, null, runAutoDebate, cancelToken);
                if (cancelToken.get()) break;

                if (!skipPauseForApproval && room.isPauseForApproval() && i < PipelineStage.values().length - 1) {
                    room.getStageStatuses().put(stage.getKey(), "AWAITING_APPROVAL");
                    room.setNextStageIndex(i + 1);
                    room.setStatus("AWAITING_APPROVAL");
                    room.setUpdatedAt(Instant.now().toString());
                    storage.saveRoom(room);
                    eventBus.publish(roomId, "stage_updated", Map.of(
                            "stageKey", stage.getKey(),
                            "status", "AWAITING_APPROVAL",
                            "parallel", stage.isParallel(),
                            "agentIds", stage.getAgentIds()
                    ));
                    eventBus.publish(roomId, "room_updated", room.toSummaryMap());
                    return;
                }

                room.setNextStageIndex(i + 1);
                room.setUpdatedAt(Instant.now().toString());
                storage.saveRoom(room);
                eventBus.publish(roomId, "room_updated", room.toSummaryMap());
            }

            if (cancelToken.get()) {
                room.setStatus("PAUSED");
            } else if (room.getNextStageIndex() >= PipelineStage.values().length) {
                if (!skipAutoSvgPrep) {
                    // ZERO-TOUCH FINISH LINE: Auto-extract Storyboard + Flow Ingredients + Render 16:9 SVGs!
                    autoCompleteVideoPrep(room);
                }
                room.setCurrentAct("FINISHED");
                room.setStatus("COMPLETED");
                if (!skipAutoSvgPrep) {
                    eventBus.publish(roomId, "meeting_completed", Map.of(
                            "roomId", roomId,
                            "shotsCount", room.getStoryboardShots().size(),
                            "ingredientsCount", room.getFlowIngredients().size()
                    ));
                }
            } else {
                room.setStatus("PAUSED");
            }
            room.setUpdatedAt(Instant.now().toString());
            storage.saveRoom(room);
            eventBus.publish(roomId, "room_updated", room.toSummaryMap());
        } catch (Exception ex) {
            handleRunError(room, ex);
            if (skipAutoSvgPrep) {
                throw new RuntimeException(ex.getMessage(), ex);
            }
        } finally {
            releaseRunLock(roomId, cancelToken);
        }
    }

    /**
     * Step-by-Step mode: executes ONLY the next pending stage and pauses for Host review.
     */
    public void startNextStageAsync(String roomId) {
        MeetingRoom room = requireRoom(roomId);
        int idx = room.getNextStageIndex();
        if (idx >= PipelineStage.values().length) {
            throw new IllegalStateException("Cuộc họp đã hoàn thành đủ 7 chặng. Bạn có thể chạy lại 1 chặng, mở phản biện hoặc chat trực tiếp với từng AI.");
        }
        PipelineStage stage = PipelineStage.byIndex(idx);
        AtomicBoolean cancelToken = acquireRunLock(roomId);

        room.setStatus("RUNNING");
        room.setUpdatedAt(Instant.now().toString());
        storage.saveRoom(room);
        eventBus.publish(roomId, "room_updated", room.toSummaryMap());

        pipelineExecutor.submit(() -> {
            try {
                boolean runAutoDebate = room.isAutoDebateEnabled() && isCoreDebateStage(stage);
                executeStageInternal(room, stage, null, runAutoDebate, cancelToken);
                if (!cancelToken.get()) {
                    room.setNextStageIndex(idx + 1);
                    if (room.getNextStageIndex() >= PipelineStage.values().length) {
                        room.setStatus("COMPLETED");
                    } else if (room.isPauseForApproval()) {
                        room.getStageStatuses().put(stage.getKey(), "AWAITING_APPROVAL");
                        room.setStatus("AWAITING_APPROVAL");
                    } else {
                        room.setStatus("PAUSED");
                    }
                } else {
                    room.setStatus("PAUSED");
                }
                room.setUpdatedAt(Instant.now().toString());
                storage.saveRoom(room);
                eventBus.publish(roomId, "room_updated", room.toSummaryMap());
            } catch (Exception ex) {
                handleRunError(room, ex);
            } finally {
                releaseRunLock(roomId, cancelToken);
            }
        });
    }

    /**
     * Re-runs a specific stage with optional Host directive and marks completed downstream stages STALE.
     */
    public void rerunStageAsync(String roomId, String stageKey, String hostNote) {
        MeetingRoom room = requireRoom(roomId);
        PipelineStage stage = requireStage(stageKey);
        AtomicBoolean cancelToken = acquireRunLock(roomId);

        if (hostNote != null && !hostNote.isBlank()) {
            MeetingMessage userMsg = createHostMessage(
                    "**Yêu cầu chạy lại " + stage.getLabel() + ":** " + hostNote.trim(),
                    stage.getKey(),
                    "Chỉ đạo chạy lại chặng",
                    stage.getAgentIds().size() == 1 ? stage.getAgentIds().get(0) : ""
            );
            userMsg.setMessageRoleTag("DISCUSSION");
            appendAndBroadcastMessage(room, userMsg);
        }

        room.setStatus("RUNNING");
        room.setUpdatedAt(Instant.now().toString());
        storage.saveRoom(room);
        eventBus.publish(roomId, "room_updated", room.toSummaryMap());

        pipelineExecutor.submit(() -> {
            try {
                boolean runAutoDebate = room.isAutoDebateEnabled() && isCoreDebateStage(stage);
                executeStageInternal(room, stage, hostNote, runAutoDebate, cancelToken);
                if (!cancelToken.get()) {
                    if (room.getNextStageIndex() <= stage.getIndex()) {
                        room.setNextStageIndex(stage.getIndex() + 1);
                    }
                    markDownstreamStagesStale(room, stage);
                }
                room.setStatus(room.getNextStageIndex() >= PipelineStage.values().length ? "COMPLETED" : "PAUSED");
                room.setUpdatedAt(Instant.now().toString());
                storage.saveRoom(room);
                eventBus.publish(roomId, "room_updated", room.toSummaryMap());
            } catch (Exception ex) {
                handleRunError(room, ex);
            } finally {
                releaseRunLock(roomId, cancelToken);
            }
        });
    }

    /**
     * Manual Counterpart Critique -> Director Arbitration -> Author Revision v(n+1) for ANY stage.
     */
    public void triggerDebateForStageAsync(String roomId, String stageKey) {
        MeetingRoom room = requireRoom(roomId);
        PipelineStage stage = requireStage(stageKey);
        String primaryAgentId = stage.getAgentIds().get(0);
        StageDeliverable del = room.getDeliverables().get(StageDeliverable.makeKey(stage.getKey(), primaryAgentId));
        if (del == null || del.getActiveContent().isBlank()) {
            throw new IllegalStateException("Chặng " + stage.getLabel() + " chưa có bản nháp để mở phản biện.");
        }

        AtomicBoolean cancelToken = acquireRunLock(roomId);
        room.setStatus("RUNNING");
        room.setUpdatedAt(Instant.now().toString());
        storage.saveRoom(room);
        eventBus.publish(roomId, "room_updated", room.toSummaryMap());

        pipelineExecutor.submit(() -> {
            try {
                for (String authorId : stage.getAgentIds()) {
                    if (cancelToken.get()) break;
                    AgentRole author = storage.getAgent(authorId);
                    runCounterpartDebateLoop(room, stage, author, cancelToken);
                }
                if (!cancelToken.get()) {
                    if (stage == PipelineStage.STAGE_5_STORYBOARD_DOP) {
                        autoExtractStoryboardSafe(room);
                    }
                    markDownstreamStagesStale(room, stage);
                }
                room.setStatus(room.getNextStageIndex() >= PipelineStage.values().length ? "COMPLETED" : "PAUSED");
                room.setUpdatedAt(Instant.now().toString());
                storage.saveRoom(room);
                eventBus.publish(roomId, "room_updated", room.toSummaryMap());
            } catch (Exception ex) {
                handleRunError(room, ex);
            } finally {
                releaseRunLock(roomId, cancelToken);
            }
        });
    }

    /**
     * Host manually edits a stage deliverable, creating a new version ("Chủ tọa chỉnh sửa")
     * and flagging downstream completed stages as STALE (without automatically burning API tokens).
     */
    public StageDeliverable saveHostEdit(String roomId, String deliverableKey, String newContent, String editNote) {
        MeetingRoom room = requireRoom(roomId);
        if (isRoomRunning(roomId)) {
            throw new IllegalStateException("Đang có AI phát biểu, vui lòng đợi xong hoặc dừng trước khi sửa tay.");
        }
        if (newContent == null || newContent.isBlank()) {
            throw new IllegalArgumentException("Nội dung chỉnh sửa không được để trống.");
        }
        StageDeliverable del = room.getDeliverables().get(deliverableKey);
        if (del == null) {
            throw new IllegalArgumentException("Không tìm thấy hồ sơ chặng: " + deliverableKey);
        }

        String now = Instant.now().toString();
        String suffix = (editNote == null || editNote.isBlank()) ? "Chủ tọa chỉnh sửa" : ("Chủ tọa sửa: " + editNote.trim());
        DeliverableVersion ver;
        synchronized (room) {
            ver = del.addVersion("HOST_EDIT", suffix, "Chủ tọa (Bạn)", newContent.trim(), now);
            del.setApproved(true);
            PipelineStage stage = PipelineStage.byKey(del.getStageKey());
            if (stage != null) {
                room.getStageStatuses().put(stage.getKey(), "DONE");
                markDownstreamStagesStale(room, stage);
                if (stage == PipelineStage.STAGE_5_STORYBOARD_DOP) {
                    autoExtractStoryboardSafe(room);
                }
            }
            MeetingMessage editMsg = createHostMessage(newContent.trim(), del.getStageKey(),
                    "✏ Chủ tọa cập nhật " + del.getAgentName() + " (" + ver.getLabel() + ")", del.getAgentId());
            editMsg.setDeliverableKey(deliverableKey);
            editMsg.setMessageRoleTag("HOST_EDIT");
            editMsg.setVersionNumber(ver.getVersion());
            room.getMessages().add(editMsg);
            room.setUpdatedAt(now);
            storage.saveRoom(room);
            eventBus.publish(roomId, "message_added", editMsg.toMap());
        }

        eventBus.publish(roomId, "deliverable_updated", del.toMap());
        eventBus.publish(roomId, "room_updated", room.toSummaryMap());
        return del;
    }

    /**
     * Switches active version (e.g. rollback v2 -> v1 or pick Host Edit) and flags downstream STALE.
     */
    public StageDeliverable selectDeliverableVersion(String roomId, String deliverableKey, int versionNumber) {
        MeetingRoom room = requireRoom(roomId);
        StageDeliverable del = room.getDeliverables().get(deliverableKey);
        if (del == null) {
            throw new IllegalArgumentException("Không tìm thấy hồ sơ chặng: " + deliverableKey);
        }
        boolean found = false;
        for (DeliverableVersion v : del.getVersions()) {
            if (v.getVersion() == versionNumber) {
                found = true;
                break;
            }
        }
        if (!found) {
            throw new IllegalArgumentException("Không tồn tại phiên bản v" + versionNumber);
        }

        synchronized (room) {
            del.setActiveVersion(versionNumber);
            del.setStale(false);
            PipelineStage stage = PipelineStage.byKey(del.getStageKey());
            if (stage != null) {
                markDownstreamStagesStale(room, stage);
                if (stage == PipelineStage.STAGE_5_STORYBOARD_DOP) {
                    autoExtractStoryboardSafe(room);
                }
            }
            room.setUpdatedAt(Instant.now().toString());
            storage.saveRoom(room);
        }

        eventBus.publish(roomId, "deliverable_updated", del.toMap());
        eventBus.publish(roomId, "room_updated", room.toSummaryMap());
        return del;
    }

    /**
     * Approves/locks a stage and optionally continues the meeting to the next stage immediately.
     */
    public void approveStage(String roomId, String stageKey, boolean continueNext) {
        MeetingRoom room = requireRoom(roomId);
        PipelineStage stage = requireStage(stageKey);
        synchronized (room) {
            for (String aid : stage.getAgentIds()) {
                StageDeliverable del = room.getDeliverables().get(StageDeliverable.makeKey(stage.getKey(), aid));
                if (del != null) {
                    del.setApproved(true);
                    del.setStale(false);
                    eventBus.publish(roomId, "deliverable_updated", del.toMap());
                }
            }
            room.getStageStatuses().put(stage.getKey(), "DONE");
            if (room.getNextStageIndex() <= stage.getIndex()) {
                room.setNextStageIndex(stage.getIndex() + 1);
            }
            room.setStatus(room.getNextStageIndex() >= PipelineStage.values().length ? "COMPLETED" : "PAUSED");
            room.setUpdatedAt(Instant.now().toString());
            storage.saveRoom(room);
        }

        eventBus.publish(roomId, "stage_updated", Map.of(
                "stageKey", stage.getKey(),
                "status", "DONE",
                "parallel", stage.isParallel(),
                "agentIds", stage.getAgentIds()
        ));
        eventBus.publish(roomId, "room_updated", room.toSummaryMap());

        if (continueNext && room.getNextStageIndex() < PipelineStage.values().length) {
            startFullPipelineAsync(roomId);
        }
    }

    /**
     * 1-click re-synchronization of every stage currently marked STALE in pipeline order.
     */
    public void syncStaleStagesAsync(String roomId) {
        MeetingRoom room = requireRoom(roomId);
        List<PipelineStage> staleStages = new ArrayList<>();
        for (PipelineStage st : PipelineStage.values()) {
            if ("STALE".equals(room.getStageStatuses().get(st.getKey()))) {
                staleStages.add(st);
            }
        }
        if (staleStages.isEmpty()) {
            throw new IllegalStateException("Hiện không có chặng nào cần đồng bộ.");
        }

        AtomicBoolean cancelToken = acquireRunLock(roomId);
        room.setStatus("RUNNING");
        room.setUpdatedAt(Instant.now().toString());
        storage.saveRoom(room);
        eventBus.publish(roomId, "room_updated", room.toSummaryMap());

        pipelineExecutor.submit(() -> {
            try {
                for (PipelineStage stage : staleStages) {
                    if (cancelToken.get()) break;
                    boolean runAutoDebate = room.isAutoDebateEnabled() && isCoreDebateStage(stage);
                    executeStageInternal(room, stage, "Đồng bộ lại theo phiên bản đã cập nhật của các chặng phía trên.", runAutoDebate, cancelToken);
                }
                room.setStatus(room.getNextStageIndex() >= PipelineStage.values().length ? "COMPLETED" : "PAUSED");
                room.setUpdatedAt(Instant.now().toString());
                storage.saveRoom(room);
                eventBus.publish(roomId, "room_updated", room.toSummaryMap());
            } catch (Exception ex) {
                handleRunError(room, ex);
            } finally {
                releaseRunLock(roomId, cancelToken);
            }
        });
    }

    /**
     * Direct interactive chat: targets a single @mentioned/selected AI OR triggers 7-agent roundtable.
     */
    public void sendHostChatAsync(String roomId, String targetAgentId, String userText) {
        MeetingRoom room = requireRoom(roomId);
        if (userText == null || userText.isBlank()) {
            throw new IllegalArgumentException("Nội dung tin nhắn không được để trống.");
        }
        // If meeting is actively running, treat Host message as a seamless Live Interjection!
        if (isRoomRunning(roomId)) {
            interjectLive(roomId, userText);
            return;
        }

        String resolvedTarget = resolveTargetAgentId(targetAgentId, userText);
        AtomicBoolean cancelToken = acquireRunLock(roomId);

        String targetLabel = "all".equals(resolvedTarget)
                ? "Phiên thảo luận toàn đoàn"
                : getAgentDisplayName(resolvedTarget);

        MeetingMessage userMsg = createHostMessage(userText.trim(), "discussion", "Gửi tới: " + targetLabel, resolvedTarget);
        userMsg.setMessageRoleTag("DISCUSSION");
        appendAndBroadcastMessage(room, userMsg);

        room.setStatus("RUNNING");
        room.setUpdatedAt(Instant.now().toString());
        storage.saveRoom(room);
        eventBus.publish(roomId, "room_updated", room.toSummaryMap());

        pipelineExecutor.submit(() -> {
            try {
                if ("all".equals(resolvedTarget)) {
                    for (AgentRole agent : storage.getAllAgents()) {
                        if (cancelToken.get()) break;
                        invokeStreamingDirectReply(room, agent, userText.trim(), "Thảo luận toàn đoàn", cancelToken);
                    }
                } else {
                    AgentRole agent = storage.getAgent(resolvedTarget);
                    if (agent == null) agent = storage.getAgent("director");
                    invokeStreamingDirectReply(room, agent, userText.trim(), "Phản hồi trực tiếp", cancelToken);
                }
                room.setStatus(room.getNextStageIndex() >= PipelineStage.values().length ? "COMPLETED" : "PAUSED");
                room.setUpdatedAt(Instant.now().toString());
                storage.saveRoom(room);
                eventBus.publish(roomId, "room_updated", room.toSummaryMap());
            } catch (Exception ex) {
                handleRunError(room, ex);
            } finally {
                releaseRunLock(roomId, cancelToken);
            }
        });
    }

    public void runCrossAuditAsync(String roomId, String auditType) {
        String agentId;
        String promptText;
        switch (auditType) {
            case "psychological_audit" -> {
                agentId = "character";
                promptText = "Hãy thực hiện **Kiểm toán tâm lý (Psychological Audit)** cho kịch bản hiện tại của tổ Biên kịch & Thoại: chỉ ra bất kỳ chỗ nào nhân vật hành xử gượng ép, phi logic hoặc bị plot-driven, và đề xuất động cơ thuyết phục hơn mà không tự viết lại toàn bộ kịch bản.";
            }
            case "editing_audit" -> {
                agentId = "editor";
                promptText = "Hãy rà soát **Storyboard & Shot List** của tổ Quay phim để cảnh báo các lỗi khó dựng (thiếu cutaway, lệch nhịp thoại, nhảy trục continuity) và đề xuất phương án chuyển cảnh J-Cut / L-Cut tối ưu.";
            }
            case "sonic_sync_audit" -> {
                agentId = "audio_script";
                promptText = "Hãy đối chiếu lại kịch bản thoại và đảm bảo hệ thống **Sonic Motifs**, nhịp đọc VO (130-150 từ/phút) và các thẻ [AMB]/[SFX]/[MUSIC]/[SILENCE] ăn khớp từng giây mà không lấn sân sang kỹ thuật mix hậu kỳ.";
            }
            case "director_signoff" -> {
                agentId = "director";
                promptText = "Hãy thực hiện **Tổng duyệt Đạo diễn (Final Sign-off)** dựa trên toàn bộ đầu ra mới nhất của 6 bộ phận trong phòng họp: kiểm tra tính nhất quán, kiểm tra ranh giới vai trò, chấm điểm khả thi sản xuất và chốt điều kiện bấm máy.";
            }
            default -> throw new IllegalArgumentException("Loại kiểm tra chéo không hợp lệ: " + auditType);
        }
        sendHostChatAsync(roomId, agentId, promptText);
    }

    // =========================================================================
    // EXPORTS: MARKDOWN, UTF-8 BOM EXCEL CSV SHOT LIST, PRINTABLE PDF BOOK
    // =========================================================================
    public String exportProductionBibleMarkdown(String roomId) {
        MeetingRoom room = requireRoom(roomId);
        StringBuilder md = new StringBuilder();
        md.append("# HỒ SƠ SẢN XUẤT PHIM (PRODUCTION BIBLE)\n\n");
        md.append("## ").append(room.getTitle()).append("\n\n");
        md.append("- **Đề bài:** ").append(room.getPremise()).append("\n");
        md.append("- **Thời lượng mục tiêu:** ").append(orUnspecified(room.getTargetDuration())).append("\n");
        md.append("- **Khán giả mục tiêu:** ").append(orUnspecified(room.getTargetAudience())).append("\n");
        md.append("- **Quy mô / Ngân sách:** ").append(orUnspecified(room.getProductionScale())).append("\n");
        md.append("- **Trạng thái phòng họp:** ").append(room.getStatus()).append("\n\n");
        md.append("---\n\n");

        for (PipelineStage stage : PipelineStage.values()) {
            boolean headerWritten = false;
            for (String aid : stage.getAgentIds()) {
                StageDeliverable del = room.getDeliverables().get(StageDeliverable.makeKey(stage.getKey(), aid));
                if (del != null && !del.getActiveContent().isBlank()) {
                    if (!headerWritten) {
                        md.append("## ").append(stage.getLabel()).append("\n\n");
                        headerWritten = true;
                    }
                    DeliverableVersion activeVer = del.getActiveVersionObj();
                    String verInfo = activeVer != null ? (" [" + activeVer.getLabel() + "]") : "";
                    md.append("### ").append(del.getAgentName()).append(verInfo).append("\n\n");
                    md.append(del.getActiveContent()).append("\n\n");
                }
            }
            if (headerWritten) md.append("---\n\n");
        }

        if (!room.getStoryboardShots().isEmpty()) {
            md.append("## BẢNG PROMPT STORYBOARD (16:9 IMAGE PROMPTS)\n\n");
            for (StoryboardShot shot : room.getStoryboardShots()) {
                md.append("### Shot #").append(shot.getShotNumber())
                        .append(" — ").append(shot.getShotSizeAndAngle())
                        .append(" (").append(shot.getDurationText()).append(")\n");
                md.append("- **Camera & Ống kính:** ").append(shot.getCameraMoveAndLens()).append("\n");
                md.append("- **Mô tả & Blocking:** ").append(shot.getVisualBlocking()).append("\n");
                md.append("- **Ánh sáng & Tâm trạng:** ").append(shot.getLightingAndMood()).append("\n");
                md.append("- **English Image Prompt:** `").append(shot.getImagePromptEn()).append("`\n\n");
            }
        }
        return md.toString();
    }

    /**
     * Exports Stage 5 Storyboard Shot List as UTF-8 with BOM CSV so Excel opens Vietnamese cleanly.
     */
    public String exportShotListCsv(String roomId) {
        MeetingRoom room = requireRoom(roomId);
        if (room.getStoryboardShots().isEmpty()) {
            autoExtractStoryboardSafe(room);
        }
        StringBuilder csv = new StringBuilder();
        csv.append('\uFEFF'); // UTF-8 BOM for Microsoft Excel Vietnamese compatibility
        csv.append("Shot #,Cỡ cảnh & Góc máy,Chuyển động & Ống kính,Mô tả khung hình & Blocking,Ánh sáng & Tâm trạng,Thời lượng,Bảng màu Hex,Prompt vẽ ảnh (EN)\n");
        for (StoryboardShot s : room.getStoryboardShots()) {
            csv.append(s.getShotNumber()).append(',')
                    .append(csvEscape(s.getShotSizeAndAngle())).append(',')
                    .append(csvEscape(s.getCameraMoveAndLens())).append(',')
                    .append(csvEscape(s.getVisualBlocking())).append(',')
                    .append(csvEscape(s.getLightingAndMood())).append(',')
                    .append(csvEscape(s.getDurationText())).append(',')
                    .append(csvEscape(String.join(" ", s.getPaletteHexes()))).append(',')
                    .append(csvEscape(s.getImagePromptEn())).append('\n');
        }
        return csv.toString();
    }

    /**
     * Generates a self-contained Print-Ready Production Book & Storyboard Deck HTML
     * (users click "In / Lưu PDF" or Ctrl+P for a crisp studio PDF document).
     */
    public String exportPrintableHtml(String roomId) {
        MeetingRoom room = requireRoom(roomId);
        if (room.getStoryboardShots().isEmpty()) {
            autoExtractStoryboardSafe(room);
        }

        StringBuilder sectionsHtml = new StringBuilder();
        for (PipelineStage stage : PipelineStage.values()) {
            for (String aid : stage.getAgentIds()) {
                StageDeliverable del = room.getDeliverables().get(StageDeliverable.makeKey(stage.getKey(), aid));
                if (del != null && !del.getActiveContent().isBlank()) {
                    DeliverableVersion activeVer = del.getActiveVersionObj();
                    String verBadge = activeVer != null ? activeVer.getLabel() : "v1";
                    sectionsHtml.append("<section class=\"print-section\">")
                            .append("<div class=\"sec-head\" style=\"border-left-color:").append(htmlEscape(del.getColor())).append("\">")
                            .append("<div class=\"sec-stage\">").append(htmlEscape(stage.getLabel())).append("</div>")
                            .append("<h2>").append(htmlEscape(del.getAgentName()))
                            .append(" <span class=\"ver-pill\">").append(htmlEscape(verBadge)).append("</span></h2>")
                            .append("</div>")
                            .append("<div class=\"sec-body\">").append(renderSimplePrintHtml(del.getActiveContent())).append("</div>")
                            .append("</section>");
                }
            }
        }

        StringBuilder sbHtml = new StringBuilder();
        if (!room.getStoryboardShots().isEmpty()) {
            sbHtml.append("<section class=\"print-section page-break\">")
                    .append("<div class=\"sec-head\" style=\"border-left-color:#06B6D4\">")
                    .append("<div class=\"sec-stage\">VISUAL STORYBOARD DECK (16:9)</div>")
                    .append("<h2>Bảng Storyboard &amp; Prompt Vẽ Ảnh (" + room.getStoryboardShots().size() + " Shots)</h2>")
                    .append("</div><div class=\"sb-grid\">");
            for (StoryboardShot s : room.getStoryboardShots()) {
                sbHtml.append("<div class=\"sb-card\">");
                if (s.getImageUrl() != null && !s.getImageUrl().isBlank()) {
                    sbHtml.append("<img class=\"sb-img\" src=\"").append(htmlEscape(s.getImageUrl())).append("\" alt=\"Shot ").append(s.getShotNumber()).append("\">");
                } else {
                    sbHtml.append("<div class=\"sb-placeholder\">Shot #").append(s.getShotNumber()).append(" • ").append(htmlEscape(s.getShotSizeAndAngle())).append("</div>");
                }
                sbHtml.append("<div class=\"sb-meta\">")
                        .append("<strong>Shot #").append(s.getShotNumber()).append(" — ").append(htmlEscape(s.getShotSizeAndAngle())).append(" (").append(htmlEscape(s.getDurationText())).append(")</strong>")
                        .append("<div class=\"sb-lens\">").append(htmlEscape(s.getCameraMoveAndLens())).append("</div>")
                        .append("<p>").append(htmlEscape(s.getVisualBlocking())).append("</p>")
                        .append("<div class=\"sb-light\">Ánh sáng: ").append(htmlEscape(s.getLightingAndMood())).append("</div>")
                        .append("<div class=\"sb-prompt\"><em>Prompt (EN):</em> ").append(htmlEscape(s.getImagePromptEn())).append("</div>")
                        .append("</div></div>");
            }
            sbHtml.append("</div></section>");
        }

        return """
<!DOCTYPE html>
<html lang="vi">
<head>
<meta charset="UTF-8">
<title>Production Book — %s</title>
<style>
  body { font-family: "Segoe UI", Arial, sans-serif; color: #0f172a; background: #f8fafc; margin: 0; padding: 24px; line-height: 1.55; }
  .print-bar { position: sticky; top: 0; background: #0f172a; color: #f8fafc; padding: 12px 20px; border-radius: 10px; display: flex; align-items: center; justify-content: space-between; margin-bottom: 24px; box-shadow: 0 8px 24px rgba(0,0,0,0.18); }
  .print-btn { background: #f59e0b; color: #0f172a; border: none; border-radius: 7px; padding: 8px 16px; font-weight: 700; cursor: pointer; font-size: 13.5px; }
  .book { max-width: 960px; margin: 0 auto; background: #ffffff; padding: 36px 42px; border-radius: 12px; box-shadow: 0 4px 20px rgba(15,23,42,0.08); }
  .cover { border-bottom: 3px solid #f59e0b; padding-bottom: 18px; margin-bottom: 26px; }
  .cover-tag { font-size: 11px; font-weight: 800; letter-spacing: 1.2px; color: #b45309; text-transform: uppercase; }
  .cover h1 { margin: 6px 0 10px; font-size: 26px; color: #0f172a; }
  .brief-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 10px; margin-top: 12px; }
  .brief-box { background: #f1f5f9; border-radius: 8px; padding: 8px 12px; font-size: 12.5px; }
  .print-section { margin-bottom: 26px; break-inside: avoid-page; }
  .page-break { page-break-before: always; }
  .sec-head { border-left: 5px solid #f59e0b; padding-left: 12px; margin-bottom: 10px; }
  .sec-stage { font-size: 11px; font-weight: 700; color: #64748b; text-transform: uppercase; letter-spacing: 0.6px; }
  .sec-head h2 { margin: 2px 0 0; font-size: 18px; }
  .ver-pill { font-size: 11px; background: #e2e8f0; color: #334155; padding: 2px 8px; border-radius: 99px; font-weight: 600; vertical-align: middle; }
  .sec-body { font-size: 13.5px; color: #1e293b; }
  .sec-body pre { background: #f8fafc; border: 1px solid #cbd5e1; border-radius: 8px; padding: 12px; font-family: "Courier New", monospace; font-size: 12px; white-space: pre-wrap; }
  .sec-body table { width: 100%%; border-collapse: collapse; margin: 10px 0; font-size: 12px; }
  .sec-body th, .sec-body td { border: 1px solid #cbd5e1; padding: 6px 8px; text-align: left; vertical-align: top; }
  .sec-body th { background: #0f172a; color: #f8fafc; }
  .sb-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; }
  .sb-card { border: 1px solid #cbd5e1; border-radius: 10px; overflow: hidden; break-inside: avoid; background: #fff; }
  .sb-img { width: 100%%; aspect-ratio: 16 / 9; object-fit: cover; display: block; background: #0f172a; }
  .sb-placeholder { width: 100%%; aspect-ratio: 16 / 9; display: flex; align-items: center; justify-content: center; background: #1e293b; color: #f8fafc; font-weight: 700; font-size: 13px; }
  .sb-meta { padding: 10px 12px; font-size: 12px; }
  .sb-lens { color: #0369a1; font-weight: 600; margin: 2px 0 6px; }
  .sb-light { color: #b45309; margin-bottom: 6px; }
  .sb-prompt { background: #f8fafc; padding: 6px 8px; border-radius: 6px; font-size: 11px; color: #475569; }
  @media print {
    body { background: #fff; padding: 0; }
    .print-bar { display: none; }
    .book { box-shadow: none; padding: 0; max-width: 100%%; }
  }
</style>
</head>
<body>
<div class="print-bar">
  <div><strong>HỒ SƠ SẢN XUẤT PHIM (PRODUCTION BOOK &amp; STORYBOARD DECK)</strong> — %s</div>
  <button class="print-btn" onclick="window.print()">🖨️ In / Lưu thành PDF</button>
</div>
<article class="book">
  <header class="cover">
    <div class="cover-tag">AI FILM STUDIO • 7-AGENT PRODUCTION BIBLE</div>
    <h1>%s</h1>
    <p><strong>Đề bài:</strong> %s</p>
    <div class="brief-grid">
      <div class="brief-box"><strong>Thời lượng:</strong> %s</div>
      <div class="brief-box"><strong>Khán giả:</strong> %s</div>
      <div class="brief-box"><strong>Quy mô:</strong> %s</div>
    </div>
  </header>
  %s
  %s
</article>
</body>
</html>"""
                .formatted(
                        htmlEscape(room.getTitle()),
                        htmlEscape(room.getTitle()),
                        htmlEscape(room.getTitle()),
                        htmlEscape(room.getPremise()),
                        htmlEscape(orUnspecified(room.getTargetDuration())),
                        htmlEscape(orUnspecified(room.getTargetAudience())),
                        htmlEscape(orUnspecified(room.getProductionScale())),
                        sectionsHtml.toString(),
                        sbHtml.toString()
                );
    }

    // =========================================================================
    // ACT 1 — AUTONOMOUS 7-AI ROUNDTABLE DISCUSSION & AUTO VIDEO PREP
    // =========================================================================
    private void runAct1Roundtable(MeetingRoom room, AtomicBoolean cancelToken) {
        List<String> speakingOrder = List.of("director", "character", "art", "screenwriter", "audio_script", "cinematographer", "editor", "director");
        List<String> transcript = new ArrayList<>();

        for (int i = 0; i < speakingOrder.size(); i++) {
            if (cancelToken.get()) return;
            String agentId = speakingOrder.get(i);
            boolean isClosingLock = (i == speakingOrder.size() - 1);
            AgentRole agent = storage.getAgent(agentId);
            if (agent == null) continue;

            String liveInterjection = drainPendingInterjections(room.getId());
            String messageId = "msg-" + UUID.randomUUID().toString().substring(0, 8);
            String turnLabel = isClosingLock
                    ? "Hồi 1 — Đạo diễn chốt Creative Lock"
                    : (i == 0 ? "Hồi 1 — Khai mạc Bàn tròn 7 AI" : "Hồi 1 — Thảo luận Bàn tròn");

            broadcastStreamStart(room.getId(), messageId, agent, "act_1_roundtable", turnLabel, "", "ROUNDTABLE", 0);

            LlmConfig config = storage.getLlmConfig();
            long start = System.currentTimeMillis();
            String responseText;
            String providerLabel;
            int inTokens;
            int outTokens;

            if ("DEMO".equalsIgnoreCase(config.getProvider())) {
                String fullText = demoSimulator.simulateRoundtableTurn(room, agent, isClosingLock, liveInterjection);
                responseText = streamDemoText(room.getId(), messageId, fullText, cancelToken);
                if (cancelToken.get()) return;
                providerLabel = "Demo Simulator";
                inTokens = LlmClientService.estimateTokens(room.getPremise()) + 160;
                outTokens = LlmClientService.estimateTokens(responseText);
            } else {
                String sys = buildStrictSystemPrompt(agent);
                StringBuilder up = new StringBuilder();
                up.append("=== HỒI 1: HỌP BÀN TRÒN TỰ THẢO LUẬN GIỮA 7 AI ===\n");
                up.append("Chủ đề của Chủ tọa: ").append(room.getPremise()).append("\n");
                if (!room.getAttachedReferenceText().isBlank()) {
                    up.append("Tài liệu tham khảo đính kèm:\n").append(room.getAttachedReferenceText()).append("\n");
                }
                if (!room.getHostInterjections().isEmpty()) {
                    up.append("\n=== CHỈ ĐẠO XEN NGANG BẮT BUỘC TỪ CHỦ TỌA ===\n");
                    for (String inter : room.getHostInterjections()) up.append("- ").append(inter).append("\n");
                }
                if (!transcript.isEmpty()) {
                    up.append("\n=== DIỄN BIẾN BÀN TRÒN VỪA NÓI ===\n").append(String.join("\n\n", transcript)).append("\n");
                }
                up.append("\n=== NHIỆM VỤ LƯỢT NÀY ===\n");
                if (isClosingLock) {
                    up.append("Với vai trò Đạo diễn, hãy chốt ngắn gọn **Creative Lock** (tối đa 120 từ) tổng hợp các ý tưởng ăn ý nhất từ 6 tổ phía trên để cả đoàn bước vào Hồi 2 triển khai hồ sơ chi tiết.");
                } else if (i == 0) {
                    up.append("Hãy khai mạc bàn tròn thật tự nhiên (tối đa 90 từ): tự đề xuất luôn Thời lượng/Khán giả/Quy mô hợp lý nếu Chủ tọa chưa nêu rõ (KHÔNG dừng lại hỏi Chủ tọa), rồi gợi mở cho @nhanvat và @mythuat lên tiếng.");
                } else {
                    up.append("Hãy phát biểu thật tự nhiên như đang ngồi họp trực tiếp với đồng nghiệp (ngắn gọn 4–6 dòng, tối đa 100 từ): gọi thẳng @tag người vừa nói trước để đồng tình, phản biện hoặc nâng cấp ý tưởng đúng góc nhìn chuyên môn của [")
                            .append(agent.getName()).append("], rồi chuyền bóng cho tổ tiếp theo.");
                }
                try {
                    LlmClientService.LlmResult res = llmClient.generateStream(
                            config, agent.getCustomModel(), sys, up.toString(),
                            delta -> eventBus.publish(room.getId(), "message_stream_chunk", Map.of("id", messageId, "delta", delta)),
                            (att, sec, reason) -> eventBus.publish(room.getId(), "rate_limit_wait",
                                    Map.of("attempt", att, "waitSeconds", sec, "agentName", agent.getName(), "reason", reason)),
                            cancelToken
                    );
                    if (cancelToken.get()) return;
                    responseText = res.text();
                    providerLabel = res.providerLabel();
                    inTokens = res.inputTokens();
                    outTokens = res.outputTokens();
                } catch (Exception e) {
                    throw new RuntimeException("Bàn tròn [" + agent.getName() + "] gọi LLM thất bại: " + e.getMessage(), e);
                }
            }

            long durationMs = System.currentTimeMillis() - start;
            String now = Instant.now().toString();
            MeetingMessage msg = new MeetingMessage();
            msg.setId(messageId);
            msg.setSenderType("AGENT");
            msg.setAgentId(agent.getId());
            msg.setSenderName(agent.getName());
            msg.setSenderSubtitle(agent.getEnglishTitle());
            msg.setColor(agent.getColor());
            msg.setBadgeText(agent.getBadgeText());
            msg.setStageKey("act_1_roundtable");
            msg.setStageLabel(turnLabel);
            msg.setMessageRoleTag("ROUNDTABLE");
            msg.setContent(responseText);
            msg.setCreatedAt(now);
            msg.setProviderUsed(providerLabel);
            msg.setDurationMs(durationMs);
            msg.setEstimatedInputTokens(inTokens);
            msg.setEstimatedOutputTokens(outTokens);

            synchronized (room) {
                room.addUsage(inTokens, outTokens, durationMs);
                room.getMessages().add(msg);
                room.setUpdatedAt(now);
                storage.saveRoom(room);
            }
            transcript.add("[" + agent.getName() + "]: " + responseText);
            eventBus.publish(room.getId(), "message_stream_end", msg.toMap());
            eventBus.publish(room.getId(), "usage_updated", room.usageStatsMap());
        }
    }

    private void autoCompleteVideoPrep(MeetingRoom room) {
        try {
            storyboardService.extractAndBuildPrompts(room, false);
            storyboardService.generateAllVisuals(room, true);
            List<Map<String, Object>> shots = new ArrayList<>();
            room.getStoryboardShots().forEach(s -> shots.add(s.toMap()));
            List<Map<String, Object>> ings = new ArrayList<>();
            room.getFlowIngredients().forEach(i -> ings.add(i.toMap()));
            eventBus.publish(room.getId(), "storyboard_updated", Map.of("shots", shots));
            eventBus.publish(room.getId(), "ingredients_updated", Map.of("ingredients", ings));
        } catch (Exception ignored) {
        }
    }

    private String drainPendingInterjections(String roomId) {
        ConcurrentLinkedQueue<String> q = pendingInterjections.get(roomId);
        if (q == null || q.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        String item;
        while ((item = q.poll()) != null) {
            if (sb.length() > 0) sb.append(" | ");
            sb.append(item);
        }
        return sb.toString();
    }

    private static String deriveTitleFromTopic(String premise) {
        if (premise == null || premise.isBlank()) return "Dự án phim 7 AI mới";
        String firstLine = premise.split("\\R")[0].trim();
        if (firstLine.length() <= 54) return firstLine;
        return firstLine.substring(0, 52).trim() + "…";
    }

    private static String depthLabel(String depth) {
        return switch (depth) {
            case "FAST" -> "⚡ Nhanh (7 tổ triển khai thẳng)";
            case "DEEP_DEBATE" -> "🔥 Sâu (3 Hồi + Phản biện đối trọng v2)";
            default -> "🎬 Tiêu chuẩn 3 Hồi (Bàn tròn + 7 tổ + Tổng duyệt)";
        };
    }

    // =========================================================================
    // INTERNAL STAGE EXECUTION, DEBATES & STREAMING
    // =========================================================================
    private void executeStageInternal(MeetingRoom room, PipelineStage stage, String hostExtraNote,
                                      boolean runAutoDebate, AtomicBoolean cancelToken) {
        room.getStageStatuses().put(stage.getKey(), "RUNNING");
        storage.saveRoom(room);
        eventBus.publish(room.getId(), "stage_updated", Map.of(
                "stageKey", stage.getKey(),
                "status", "RUNNING",
                "parallel", stage.isParallel(),
                "agentIds", stage.getAgentIds()
        ));

        if (stage.isParallel() && stage.getAgentIds().size() > 1) {
            List<CompletableFuture<Void>> futures = new ArrayList<>();
            for (String agentId : stage.getAgentIds()) {
                AgentRole agent = storage.getAgent(agentId);
                futures.add(CompletableFuture.runAsync(() -> {
                    if (cancelToken.get()) return;
                    runStreamingDeliverableTurn(room, agent, stage, hostExtraNote, "DRAFT", "Nháp đầu", cancelToken);
                }, pipelineExecutor));
            }
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        } else {
            for (String agentId : stage.getAgentIds()) {
                if (cancelToken.get()) break;
                AgentRole agent = storage.getAgent(agentId);
                runStreamingDeliverableTurn(room, agent, stage, hostExtraNote, "DRAFT", "Nháp đầu", cancelToken);
                if (!cancelToken.get() && runAutoDebate) {
                    runCounterpartDebateLoop(room, stage, agent, cancelToken);
                }
            }
        }

        if (!cancelToken.get() && stage == PipelineStage.STAGE_2_WORLD_AND_CHARACTER) {
            try {
                storyboardService.extractFlowIngredients(room);
                List<Map<String, Object>> ings = new ArrayList<>();
                room.getFlowIngredients().forEach(i -> ings.add(i.toMap()));
                eventBus.publish(room.getId(), "ingredients_updated", Map.of("ingredients", ings));
            } catch (Exception ignored) {
            }
        }
        if (!cancelToken.get() && stage == PipelineStage.STAGE_5_STORYBOARD_DOP) {
            autoExtractStoryboardSafe(room);
        }

        String finalStageStatus = cancelToken.get() ? "PENDING" : "DONE";
        room.getStageStatuses().put(stage.getKey(), finalStageStatus);
        storage.saveRoom(room);
        eventBus.publish(room.getId(), "stage_updated", Map.of(
                "stageKey", stage.getKey(),
                "status", finalStageStatus,
                "parallel", stage.isParallel(),
                "agentIds", stage.getAgentIds()
        ));
    }

    /**
     * Counterpart Debate Loop:
     * 1. Assigned counterpart critic(s) review the author's latest active draft
     * 2. Director arbitrates (if Director isn't already critic or author)
     * 3. Author synthesizes feedback into a clean v(n+1) deliverable
     */
    private void runCounterpartDebateLoop(MeetingRoom room, PipelineStage stage, AgentRole author, AtomicBoolean cancelToken) {
        List<String> criticIds = getCriticsForStage(stage, author.getId());
        if (criticIds.isEmpty()) return;

        String delKey = StageDeliverable.makeKey(stage.getKey(), author.getId());
        StageDeliverable del = room.getDeliverables().get(delKey);
        String draftContent = del == null ? "" : del.getActiveContent();
        if (draftContent.isBlank()) return;

        List<String> critiquesSummary = new ArrayList<>();
        for (String criticId : criticIds) {
            if (cancelToken.get()) return;
            AgentRole critic = storage.getAgent(criticId);
            if (critic == null) continue;
            String roleTag = "director".equals(criticId) ? "ARBITRATION" : "CRITIQUE";
            String stageTag = "director".equals(criticId)
                    ? ("⚖ Đạo diễn phân xử — " + stage.getLabel())
                    : ("⚔ Phản biện đối trọng — " + stage.getLabel());

            String critiqueText = runStreamingCritiqueTurn(room, critic, author, stage, draftContent, critiquesSummary, roleTag, stageTag, cancelToken);
            if (critiqueText != null && !critiqueText.isBlank()) {
                critiquesSummary.add("### [" + critic.getName() + "]\n" + critiqueText);
            }
        }

        if (cancelToken.get() || critiquesSummary.isEmpty()) return;

        // Author revises draft into v(n+1) incorporating critique & arbitration
        String revisionDirective = "Hãy tiếp thu các điểm phản biện đối trọng và phân xử sau đây để xuất **Bản hoàn thiện mới** (giữ nguyên định dạng chuẩn của vai trò bạn, cuối bài thêm mục ngắn '### ✨ Điểm nâng cấp sau phản biện'):\n\n"
                + String.join("\n\n", critiquesSummary);
        runStreamingDeliverableTurn(room, author, stage, revisionDirective, "REVISION", "Sau phản biện đối trọng", cancelToken);
    }

    private void runStreamingDeliverableTurn(MeetingRoom room, AgentRole agent, PipelineStage stage,
                                             String hostOrRevisionNote, String roleTag, String versionSuffix,
                                             AtomicBoolean cancelToken) {
        String messageId = "msg-" + UUID.randomUUID().toString().substring(0, 8);
        String delKey = StageDeliverable.makeKey(stage.getKey(), agent.getId());
        int nextVerNum;
        synchronized (room) {
            StageDeliverable existing = room.getDeliverables().get(delKey);
            nextVerNum = existing == null ? 1 : (existing.getVersions().size() + 1);
        }

        String stageLabelDisplay = "REVISION".equals(roleTag)
                ? (stage.getLabel() + " (Bản v" + nextVerNum + ")")
                : stage.getLabel();

        broadcastStreamStart(room.getId(), messageId, agent, stage.getKey(), stageLabelDisplay, delKey, roleTag, nextVerNum);

        LlmConfig config = storage.getLlmConfig();
        long start = System.currentTimeMillis();
        String responseText;
        String providerLabel;
        int inTokens;
        int outTokens;

        String liveInterjection = drainPendingInterjections(room.getId());
        String combinedNote = combineNotes(hostOrRevisionNote, liveInterjection);

        if ("DEMO".equalsIgnoreCase(config.getProvider())) {
            String fullText = "REVISION".equals(roleTag)
                    ? demoSimulator.simulateRevisionV2(room, agent, stage)
                    : demoSimulator.simulateStage(room, agent, stage, combinedNote);
            responseText = streamDemoText(room.getId(), messageId, fullText, cancelToken);
            if (cancelToken.get()) return;
            providerLabel = "Demo Simulator";
            inTokens = LlmClientService.estimateTokens(room.getPremise()) + 280;
            outTokens = LlmClientService.estimateTokens(responseText);
        } else {
            String systemPrompt = buildStrictSystemPrompt(agent);
            String userPrompt = buildStageHandoffPrompt(room, agent, stage, combinedNote);
            try {
                LlmClientService.LlmResult res = llmClient.generateStream(
                        config, agent.getCustomModel(), systemPrompt, userPrompt,
                        delta -> eventBus.publish(room.getId(), "message_stream_chunk", Map.of("id", messageId, "delta", delta)),
                        (att, sec, reason) -> eventBus.publish(room.getId(), "rate_limit_wait",
                                Map.of("attempt", att, "waitSeconds", sec, "agentName", agent.getName(), "reason", reason)),
                        cancelToken
                );
                if (cancelToken.get()) return;
                responseText = res.text();
                providerLabel = res.providerLabel();
                inTokens = res.inputTokens();
                outTokens = res.outputTokens();
            } catch (Exception e) {
                throw new RuntimeException("Agent [" + agent.getName() + "] gọi LLM thất bại: " + e.getMessage(), e);
            }
        }

        long durationMs = System.currentTimeMillis() - start;
        String now = Instant.now().toString();

        MeetingMessage msg = new MeetingMessage();
        msg.setId(messageId);
        msg.setSenderType("AGENT");
        msg.setAgentId(agent.getId());
        msg.setSenderName(agent.getName());
        msg.setSenderSubtitle(agent.getEnglishTitle());
        msg.setColor(agent.getColor());
        msg.setBadgeText(agent.getBadgeText());
        msg.setStageKey(stage.getKey());
        msg.setStageLabel(stageLabelDisplay);
        msg.setDeliverableKey(delKey);
        msg.setMessageRoleTag(roleTag);
        msg.setContent(responseText);
        msg.setCreatedAt(now);
        msg.setProviderUsed(providerLabel);
        msg.setDurationMs(durationMs);
        msg.setEstimatedInputTokens(inTokens);
        msg.setEstimatedOutputTokens(outTokens);

        StageDeliverable updatedDel;
        synchronized (room) {
            updatedDel = room.getDeliverables().computeIfAbsent(delKey, k -> {
                StageDeliverable sd = new StageDeliverable();
                sd.setKey(k);
                sd.setStageKey(stage.getKey());
                sd.setStageLabel(stage.getLabel());
                sd.setAgentId(agent.getId());
                sd.setAgentName(agent.getName());
                sd.setColor(agent.getColor());
                return sd;
            });
            DeliverableVersion ver = updatedDel.addVersion(roleTag, versionSuffix, agent.getName(), responseText, now);
            updatedDel.setApproved(!room.isPauseForApproval());
            msg.setVersionNumber(ver.getVersion());

            room.addUsage(inTokens, outTokens, durationMs);
            room.getMessages().add(msg);
            room.setUpdatedAt(now);
            storage.saveRoom(room);
        }

        eventBus.publish(room.getId(), "message_stream_end", msg.toMap());
        eventBus.publish(room.getId(), "deliverable_updated", updatedDel.toMap());
        eventBus.publish(room.getId(), "usage_updated", room.usageStatsMap());
    }

    private String runStreamingCritiqueTurn(MeetingRoom room, AgentRole critic, AgentRole author,
                                            PipelineStage stage, String draftContent, List<String> priorCritiques,
                                            String roleTag, String stageTag, AtomicBoolean cancelToken) {
        String messageId = "msg-" + UUID.randomUUID().toString().substring(0, 8);
        broadcastStreamStart(room.getId(), messageId, critic, stage.getKey(), stageTag, "", roleTag, 0);

        LlmConfig config = storage.getLlmConfig();
        long start = System.currentTimeMillis();
        String responseText;
        String providerLabel;
        int inTokens;
        int outTokens;

        if ("DEMO".equalsIgnoreCase(config.getProvider())) {
            String fullText = demoSimulator.simulateCounterpartCritique(room, critic, author, stage);
            responseText = streamDemoText(room.getId(), messageId, fullText, cancelToken);
            if (cancelToken.get()) return null;
            providerLabel = "Demo Simulator";
            inTokens = LlmClientService.estimateTokens(draftContent) + 180;
            outTokens = LlmClientService.estimateTokens(responseText);
        } else {
            String systemPrompt = buildStrictSystemPrompt(critic);
            StringBuilder up = new StringBuilder();
            up.append("=== PHIÊN PHẢN BIỆN ĐỐI TRỌNG TRONG PHÒNG HỌP 7 AI ===\n");
            up.append("Dự án: ").append(room.getTitle()).append(" | Thời lượng: ").append(orUnspecified(room.getTargetDuration()))
                    .append(" | Quy mô: ").append(orUnspecified(room.getProductionScale())).append("\n\n");
            up.append("=== BẢN NHÁP CỦA [").append(author.getName()).append("] Ở ").append(stage.getLabel()).append(" ===\n");
            up.append(draftContent).append("\n\n");
            if (!priorCritiques.isEmpty()) {
                up.append("=== Ý KIẾN PHẢN BIỆN TRƯỚC ĐÓ ===\n").append(String.join("\n\n", priorCritiques)).append("\n\n");
            }
            if ("director".equals(critic.getId())) {
                up.append("Với vai trò **Đạo diễn & Sản xuất**, hãy phân xử ngắn gọn: điểm nào hay cần giữ nguyên, 2–3 điểm bắt buộc chỉnh ở bản v2, không tự viết thay tổ chuyên môn.");
            } else {
                up.append("Với vai trò **").append(critic.getName()).append("**, hãy phản biện ngắn gọn, sắc bén (tối đa 3 điểm cụ thể) trên bản nháp trên theo đúng góc nhìn chuyên môn của bạn mà KHÔNG lấn sân viết thay tác giả.");
            }
            try {
                LlmClientService.LlmResult res = llmClient.generateStream(
                        config, critic.getCustomModel(), systemPrompt, up.toString(),
                        delta -> eventBus.publish(room.getId(), "message_stream_chunk", Map.of("id", messageId, "delta", delta)),
                        cancelToken
                );
                if (cancelToken.get()) return null;
                responseText = res.text();
                providerLabel = res.providerLabel();
                inTokens = res.inputTokens();
                outTokens = res.outputTokens();
            } catch (Exception e) {
                throw new RuntimeException("Agent [" + critic.getName() + "] phản biện thất bại: " + e.getMessage(), e);
            }
        }

        long durationMs = System.currentTimeMillis() - start;
        String now = Instant.now().toString();
        MeetingMessage msg = new MeetingMessage();
        msg.setId(messageId);
        msg.setSenderType("AGENT");
        msg.setAgentId(critic.getId());
        msg.setSenderName(critic.getName());
        msg.setSenderSubtitle(critic.getEnglishTitle());
        msg.setColor(critic.getColor());
        msg.setBadgeText(critic.getBadgeText());
        msg.setStageKey(stage.getKey());
        msg.setStageLabel(stageTag);
        msg.setMessageRoleTag(roleTag);
        msg.setContent(responseText);
        msg.setCreatedAt(now);
        msg.setProviderUsed(providerLabel);
        msg.setDurationMs(durationMs);
        msg.setEstimatedInputTokens(inTokens);
        msg.setEstimatedOutputTokens(outTokens);

        synchronized (room) {
            room.addUsage(inTokens, outTokens, durationMs);
            room.getMessages().add(msg);
            room.setUpdatedAt(now);
            storage.saveRoom(room);
        }
        eventBus.publish(room.getId(), "message_stream_end", msg.toMap());
        eventBus.publish(room.getId(), "usage_updated", room.usageStatsMap());
        return responseText;
    }

    private void invokeStreamingDirectReply(MeetingRoom room, AgentRole agent, String userQuestion,
                                            String stageLabel, AtomicBoolean cancelToken) {
        String messageId = "msg-" + UUID.randomUUID().toString().substring(0, 8);
        broadcastStreamStart(room.getId(), messageId, agent, "discussion", stageLabel, "", "DISCUSSION", 0);

        LlmConfig config = storage.getLlmConfig();
        long start = System.currentTimeMillis();
        String responseText;
        String providerLabel;
        int inTokens;
        int outTokens;

        if ("DEMO".equalsIgnoreCase(config.getProvider())) {
            String fullText = demoSimulator.simulateDirectReply(room, agent, userQuestion);
            responseText = streamDemoText(room.getId(), messageId, fullText, cancelToken);
            if (cancelToken.get()) return;
            providerLabel = "Demo Simulator";
            inTokens = LlmClientService.estimateTokens(userQuestion) + 220;
            outTokens = LlmClientService.estimateTokens(responseText);
        } else {
            String systemPrompt = buildStrictSystemPrompt(agent);
            String userPrompt = buildDirectChatPrompt(room, agent, userQuestion);
            try {
                LlmClientService.LlmResult res = llmClient.generateStream(
                        config, agent.getCustomModel(), systemPrompt, userPrompt,
                        delta -> eventBus.publish(room.getId(), "message_stream_chunk", Map.of("id", messageId, "delta", delta)),
                        cancelToken
                );
                if (cancelToken.get()) return;
                responseText = res.text();
                providerLabel = res.providerLabel();
                inTokens = res.inputTokens();
                outTokens = res.outputTokens();
            } catch (Exception e) {
                throw new RuntimeException("Agent [" + agent.getName() + "] gọi LLM thất bại: " + e.getMessage(), e);
            }
        }

        long durationMs = System.currentTimeMillis() - start;
        String now = Instant.now().toString();
        MeetingMessage msg = new MeetingMessage();
        msg.setId(messageId);
        msg.setSenderType("AGENT");
        msg.setAgentId(agent.getId());
        msg.setSenderName(agent.getName());
        msg.setSenderSubtitle(agent.getEnglishTitle());
        msg.setColor(agent.getColor());
        msg.setBadgeText(agent.getBadgeText());
        msg.setStageKey("discussion");
        msg.setStageLabel(stageLabel);
        msg.setMessageRoleTag("DISCUSSION");
        msg.setContent(responseText);
        msg.setCreatedAt(now);
        msg.setProviderUsed(providerLabel);
        msg.setDurationMs(durationMs);
        msg.setEstimatedInputTokens(inTokens);
        msg.setEstimatedOutputTokens(outTokens);

        synchronized (room) {
            room.addUsage(inTokens, outTokens, durationMs);
            room.getMessages().add(msg);
            room.setUpdatedAt(now);
            storage.saveRoom(room);
        }
        eventBus.publish(room.getId(), "message_stream_end", msg.toMap());
        eventBus.publish(room.getId(), "usage_updated", room.usageStatsMap());
    }

    private void broadcastStreamStart(String roomId, String messageId, AgentRole agent, String stageKey,
                                      String stageLabel, String deliverableKey, String roleTag, int versionNumber) {
        eventBus.publish(roomId, "agent_thinking", Map.of(
                "agentId", agent.getId(),
                "agentName", agent.getName(),
                "color", agent.getColor(),
                "stageKey", stageKey,
                "stageLabel", stageLabel
        ));
        Map<String, Object> startPayload = new LinkedHashMap<>();
        startPayload.put("id", messageId);
        startPayload.put("senderType", "AGENT");
        startPayload.put("agentId", agent.getId());
        startPayload.put("senderName", agent.getName());
        startPayload.put("senderSubtitle", agent.getEnglishTitle());
        startPayload.put("color", agent.getColor());
        startPayload.put("badgeText", agent.getBadgeText());
        startPayload.put("stageKey", stageKey);
        startPayload.put("stageLabel", stageLabel);
        startPayload.put("deliverableKey", deliverableKey == null ? "" : deliverableKey);
        startPayload.put("messageRoleTag", roleTag == null ? "" : roleTag);
        startPayload.put("versionNumber", versionNumber);
        startPayload.put("createdAt", Instant.now().toString());
        eventBus.publish(roomId, "message_stream_start", startPayload);
    }

    private String streamDemoText(String roomId, String messageId, String fullText, AtomicBoolean cancelToken) {
        if (fullText == null) return "";
        int len = fullText.length();
        int chunkSize = Math.max(40, len / 14);
        int pos = 0;
        while (pos < len && !cancelToken.get()) {
            int end = Math.min(len, pos + chunkSize);
            String delta = fullText.substring(pos, end);
            eventBus.publish(roomId, "message_stream_chunk", Map.of("id", messageId, "delta", delta));
            pos = end;
            sleepInterruptibly(28, cancelToken);
        }
        return fullText;
    }

    private void markDownstreamStagesStale(MeetingRoom room, PipelineStage editedStage) {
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

    private void autoExtractStoryboardSafe(MeetingRoom room) {
        try {
            List<StoryboardShot> shots = storyboardService.extractAndBuildPrompts(room, false);
            List<Map<String, Object>> serialized = new ArrayList<>();
            for (StoryboardShot s : shots) serialized.add(s.toMap());
            eventBus.publish(room.getId(), "storyboard_updated", Map.of("shots", serialized));
        } catch (Exception ignored) {
        }
    }

    private static boolean isCoreDebateStage(PipelineStage stage) {
        return stage == PipelineStage.STAGE_3_SCREENPLAY_DIALOGUE || stage == PipelineStage.STAGE_5_STORYBOARD_DOP;
    }

    private static List<String> getCriticsForStage(PipelineStage stage, String authorId) {
        return switch (stage) {
            case STAGE_1_DIRECTOR_VISION -> List.of("character", "art");
            case STAGE_2_WORLD_AND_CHARACTER -> List.of("director");
            case STAGE_3_SCREENPLAY_DIALOGUE -> List.of("character", "director");
            case STAGE_4_AUDIO_SCRIPT -> List.of("editor");
            case STAGE_5_STORYBOARD_DOP -> List.of("editor", "art");
            case STAGE_6_POST_EDIT_SOUND -> List.of("director");
            case STAGE_7_DIRECTOR_SIGNOFF -> List.of("character", "editor");
        };
    }

    private String buildStrictSystemPrompt(AgentRole agent) {
        StringBuilder sb = new StringBuilder();
        sb.append(agent.getSystemPrompt()).append("\n\n");
        sb.append("# NGUYÊN TẮC PHÒNG HỌP 7 AI (CHIA ROLE RẠCH RÒI)\n");
        sb.append("Bạn đang ngồi họp chung phòng với 6 chuyên gia khác trong đoàn làm phim:\n");
        for (AgentRole peer : storage.getAllAgents()) {
            sb.append("- ").append(peer.getName()).append(" (").append(peer.getDepartment()).append(")");
            if (peer.getId().equals(agent.getId())) sb.append("  <-- ĐÂY LÀ VAI TRÒ CỦA BẠN");
            sb.append("\n");
        }
        sb.append("\nQUY TẮC TUYỆT ĐỐI:\n");
        sb.append("1. Chỉ thực hiện đúng phần việc của [").append(agent.getName()).append("], KHÔNG lấn sân sang đầu việc của 6 tổ còn lại.\n");
        sb.append("2. Trình bày bằng tiếng Việt rõ ràng bằng Markdown, tuân thủ chính xác ĐỊNH DẠNG ĐẦU RA trong vai trò của bạn.\n");
        sb.append("3. Nếu cần tổ khác bổ sung chi tiết ngoài phạm vi, hãy ghi rõ mục bàn giao cho tổ đó thay vì tự làm thay.");
        return sb.toString();
    }

    private String buildStageHandoffPrompt(MeetingRoom room, AgentRole agent, PipelineStage stage, String hostExtraNote) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== THÔNG TIN DỰ ÁN TRONG PHÒNG HỌP ===\n");
        sb.append("Tên dự án: ").append(room.getTitle()).append("\n");
        sb.append("Đề bài đầu vào: ").append(room.getPremise()).append("\n");
        sb.append("Thời lượng mục tiêu: ").append(orUnspecified(room.getTargetDuration())).append("\n");
        sb.append("Khán giả mục tiêu: ").append(orUnspecified(room.getTargetAudience())).append("\n");
        sb.append("Quy mô / Ngân sách sản xuất: ").append(orUnspecified(room.getProductionScale())).append("\n");
        if (!room.getAttachedReferenceText().isBlank()) {
            sb.append("Tài liệu đính kèm từ Chủ tọa:\n").append(room.getAttachedReferenceText()).append("\n");
        }
        if (!room.getHostInterjections().isEmpty()) {
            sb.append("\n=== CHỈ ĐẠO XEN NGANG BẮT BUỘC TỪ CHỦ TỌA ===\n");
            for (String inter : room.getHostInterjections()) {
                sb.append("- ").append(inter).append("\n");
            }
        }
        // Include Act 1 Creative Lock if roundtable ran
        String creativeLock = findCreativeLock(room);
        if (!creativeLock.isBlank()) {
            sb.append("\n=== BIÊN BẢN CHỐT BÀN TRÒN HỒI 1 (CREATIVE LOCK) ===\n").append(creativeLock).append("\n");
        }
        sb.append("\n");

        if (!stage.getUpstreamStageKeys().isEmpty()) {
            sb.append("=== HỒ SƠ BÀN GIAO CHÍNH THỨC (PHIÊN BẢN ĐANG CHỐT) TỪ CÁC CHẶNG TRƯỚC ===\n");
            for (String upstreamKey : stage.getUpstreamStageKeys()) {
                PipelineStage upStage = PipelineStage.byKey(upstreamKey);
                if (upStage == null) continue;
                for (String aid : upStage.getAgentIds()) {
                    StageDeliverable del = room.getDeliverables().get(StageDeliverable.makeKey(upStage.getKey(), aid));
                    if (del != null && !del.getActiveContent().isBlank()) {
                        sb.append("\n--- [").append(del.getAgentName()).append(" | ").append(upStage.getLabel())
                                .append(" | v").append(del.getActiveVersion()).append("] ---\n");
                        sb.append(del.getActiveContent()).append("\n");
                    }
                }
            }
            sb.append("\n");
        }

        sb.append("=== NHIỆM VỤ LƯỢT PHÁT BIỂU NÀY ===\n");
        sb.append("Chặng hiện tại: ").append(stage.getLabel()).append("\n");
        if (stage == PipelineStage.STAGE_1_DIRECTOR_VISION) {
            sb.append("LƯU Ý QUAN TRỌNG CHO CHẾ ĐỘ TỰ ĐỘNG: Nếu Chủ tọa chưa chỉ định cụ thể Thời lượng, Khán giả hoặc Ngân sách, HÃY TỰ ĐỀ XUẤT VÀ CHỐT NGAY thông số tối ưu hợp lý nhất để các tổ sau triển khai ngay — KHÔNG dừng lại để hỏi Chủ tọa.\n");
        }
        if (stage == PipelineStage.STAGE_7_DIRECTOR_SIGNOFF) {
            sb.append("Đây là lượt TỔNG DUYỆT (Final Sign-off). Hãy rà soát tính nhất quán giữa tất cả 6 bộ phận phía trên, chỉ ra điểm khớp/điểm cần chỉnh (nếu có), chấm điểm khả thi sản xuất và đưa ra quyết định bấm máy.");
        } else {
            sb.append("Hãy hoàn thành trọn vẹn phần bàn giao của vai trò **").append(agent.getName())
                    .append("** cho dự án này, khớp chặt với tầm nhìn và phiên bản đang chốt của các chặng trước.");
        }
        if (hostExtraNote != null && !hostExtraNote.isBlank()) {
            sb.append("\n\n=== CHỈ ĐẠO BỔ SUNG / PHẢN BIỆN CẦN TIẾP THU ===\n").append(hostExtraNote.trim());
        }
        return sb.toString();
    }

    private String buildDirectChatPrompt(MeetingRoom room, AgentRole agent, String userQuestion) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== THÔNG TIN DỰ ÁN ===\n");
        sb.append("Tên dự án: ").append(room.getTitle()).append("\n");
        sb.append("Đề bài: ").append(room.getPremise()).append("\n");
        sb.append("Thời lượng: ").append(orUnspecified(room.getTargetDuration()))
                .append(" | Khán giả: ").append(orUnspecified(room.getTargetAudience()))
                .append(" | Quy mô: ").append(orUnspecified(room.getProductionScale())).append("\n\n");

        sb.append("=== HỒ SƠ CÁC CHẶNG HIỆN TẠI ===\n");
        for (PipelineStage st : PipelineStage.values()) {
            for (String aid : st.getAgentIds()) {
                StageDeliverable del = room.getDeliverables().get(StageDeliverable.makeKey(st.getKey(), aid));
                if (del != null && !del.getActiveContent().isBlank()) {
                    sb.append("[").append(del.getAgentName()).append(" - v").append(del.getActiveVersion()).append("]:\n")
                            .append(del.getActiveContent()).append("\n\n");
                }
            }
        }

        sb.append("=== YÊU CẦU TRỰC TIẾP TỪ CHỦ TỌA GỬI RIÊNG CHO [").append(agent.getName()).append("] ===\n");
        sb.append(userQuestion);
        return sb.toString();
    }

    private void appendAndBroadcastMessage(MeetingRoom room, MeetingMessage msg) {
        synchronized (room) {
            room.getMessages().add(msg);
            room.setUpdatedAt(Instant.now().toString());
            storage.saveRoom(room);
        }
        eventBus.publish(room.getId(), "message_added", msg.toMap());
    }

    private MeetingMessage createHostMessage(String content, String stageKey, String stageLabel, String targetAgentId) {
        MeetingMessage m = new MeetingMessage();
        m.setId("msg-" + UUID.randomUUID().toString().substring(0, 8));
        m.setSenderType("USER");
        m.setSenderName("Chủ tọa (Bạn)");
        m.setSenderSubtitle("Executive Host");
        m.setColor("#E2E8F0");
        m.setBadgeText("BẠN");
        m.setStageKey(stageKey);
        m.setStageLabel(stageLabel);
        m.setTargetAgentId(targetAgentId == null ? "" : targetAgentId);
        m.setContent(content);
        m.setCreatedAt(Instant.now().toString());
        m.setProviderUsed("USER");
        return m;
    }

    private void handleRunError(MeetingRoom room, Exception ex) {
        String message = ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage();
        if (message == null || message.isBlank()) message = ex.toString();

        MeetingMessage errMsg = new MeetingMessage();
        errMsg.setId("msg-" + UUID.randomUUID().toString().substring(0, 8));
        errMsg.setSenderType("SYSTEM");
        errMsg.setSenderName("Hệ thống Phòng họp");
        errMsg.setSenderSubtitle("Cảnh báo điều phối");
        errMsg.setColor("#EF4444");
        errMsg.setBadgeText("ERR");
        errMsg.setStageKey("error");
        errMsg.setStageLabel("Lỗi thực thi");
        errMsg.setContent("**Không thể hoàn thành lượt phát biểu:** " + message + "\n\nHệ thống đã giữ nguyên tiến độ các chặng đã hoàn thành. Hãy kiểm tra lại API Key/Model trong **Cài đặt AI** hoặc chuyển sang **Demo Simulator**.");
        errMsg.setCreatedAt(Instant.now().toString());
        errMsg.setProviderUsed("SYSTEM");

        for (Map.Entry<String, String> entry : room.getStageStatuses().entrySet()) {
            if ("RUNNING".equals(entry.getValue())) entry.setValue("PENDING");
        }
        room.setStatus("PAUSED");
        appendAndBroadcastMessage(room, errMsg);
        eventBus.publish(room.getId(), "meeting_error", Map.of("message", message));
        eventBus.publish(room.getId(), "room_updated", room.toSummaryMap());
    }

    private AtomicBoolean acquireRunLock(String roomId) {
        AtomicBoolean token = new AtomicBoolean(false);
        AtomicBoolean existing = activeCancelTokens.putIfAbsent(roomId, token);
        if (existing != null) {
            throw new IllegalStateException("Phòng họp đang có AI phát biểu. Vui lòng đợi hoặc nhấn Dừng họp.");
        }
        return token;
    }

    private void releaseRunLock(String roomId, AtomicBoolean token) {
        activeCancelTokens.remove(roomId, token);
    }

    private MeetingRoom requireRoom(String roomId) {
        MeetingRoom room = storage.getRoom(roomId);
        if (room == null) throw new IllegalArgumentException("Không tìm thấy phòng họp: " + roomId);
        return room;
    }

    private PipelineStage requireStage(String stageKey) {
        PipelineStage stage = PipelineStage.byKey(stageKey);
        if (stage == null) throw new IllegalArgumentException("Không tìm thấy chặng họp: " + stageKey);
        return stage;
    }

    private String resolveTargetAgentId(String explicitTarget, String text) {
        if (explicitTarget != null && !explicitTarget.isBlank() && !"auto".equalsIgnoreCase(explicitTarget)) {
            return explicitTarget.trim();
        }
        String lower = text.toLowerCase();
        for (AgentRole role : storage.getAllAgents()) {
            if (!role.getShortTag().isBlank() && lower.contains(role.getShortTag().toLowerCase())) {
                return role.getId();
            }
        }
        if (lower.contains("@all") || lower.contains("@toandoan")) return "all";
        return "director";
    }

    private String getAgentDisplayName(String agentId) {
        AgentRole role = storage.getAgent(agentId);
        return role == null ? "Đạo diễn & Sản xuất" : role.getName();
    }

    private static void sleepInterruptibly(long ms, AtomicBoolean cancelToken) {
        long deadline = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < deadline && !cancelToken.get()) {
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static String findCreativeLock(MeetingRoom room) {
        String latest = "";
        for (MeetingMessage m : room.getMessages()) {
            if ("act_1_roundtable".equals(m.getStageKey()) && "director".equals(m.getAgentId())) {
                latest = m.getContent();
            }
        }
        return latest;
    }

    private static String combineNotes(String base, String liveInterjection) {
        if (liveInterjection == null || liveInterjection.isBlank()) return base;
        if (base == null || base.isBlank()) return "Chỉ đạo xen ngang mới từ Chủ tọa: " + liveInterjection;
        return base + "\n\nChỉ đạo xen ngang mới từ Chủ tọa: " + liveInterjection;
    }

    private static String orUnspecified(String s) {
        return (s == null || s.isBlank()) ? "Chưa chỉ định" : s;
    }

    private static String csvEscape(String s) {
        if (s == null) return "\"\"";
        return "\"" + s.replace("\"", "\"\"").replace("\r\n", " ").replace("\n", " ") + "\"";
    }

    private static String htmlEscape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String renderSimplePrintHtml(String md) {
        if (md == null) return "";
        String[] lines = md.replace("\r\n", "\n").split("\n");
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < lines.length) {
            String line = lines[i];
            if (line.trim().isEmpty()) { i++; continue; }
            if (line.startsWith("```")) {
                StringBuilder buf = new StringBuilder();
                i++;
                while (i < lines.length && !lines[i].startsWith("```")) {
                    buf.append(lines[i]).append("\n");
                    i++;
                }
                i++;
                out.append("<pre>").append(htmlEscape(buf.toString())).append("</pre>");
                continue;
            }
            if (line.contains("|") && i + 1 < lines.length && lines[i + 1].trim().matches("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)+\\|?$")) {
                String[] headers = line.trim().replaceAll("^\\||\\|$", "").split("\\|");
                out.append("<table><thead><tr>");
                for (String h : headers) out.append("<th>").append(htmlEscape(h.trim())).append("</th>");
                out.append("</tr></thead><tbody>");
                i += 2;
                while (i < lines.length && lines[i].contains("|") && !lines[i].trim().isEmpty()) {
                    String[] cols = lines[i].trim().replaceAll("^\\||\\|$", "").split("\\|");
                    out.append("<tr>");
                    for (int c = 0; c < headers.length; c++) {
                        out.append("<td>").append(htmlEscape(c < cols.length ? cols[c].trim() : "")).append("</td>");
                    }
                    out.append("</tr>");
                    i++;
                }
                out.append("</tbody></table>");
                continue;
            }
            if (line.startsWith("### ")) {
                out.append("<h4>").append(htmlEscape(line.substring(4))).append("</h4>");
                i++;
                continue;
            }
            if (line.startsWith("- ") || line.startsWith("* ")) {
                out.append("<ul>");
                while (i < lines.length && (lines[i].trim().startsWith("- ") || lines[i].trim().startsWith("* "))) {
                    String item = lines[i].trim().substring(2);
                    out.append("<li>").append(inlineBold(htmlEscape(item))).append("</li>");
                    i++;
                }
                out.append("</ul>");
                continue;
            }
            out.append("<p>").append(inlineBold(htmlEscape(line))).append("</p>");
            i++;
        }
        return out.toString();
    }

    private static String inlineBold(String escaped) {
        return escaped.replaceAll("\\*\\*([^*]+)\\*\\*", "<strong>$1</strong>");
    }

    public void shutdown() {
        for (AtomicBoolean token : activeCancelTokens.values()) {
            token.set(true);
        }
        pipelineExecutor.shutdownNow();
    }
}
