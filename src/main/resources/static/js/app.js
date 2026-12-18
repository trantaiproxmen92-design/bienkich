(function () {
    "use strict";

    const AI_STUDIO_URL = "https://aistudio.google.com/prompts/new_chat";
    const DEFAULT_FLOW_URL = "https://flow.google.com/u/5/project/a54a8096-11c9-41b7-8756-217001f1a348/chat/new";
    const FLOW_IMAGE_MODEL = "Nano Banana 3";
    const DEFAULT_FLOW_VIDEO_MODEL = "Veo 3.1 Lite [Lower Priority]";

    const state = {
        agents: [],
        agentsById: {},
        pipelineStages: [],
        rooms: [],
        currentRoom: null,
        videoConfig: {
            provider: "GOOGLE_FLOW",
            flowProjectUrl: DEFAULT_FLOW_URL,
            flowImageModel: FLOW_IMAGE_MODEL,
            flowVideoModel: DEFAULT_FLOW_VIDEO_MODEL,
            hasMuseCookie: false,
            museCookieMasked: "",
            museEndpointUrl: "",
            museWebUrl: "https://muse.ai",
            promptFieldName: "prompt",
            aspectRatio: "16:9",
            defaultDurationSec: 8
        },
        ffmpegAvailable: false,
        activeTab: "meeting",
        roleFilter: "ALL",
        cockpitMode: "master", // "master" (1-click 7 AI) or "single" (stage-by-stage)
        cockpitCollapsed: false,
        pipelineCollapsed: false,
        silentViewActive: false,
        currentPacket: null,
        currentMasterPacket: null,
        seqIndex: -1,
        seqPlaying: false,
        sse: null
    };

    const PRESETS = {
        night_guard: {
            title: "Đêm Trực Giao Thừa — Phim ngắn 60s",
            premise: "Phim ngắn 60 giây về một chú bảo vệ lớn tuổi trực ca đêm 30 Tết tại tòa nhà văn phòng vắng tanh, nhớ cô con gái đi học xa, rồi bất ngờ nhận được một món quà giản dị đúng khoảnh khắc pháo hoa nổ.",
            targetDuration: "60 giây",
            targetAudience: "Gia đình & người trẻ đi học, đi làm xa nhà",
            productionScale: "Siêu tối giản, 1 sảnh văn phòng đêm, 2 diễn viên"
        },
        van_con_nong: {
            title: "Vẫn Còn Nóng — Phim ngắn 60s",
            premise: "Làm một phim ngắn 60 giây tên \"Vẫn Còn Nóng\" về áp lực người trẻ đi làm xa nhà và tình cảm âm thầm của người cha. Yêu cầu ngân sách siêu nhỏ, quay gọn trong 1 đêm tại Hà Nội.",
            targetDuration: "60 giây (8 cú máy)",
            targetAudience: "Người trẻ 22–32 tuổi đi làm xa gia đình",
            productionScale: "Ngân sách siêu nhỏ, quay gọn 1 đêm tại Hà Nội (2 bối cảnh gần nhau)"
        },
        tvc_coffee: {
            title: "TVC 30s — Ly Cà Phê Sáng Sài Gòn",
            premise: "TVC 30 giây kể về nhịp sống buổi sáng 5h30 tại một con hẻm Sài Gòn, nơi mùi cà phê phin đánh thức sự kết nối giữa cô chủ quán lớn tuổi và anh kỹ sư trẻ mới thức trắng đêm hoàn thành dự án.",
            targetDuration: "30 giây",
            targetAudience: "Nhân viên văn phòng & người trẻ đô thị 20–35 tuổi",
            productionScale: "Ngân sách vừa, quay 1 buổi sáng tại quán hẻm thực tế, 2 diễn viên"
        },
        last_train: {
            title: "Chuyến Tàu Cuối — Phim ngắn tâm lý 3 phút",
            premise: "Hai người bạn thân cũ tình cờ gặp lại nhau trên chuyến tàu đêm cuối cùng rời thành phố sau 5 năm không liên lạc vì một hiểu lầm chưa từng được nói ra.",
            targetDuration: "3 phút",
            targetAudience: "Khán giả yêu phim độc lập & tâm lý 18–35 tuổi",
            productionScale: "Phim độc lập kinh phí thấp, bối cảnh 1 toa tàu đêm, 2 diễn viên chính"
        }
    };

    const $ = (id) => document.getElementById(id);

    function currentFlowUrl() {
        return (state.videoConfig && state.videoConfig.flowProjectUrl) || DEFAULT_FLOW_URL;
    }

    function currentFlowVideoModel() {
        return (state.videoConfig && state.videoConfig.flowVideoModel) || DEFAULT_FLOW_VIDEO_MODEL;
    }

    async function api(path, options = {}) {
        const res = await fetch(path, {
            headers: { "Content-Type": "application/json; charset=utf-8", ...(options.headers || {}) },
            ...options
        });
        const text = await res.text();
        let data = {};
        try { data = text ? JSON.parse(text) : {}; } catch (e) { data = { raw: text }; }
        if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
        return data;
    }

    function showToast(msg, type = "info") {
        const el = document.createElement("div");
        el.className = "toast " + type;
        el.textContent = msg;
        $("toastContainer").appendChild(el);
        setTimeout(() => el.remove(), 4400);
    }

    function openModal(id) { $(id).classList.remove("hidden"); }
    function closeModal(id) { $(id).classList.add("hidden"); }

    // =========================================================================
    // THEME
    // =========================================================================
    function applySavedTheme() {
        const saved = localStorage.getItem("studio_theme") || "dark";
        document.documentElement.setAttribute("data-theme", saved);
        $("btnToggleTheme").textContent = saved === "light" ? "☀️" : "🌙";
    }

    function toggleTheme() {
        const cur = document.documentElement.getAttribute("data-theme") || "dark";
        const next = cur === "dark" ? "light" : "dark";
        document.documentElement.setAttribute("data-theme", next);
        localStorage.setItem("studio_theme", next);
        $("btnToggleTheme").textContent = next === "light" ? "☀️" : "🌙";
    }

    // =========================================================================
    // BOOTSTRAP
    // =========================================================================
    async function init() {
        applySavedTheme();
        bindStaticEvents();
        try {
            const data = await api("/api/bootstrap");
            state.agents = data.agents || [];
            rebuildAgentMap();
            state.pipelineStages = data.pipelineStages || [];
            state.rooms = data.rooms || [];
            if (data.videoConfig) state.videoConfig = { ...state.videoConfig, ...data.videoConfig };
            state.ffmpegAvailable = Boolean(data.ffmpegAvailable);

            renderProviderPillAndFlowLinks();
            renderAgentRoster();
            renderSelectDropdowns();
            renderRoleFilterBar();
            renderRolesTab();
            renderRoomList();

            if (state.rooms.length > 0) {
                await selectRoom(state.rooms[0].id);
            } else {
                renderCurrentRoom();
            }
        } catch (err) {
            showToast("Không thể khởi tạo dữ liệu: " + err.message, "error");
        }
    }

    function rebuildAgentMap() {
        state.agentsById = {};
        state.agents.forEach(a => { state.agentsById[a.id] = a; });
    }

    function renderProviderPillAndFlowLinks() {
        const vc = state.videoConfig || {};
        const isMuse = vc.provider === "MUSE_COOKIE";
        const vidModel = currentFlowVideoModel();
        const shortVid = vidModel === "Veo 3.1 Lite [Lower Priority]" ? "Veo 3.1 Lite [LP]" : vidModel;

        $("videoProviderDot").classList.toggle("live", !isMuse || Boolean(vc.hasMuseCookie));
        $("videoProviderLabel").textContent = isMuse
            ? (vc.hasMuseCookie ? "Muse • Login Cookie" : "Muse • Chưa dán Cookie")
            : ("Flow • " + shortVid);

        const url = currentFlowUrl();
        ["btnOpenFlowHeader", "btnOpenFlowBar", "btnOpenFlowIngredients"].forEach(id => {
            if ($(id)) $(id).href = url;
        });

        // Sync Flow Video Model pills (3 exact options)
        document.querySelectorAll(".flow-vpill").forEach(btn => {
            btn.classList.toggle("active", btn.dataset.flowVideo === vidModel);
        });
        if ($("shotsActiveModelHint")) {
            $("shotsActiveModelHint").innerHTML = `Ảnh: <strong>${FLOW_IMAGE_MODEL}</strong> • Video đang chọn: <strong>${StudioMarkdown.escapeHtml(vidModel)}</strong>`;
        }
        if ($("museCookieStatusBadge")) {
            const mb = $("museCookieStatusBadge");
            mb.classList.toggle("active", isMuse && Boolean(vc.hasMuseCookie));
            mb.textContent = isMuse
                ? (vc.hasMuseCookie ? "🍪 Muse Cookie: Sẵn sàng" : "🍪 Muse Cookie: Chưa dán")
                : "🌊 Đang dùng Google Flow";
        }
    }

    // =========================================================================
    // ROOM SELECTION & SSE
    // =========================================================================
    async function selectRoom(roomId) {
        try {
            const data = await api("/api/rooms/" + encodeURIComponent(roomId));
            state.currentRoom = data.room;
            const oc = data.room && data.room.oneClickState;
            state.silentViewActive = Boolean(oc && oc.silentViewMode && (oc.active || oc.phase === "DONE" || oc.phase === "ERROR"));
            state.roleFilter = "ALL";
            state.seqIndex = -1;
            state.seqPlaying = false;
            renderRoomList();
            renderRoleFilterBar();
            renderCurrentRoom();
            connectSse(roomId);
            await Promise.all([
                loadMasterPacket(""),
                loadAiStudioPacket("", "", "", "")
            ]);
            if (!state.silentViewActive) scrollFeedToBottom();
        } catch (err) {
            showToast("Lỗi tải phòng họp: " + err.message, "error");
        }
    }

    function connectSse(roomId) {
        if (state.sse) { state.sse.close(); state.sse = null; }
        const indicator = $("sseIndicator");
        indicator.textContent = "● ...";
        indicator.classList.add("offline");

        const es = new EventSource("/api/rooms/" + encodeURIComponent(roomId) + "/stream");
        state.sse = es;

        es.addEventListener("connected", () => {
            indicator.textContent = "● Live";
            indicator.classList.remove("offline");
        });

        es.addEventListener("message_added", (e) => {
            const msg = JSON.parse(e.data);
            if (!state.currentRoom || state.currentRoom.id !== roomId) return;
            upsertRoomMessage(msg);
            renderMeetingFeed();
            if (state.activeTab === "bible") renderBibleTab();
            scrollFeedToBottom();
        });

        es.addEventListener("deliverable_updated", (e) => {
            const del = JSON.parse(e.data);
            if (!state.currentRoom || state.currentRoom.id !== roomId) return;
            state.currentRoom.deliverables = state.currentRoom.deliverables || {};
            state.currentRoom.deliverables[del.key] = del;
            renderMeetingFeed();
            if (state.activeTab === "bible") renderBibleTab();
        });

        es.addEventListener("storyboard_updated", (e) => {
            const payload = JSON.parse(e.data);
            if (!state.currentRoom || state.currentRoom.id !== roomId) return;
            state.currentRoom.storyboardShots = payload.shots || [];
            renderStoryboardCount();
            renderVideoStudioTab();
            if (state.silentViewActive) renderOneClickHud();
        });

        es.addEventListener("oneclick_progress", (e) => {
            const payload = JSON.parse(e.data);
            if (!state.currentRoom || state.currentRoom.id !== roomId) return;
            if (payload.oneClickState) state.currentRoom.oneClickState = payload.oneClickState;
            if (payload.finalVideoUrl !== undefined) state.currentRoom.finalVideoUrl = payload.finalVideoUrl;
            if (payload.oneClickState && payload.oneClickState.active) state.currentRoom.running = true;
            renderRoomHeader();
            renderOneClickHud();
            renderTimelineStudio();
        });

        es.addEventListener("oneclick_completed", async (e) => {
            const payload = JSON.parse(e.data);
            if (!state.currentRoom || state.currentRoom.id !== roomId) return;
            if (payload.oneClickState) state.currentRoom.oneClickState = payload.oneClickState;
            if (payload.finalVideoUrl !== undefined) state.currentRoom.finalVideoUrl = payload.finalVideoUrl;
            state.currentRoom.running = false;
            try {
                const fresh = await api("/api/rooms/" + encodeURIComponent(roomId));
                state.currentRoom = fresh.room;
            } catch (ignored) {}
            renderCurrentRoom();
            showToast("⚡ 1-Click 4 Pha hoàn tất! Đã tự họp 7 AI, tạo ảnh 16:9, tạo video & ghép Final-Cut.mp4!", "success");
        });

        es.addEventListener("ingredients_updated", (e) => {
            const payload = JSON.parse(e.data);
            if (!state.currentRoom || state.currentRoom.id !== roomId) return;
            state.currentRoom.flowIngredients = payload.ingredients || [];
            renderIngredientsGrid();
        });

        es.addEventListener("usage_updated", (e) => {
            if (!state.currentRoom || state.currentRoom.id !== roomId) return;
            state.currentRoom.usageStats = JSON.parse(e.data);
            renderUsagePill();
        });

        es.addEventListener("stage_updated", (e) => {
            const payload = JSON.parse(e.data);
            if (!state.currentRoom || state.currentRoom.id !== roomId) return;
            state.currentRoom.stageStatuses = state.currentRoom.stageStatuses || {};
            state.currentRoom.stageStatuses[payload.stageKey] = payload.status;
            renderPipelineTrack();
            renderApprovalBanner();
            renderRoomHeader();
        });

        es.addEventListener("room_updated", (e) => {
            const summary = JSON.parse(e.data);
            if (state.currentRoom && state.currentRoom.id === roomId) {
                state.currentRoom.status = summary.status;
                state.currentRoom.nextStageIndex = summary.nextStageIndex;
                state.currentRoom.autoDebateEnabled = summary.autoDebateEnabled;
                state.currentRoom.pauseForApproval = summary.pauseForApproval;
                state.currentRoom.staleStageCount = summary.staleStageCount;
                if (summary.finalVideoUrl !== undefined) state.currentRoom.finalVideoUrl = summary.finalVideoUrl;
                if (summary.oneClickState) state.currentRoom.oneClickState = summary.oneClickState;
                if (summary.stageStatuses) state.currentRoom.stageStatuses = summary.stageStatuses;
                if (summary.usageStats) state.currentRoom.usageStats = summary.usageStats;
                const ocActive = Boolean(state.currentRoom.oneClickState && state.currentRoom.oneClickState.active);
                state.currentRoom.running = summary.status === "RUNNING" || ocActive;
                renderRoomHeader();
                renderPipelineTrack();
                renderApprovalBanner();
                renderTimelineStudio();
                renderOneClickHud();
            }
            refreshRoomListSilently();
        });

        es.addEventListener("meeting_error", (e) => {
            const payload = JSON.parse(e.data);
            showToast(payload.message || "Có lỗi xử lý.", "error");
        });

        es.onerror = () => {
            indicator.textContent = "● Offline";
            indicator.classList.add("offline");
        };
    }

    function upsertRoomMessage(msg) {
        if (!state.currentRoom.messages) state.currentRoom.messages = [];
        const idx = state.currentRoom.messages.findIndex(m => m.id === msg.id);
        if (idx >= 0) state.currentRoom.messages[idx] = msg;
        else state.currentRoom.messages.push(msg);
    }

    async function refreshRoomListSilently() {
        try {
            const data = await api("/api/rooms");
            state.rooms = data.rooms || [];
            renderRoomList();
        } catch (ignored) {}
    }

    // =========================================================================
    // GOOGLE AI STUDIO WEB BRIDGE (MASTER 1-CLICK + SINGLE STAGE)
    // =========================================================================
    async function loadMasterPacket(note) {
        if (!state.currentRoom) return;
        try {
            const params = new URLSearchParams();
            if (note) params.set("note", note);
            const data = await api("/api/rooms/" + encodeURIComponent(state.currentRoom.id) + "/aistudio/master-packet?" + params.toString());
            state.currentMasterPacket = data.packet;
            renderAiStudioCockpit();
        } catch (err) {
            showToast("Không thể nạp Master Prompt: " + err.message, "error");
        }
    }

    async function loadAiStudioPacket(stageKey, agentId, turnType, note) {
        if (!state.currentRoom) return;
        try {
            const params = new URLSearchParams();
            if (stageKey) params.set("stageKey", stageKey);
            if (agentId) params.set("agentId", agentId);
            if (turnType) params.set("turnType", turnType);
            if (note) params.set("note", note);
            const data = await api("/api/rooms/" + encodeURIComponent(state.currentRoom.id) + "/aistudio/packet?" + params.toString());
            state.currentPacket = data.packet;
            renderAiStudioCockpit();
        } catch (err) {
            showToast("Không thể nạp gói Prompt AI Studio: " + err.message, "error");
        }
    }

    function renderAiStudioCockpit() {
        const room = state.currentRoom;
        if (!room) return;

        const isMaster = state.cockpitMode === "master";
        $("btnCockpitModeMaster").classList.toggle("active", isMaster);
        $("btnCockpitModeSingle").classList.toggle("active", !isMaster);
        $("cockpitMasterPane").classList.toggle("hidden", !isMaster);
        $("cockpitSinglePane").classList.toggle("hidden", isMaster);
        $("cockpitSingleSelects").classList.toggle("hidden", isMaster);

        $("cockpitBody").classList.toggle("hidden", state.cockpitCollapsed);
        $("btnToggleCockpitBody").textContent = state.cockpitCollapsed ? "▾ Mở bảng AI Studio" : "▴ Thu gọn";

        if (isMaster) {
            const mp = state.currentMasterPacket;
            $("cockpitTurnTitle").textContent = "Họp trọn 7 AI trong 1 lượt → Tự tách hồ sơ & Prompt Google Flow";
            $("cockpitTokenEstimate").textContent = mp ? ("~" + (mp.estimatedTokens || 0) + " tokens") : "";
            if (mp) $("masterPromptPreview").textContent = mp.masterPrompt || "";
            return;
        }

        const p = state.currentPacket;
        if (!p) return;

        $("cockpitTurnTitle").innerHTML = p.allDone && p.stageKey === "discussion"
            ? `✓ Đủ 7 chặng • Gọi riêng: <span style="color:${p.agentColor}">${StudioMarkdown.escapeHtml(p.agentName)}</span>`
            : `${StudioMarkdown.escapeHtml(p.turnLabel)} → <span style="color:${p.agentColor}">${StudioMarkdown.escapeHtml(p.agentName)}</span> (${StudioMarkdown.escapeHtml(p.stageLabel)})`;
        $("cockpitTokenEstimate").textContent = `~${p.estimatedTokens || 0} tokens`;
        $("cockpitStageSelect").value = p.stageKey;
        $("cockpitAgentSelect").value = p.agentId;
        $("cockpitTurnTypeSelect").value = p.turnType;
        $("cockpitPromptPreview").textContent = p.combinedPrompt || "";

        const pendingBar = $("cockpitPendingBar");
        pendingBar.innerHTML = "";
        const pending = p.pendingTurns || [];
        if (pending.length > 0) {
            const lbl = document.createElement("span");
            lbl.style.cssText = "font-size:11px;color:var(--text-muted);font-weight:700;";
            lbl.textContent = pending.length > 1 ? "⚡ Đề xuất chạy song song:" : "Lượt gợi ý tiếp theo:";
            pendingBar.appendChild(lbl);
            pending.forEach(t => {
                const chip = document.createElement("button");
                chip.type = "button";
                const isActive = t.stageKey === p.stageKey && t.agentId === p.agentId && t.turnType === p.turnType;
                chip.className = "pending-chip" + (isActive ? " active" : "");
                chip.innerHTML = `<span class="mini-role-dot" style="background:${t.color}"></span>${StudioMarkdown.escapeHtml(t.label)}`;
                chip.addEventListener("click", () => loadAiStudioPacket(t.stageKey, t.agentId, t.turnType, $("cockpitHostNote").value.trim()));
                pendingBar.appendChild(chip);
            });
        } else {
            pendingBar.innerHTML = `<span style="font-size:11.5px;color:var(--emerald);font-weight:600">✓ Đã hoàn tất 7 chặng trên Google AI Studio — chuyển sang tab <strong>🎬 Google Flow &amp; Muse Studio</strong> để tạo ảnh Nano Banana 3 &amp; Video!</span>`;
        }
    }

    // =========================================================================
    // SIDEBAR, DROPDOWNS & HEADER RENDERING
    // =========================================================================
    function renderSelectDropdowns() {
        const sel = $("targetAgentSelect");
        sel.innerHTML = `<option value="director">Đạo diễn &amp; Sản xuất (@daodien)</option>`;
        const cAgent = $("cockpitAgentSelect");
        cAgent.innerHTML = "";
        state.agents.forEach(a => {
            if (a.id !== "director") {
                const opt1 = document.createElement("option");
                opt1.value = a.id;
                opt1.textContent = a.name + " (" + a.shortTag + ")";
                sel.appendChild(opt1);
            }
            const opt2 = document.createElement("option");
            opt2.value = a.id;
            opt2.textContent = a.order + ". " + a.name;
            cAgent.appendChild(opt2);
        });

        const cStage = $("cockpitStageSelect");
        cStage.innerHTML = "";
        state.pipelineStages.forEach(st => {
            const o = document.createElement("option");
            o.value = st.key;
            o.textContent = st.label;
            cStage.appendChild(o);
        });
        const discOpt = document.createElement("option");
        discOpt.value = "discussion";
        discOpt.textContent = "💬 Trao đổi / Phản biện tự do";
        cStage.appendChild(discOpt);
    }

    function renderRoomList() {
        const container = $("roomList");
        $("roomCountBadge").textContent = String(state.rooms.length);
        container.innerHTML = "";
        state.rooms.forEach(room => {
            const isActive = state.currentRoom && state.currentRoom.id === room.id;
            const staleTag = room.staleStageCount > 0 ? ` • ⚠${room.staleStageCount}` : "";
            const vidTag = room.videoReadyCount > 0 ? ` • 🎬${room.videoReadyCount}` : "";
            const el = document.createElement("div");
            el.className = "room-item" + (isActive ? " active" : "");
            el.innerHTML = `
                <div class="room-item-body">
                    <div class="room-item-title">${StudioMarkdown.escapeHtml(room.title)}</div>
                    <div class="room-item-sub">
                        <span class="dot-status ${room.status || "IDLE"}"></span>
                        <span>${statusLabel(room.status)}</span>
                        <span>• ${room.messageCount || 0} lượt${staleTag}${vidTag}</span>
                    </div>
                </div>
                <button class="room-delete-btn" title="Xóa phòng họp">✕</button>
            `;
            el.addEventListener("click", () => selectRoom(room.id));
            el.querySelector(".room-delete-btn").addEventListener("click", async (ev) => {
                ev.stopPropagation();
                if (!confirm("Xóa phòng họp \"" + room.title + "\"?")) return;
                try {
                    await api("/api/rooms/" + encodeURIComponent(room.id), { method: "DELETE" });
                    state.rooms = state.rooms.filter(r => r.id !== room.id);
                    renderRoomList();
                    if (state.currentRoom && state.currentRoom.id === room.id) {
                        state.currentRoom = null;
                        if (state.rooms.length > 0) await selectRoom(state.rooms[0].id);
                        else renderCurrentRoom();
                    }
                    showToast("Đã xóa phòng họp.", "success");
                } catch (err) { showToast(err.message, "error"); }
            });
            container.appendChild(el);
        });
    }

    function renderAgentRoster() {
        const container = $("agentRoster");
        container.innerHTML = "";
        state.agents.forEach(agent => {
            const el = document.createElement("div");
            el.className = "roster-item";
            el.title = agent.summary + "\nBấm để gọi riêng " + agent.name + " trên Google AI Studio";
            el.innerHTML = `
                <div class="roster-badge" style="background:${agent.color}">${StudioMarkdown.escapeHtml(agent.badgeText)}</div>
                <div class="roster-info">
                    <div class="roster-name">${StudioMarkdown.escapeHtml(agent.name)}</div>
                    <div class="roster-tag">${StudioMarkdown.escapeHtml(agent.shortTag)}</div>
                </div>
            `;
            el.addEventListener("click", () => {
                switchTab("meeting");
                state.cockpitMode = "single";
                state.cockpitCollapsed = false;
                $("targetAgentSelect").value = agent.id;
                loadAiStudioPacket("discussion", agent.id, "DISCUSSION", $("chatInput").value.trim());
                showToast("Đã nạp vai trò " + agent.name + " vào Google AI Studio Cockpit!");
            });
            container.appendChild(el);
        });
    }

    function renderRoleFilterBar() {
        const bar = $("roleFilterBar");
        bar.innerHTML = "";
        const allBtn = document.createElement("button");
        allBtn.className = "filter-pill" + (state.roleFilter === "ALL" ? " active" : "");
        allBtn.textContent = "Tất cả phát biểu";
        allBtn.addEventListener("click", () => { state.roleFilter = "ALL"; renderRoleFilterBar(); renderMeetingFeed(); });
        bar.appendChild(allBtn);

        state.agents.forEach(a => {
            const btn = document.createElement("button");
            btn.className = "filter-pill" + (state.roleFilter === a.id ? " active" : "");
            btn.innerHTML = `<span class="mini-role-dot" style="background:${a.color}"></span>${StudioMarkdown.escapeHtml(a.name)}`;
            btn.addEventListener("click", () => { state.roleFilter = a.id; renderRoleFilterBar(); renderMeetingFeed(); });
            bar.appendChild(btn);
        });
    }

    function renderCurrentRoom() {
        renderRoomHeader();
        renderUsagePill();
        renderStoryboardCount();
        renderPipelineTrack();
        renderApprovalBanner();
        renderAiStudioCockpit();
        renderOneClickHud();
        renderMeetingFeed();
        renderVideoStudioTab();
        renderBibleTab();
    }

    function renderUsagePill() {
        const room = state.currentRoom;
        const pill = $("usageStatsBadge");
        if (!room) { pill.textContent = "💬 0 lượt"; return; }
        const count = (room.messages || []).length;
        pill.textContent = `💬 ${count} lượt`;
    }

    function renderStoryboardCount() {
        const shots = (state.currentRoom && state.currentRoom.storyboardShots) ? state.currentRoom.storyboardShots : [];
        const readyVids = shots.filter(s => s.videoUrl && s.videoUrl.length > 0).length;
        $("storyboardCountPill").textContent = readyVids + "/" + shots.length;
    }

    function renderRoomHeader() {
        const room = state.currentRoom;
        if (!room) {
            $("roomTitle").textContent = "Chưa có phòng họp nào";
            $("roomBriefMeta").innerHTML = "";
            return;
        }
        $("roomTitle").textContent = room.title;
        const badge = $("roomStatusBadge");
        badge.className = "status-badge status-" + (room.status || "IDLE").toLowerCase();
        badge.textContent = statusLabel(room.status);

        $("toggleAutoDebate").checked = room.autoDebateEnabled !== false;
        $("togglePauseApproval").checked = Boolean(room.pauseForApproval);

        $("roomBriefMeta").innerHTML = `
            <span class="meta-pill"><strong>Thời lượng:</strong> ${StudioMarkdown.escapeHtml(room.targetDuration || "Tự động")}</span>
            <span class="meta-pill"><strong>Khán giả:</strong> ${StudioMarkdown.escapeHtml(room.targetAudience || "Tự động")}</span>
            <span class="meta-pill"><strong>Quy mô:</strong> ${StudioMarkdown.escapeHtml(room.productionScale || "Tinh gọn")}</span>
        `;

        const ocActive = Boolean(room.oneClickState && room.oneClickState.active);
        const isRunning = room.status === "RUNNING" || room.running || ocActive;
        const staleCount = Object.values(room.stageStatuses || {}).filter(v => v === "STALE").length;
        const syncBtn = $("btnSyncStale");
        syncBtn.classList.toggle("hidden", staleCount === 0 || isRunning);
        syncBtn.textContent = `🔄 Đồng bộ ${staleCount} chặng`;

        if ($("btnOneClickRun")) {
            $("btnOneClickRun").disabled = isRunning;
            $("btnOneClickRun").textContent = ocActive ? "⏳ Đang chạy 4 Pha..." : "⚡ 1-Click Tự Động 4 Pha";
        }
        if ($("headerOneClickScope")) $("headerOneClickScope").disabled = isRunning;
        if ($("btnStop")) $("btnStop").classList.toggle("hidden", !isRunning);

        const base = "/api/rooms/" + encodeURIComponent(room.id);
        $("btnDownloadBible").href = base + "/export";
        $("btnExportCsvBoard").href = base + "/export/csv";
        $("btnExportCsvBible").href = base + "/export/csv";
        $("btnExportPrintTop").href = base + "/export/print";
        $("btnExportPrintBoard").href = base + "/export/print";
        $("btnExportPrintBible").href = base + "/export/print";
    }

    function renderApprovalBanner() {
        const banner = $("approvalBanner");
        const room = state.currentRoom;
        if (!room || room.status !== "AWAITING_APPROVAL") {
            banner.classList.add("hidden");
            banner.innerHTML = "";
            return;
        }
        const waitingStage = state.pipelineStages.find(st => room.stageStatuses && room.stageStatuses[st.key] === "AWAITING_APPROVAL");
        if (!waitingStage) { banner.classList.add("hidden"); return; }
        banner.classList.remove("hidden");
        banner.innerHTML = `
            <div><strong>✋ Đang chờ Chủ tọa duyệt:</strong> ${StudioMarkdown.escapeHtml(waitingStage.label)}.</div>
            <div style="display:flex;gap:7px">
                <button class="btn btn-emerald btn-sm" id="btnBannerApproveOnly">✓ Chốt chặng &amp; Sang lượt tiếp</button>
            </div>
        `;
        $("btnBannerApproveOnly").addEventListener("click", () => approveStageAction(waitingStage.key));
    }

    function renderPipelineTrack() {
        const track = $("pipelineTrack");
        track.innerHTML = "";
        const room = state.currentRoom;
        if (!room) return;

        let doneCount = 0;
        state.pipelineStages.forEach(stage => {
            const st = (room.stageStatuses && room.stageStatuses[stage.key]) || "PENDING";
            if (st === "DONE") doneCount++;
            const node = document.createElement("div");
            node.className = "stage-node " + st;
            node.title = stage.description;

            const dotsHtml = (stage.agentIds || []).map(aid => {
                const a = state.agentsById[aid];
                return `<span class="mini-role-dot" style="background:${a ? a.color : "#64748b"}"></span>`;
            }).join("");

            const icon = st === "DONE" ? "✓ Xong"
                : (st === "STALE" ? "⚠ Đồng bộ"
                : (st === "AWAITING_APPROVAL" ? "✋ Duyệt" : "○ Chờ"));
            const shortName = stage.label.replace(/^Chặng \d+\s*—\s*/, "");
            const isDebateCore = stage.key === "stage_3_screenplay_dialogue" || stage.key === "stage_5_storyboard_dop";

            node.innerHTML = `
                <div class="stage-node-top"><span>CHẶNG ${stage.index + 1}</span><span>${icon}</span></div>
                <div class="stage-node-name">${StudioMarkdown.escapeHtml(shortName)}</div>
                <div class="stage-node-dots">
                    ${dotsHtml}
                    ${stage.parallel ? '<span class="parallel-pill">⚡ Song song</span>' : ""}
                    ${isDebateCore && room.autoDebateEnabled ? '<span class="debate-pill">⚔ v2</span>' : ""}
                </div>
            `;
            node.addEventListener("click", () => {
                $("rerunStageKey").value = stage.key;
                $("rerunStageTitle").textContent = "Thao tác trên AI Studio: " + stage.label;
                $("rerunStageNote").value = "";
                openModal("modalRerunStage");
            });
            track.appendChild(node);
        });
        $("pipelineProgressText").textContent = doneCount + "/" + state.pipelineStages.length + " chặng hoàn tất";
    }

    function renderMeetingFeed() {
        const feed = $("meetingFeed");
        feed.innerHTML = "";
        const room = state.currentRoom;
        if (!room || !room.messages || room.messages.length === 0) {
            feed.innerHTML = `<div class="empty-state"><h4>Phòng họp đã sẵn sàng</h4><p>Bấm <strong>⚡ Copy Master Prompt 7 AI &amp; Mở AI Studio ↗</strong> phía trên rồi dán kết quả về để tự động tách đủ 7 chặng sang Google Flow.</p></div>`;
            return;
        }

        const latestMsgIdByDelKey = {};
        room.messages.forEach(m => { if (m.deliverableKey) latestMsgIdByDelKey[m.deliverableKey] = m.id; });
        const filtered = room.messages.filter(m => state.roleFilter === "ALL" || m.agentId === state.roleFilter || m.senderType === "USER");

        filtered.forEach(msg => {
            const card = document.createElement("article");
            const roleClass = msg.messageRoleTag ? (" role-" + msg.messageRoleTag) : "";
            card.className = "msg-card " + (msg.senderType || "AGENT") + roleClass;
            card.style.setProperty("--accent-color", msg.color || "#64748b");

            const del = msg.deliverableKey && room.deliverables ? room.deliverables[msg.deliverableKey] : null;
            const isLatestForDel = del && latestMsgIdByDelKey[msg.deliverableKey] === msg.id;
            const activeVerObj = isLatestForDel ? getActiveVersionObj(del) : null;
            const displayContent = (isLatestForDel && activeVerObj) ? activeVerObj.content : msg.content;
            const displayVerNum = (isLatestForDel && activeVerObj) ? activeVerObj.version : msg.versionNumber;

            const providerText = msg.senderType === "AGENT"
                ? `<span class="msg-provider-tag">Google AI Studio</span>` : "";

            card.innerHTML = `
                <div class="msg-header">
                    <div class="msg-sender-wrap">
                        <div class="msg-avatar" style="background:${msg.color || "#94a3b8"}">${StudioMarkdown.escapeHtml(msg.badgeText || "AI")}</div>
                        <div>
                            <div class="msg-sender-name">
                                <span>${StudioMarkdown.escapeHtml(msg.senderName)}</span>
                                ${roleTagHtml(msg.messageRoleTag, displayVerNum)}
                                ${msg.stageLabel ? `<span class="msg-stage-pill">${StudioMarkdown.escapeHtml(msg.stageLabel)}</span>` : ""}
                            </div>
                            <div class="msg-sender-sub">${StudioMarkdown.escapeHtml(msg.senderSubtitle || "")}</div>
                        </div>
                    </div>
                    <div class="msg-meta-right">
                        ${providerText}
                        <button class="msg-copy-btn">Sao chép</button>
                    </div>
                </div>
                <div class="msg-body">${StudioMarkdown.render(displayContent)}</div>
            `;
            card.querySelector(".msg-copy-btn").addEventListener("click", () => {
                navigator.clipboard.writeText(displayContent || "").then(() => showToast("Đã sao chép!", "success"));
            });
            if (isLatestForDel && del) card.appendChild(buildDeliverableBar(del, room));
            feed.appendChild(card);
        });

        if (room.status === "COMPLETED" && state.roleFilter === "ALL") {
            const shotCount = (room.storyboardShots || []).length;
            const ingCount = (room.flowIngredients || []).length;
            const doneCard = document.createElement("div");
            doneCard.className = "completion-card";
            doneCard.innerHTML = `
                <div>
                    <h4>🎬 Đủ 7 chặng từ Google AI Studio — Sẵn sàng tạo Ảnh &amp; Video!</h4>
                    <p>Đã tách sẵn <strong>${ingCount} Ingredients (Nano Banana 3)</strong> &amp; <strong>${shotCount} Shot 16:9</strong> cho <strong>Google Flow (${StudioMarkdown.escapeHtml(currentFlowVideoModel())})</strong> và <strong>Muse Cookie</strong>.</p>
                </div>
                <div class="completion-actions">
                    <button class="btn btn-oneclick btn-sm" id="btnDoneOpenVideo">🎬 Mở Google Flow &amp; Muse Studio</button>
                    <button class="btn btn-secondary btn-sm" id="btnDoneOpenBible">📘 Xem Hồ sơ Sản xuất</button>
                    <a class="btn btn-emerald btn-sm" href="/api/rooms/${encodeURIComponent(room.id)}/export/print" target="_blank">🖨️ In PDF</a>
                </div>
            `;
            doneCard.querySelector("#btnDoneOpenVideo").addEventListener("click", () => switchTab("storyboard"));
            doneCard.querySelector("#btnDoneOpenBible").addEventListener("click", () => switchTab("bible"));
            feed.appendChild(doneCard);
        }
    }

    function buildDeliverableBar(del, room) {
        const bar = document.createElement("div");
        bar.className = "deliverable-bar";

        const versionsWrap = document.createElement("div");
        versionsWrap.className = "version-pills";
        const lbl = document.createElement("span");
        lbl.style.color = "var(--text-muted)";
        lbl.textContent = "Phiên bản:";
        versionsWrap.appendChild(lbl);

        (del.versions || []).forEach(v => {
            const btn = document.createElement("button");
            btn.className = "ver-chip" + (v.version === del.activeVersion ? " active" : "");
            btn.textContent = v.label || ("v" + v.version);
            btn.addEventListener("click", async () => {
                if (v.version === del.activeVersion) return;
                try {
                    const res = await api("/api/rooms/" + encodeURIComponent(room.id) + "/deliverables/" + encodeURIComponent(del.key) + "/select-version", {
                        method: "POST", body: JSON.stringify({ version: v.version })
                    });
                    state.currentRoom.deliverables[del.key] = res.deliverable;
                    renderMeetingFeed();
                    renderBibleTab();
                    showToast("Đã chuyển sang " + v.label, "success");
                } catch (err) { showToast(err.message, "error"); }
            });
            versionsWrap.appendChild(btn);
        });

        if (del.stale) {
            const sc = document.createElement("span");
            sc.className = "stale-chip"; sc.textContent = "⚠ Cần đồng bộ";
            versionsWrap.appendChild(sc);
        } else if (del.approved) {
            const ac = document.createElement("span");
            ac.className = "approved-chip"; ac.textContent = "✓ Đã chốt";
            versionsWrap.appendChild(ac);
        }

        const actionsWrap = document.createElement("div");
        actionsWrap.className = "deliverable-actions";

        const editBtn = document.createElement("button");
        editBtn.className = "btn btn-secondary btn-sm";
        editBtn.textContent = "✏ Sửa tay";
        editBtn.addEventListener("click", () => openHostEditModal(del));
        actionsWrap.appendChild(editBtn);

        const debateBtn = document.createElement("button");
        debateBtn.className = "btn btn-secondary btn-sm";
        debateBtn.textContent = "⚔ Phản biện trên AI Studio";
        debateBtn.addEventListener("click", () => {
            state.cockpitMode = "single";
            state.cockpitCollapsed = false;
            loadAiStudioPacket(del.stageKey, "", "CRITIQUE", "");
            showToast("Đã nạp Prompt Phản biện vào Google AI Studio Cockpit!");
        });
        actionsWrap.appendChild(debateBtn);

        const stageStatus = room.stageStatuses ? room.stageStatuses[del.stageKey] : "";
        if (stageStatus === "AWAITING_APPROVAL" || !del.approved) {
            const approveBtn = document.createElement("button");
            approveBtn.className = "btn btn-emerald btn-sm";
            approveBtn.textContent = "✓ Chốt bản";
            approveBtn.addEventListener("click", () => approveStageAction(del.stageKey));
            actionsWrap.appendChild(approveBtn);
        }

        bar.appendChild(versionsWrap);
        bar.appendChild(actionsWrap);
        return bar;
    }

    // =========================================================================
    // TAB 2: GOOGLE FLOW (NANO BANANA 3 + 3 VIDEO MODELS) & MUSE COOKIE STUDIO
    // =========================================================================
    function renderVideoStudioTab() {
        renderProviderPillAndFlowLinks();
        renderTimelineStudio();
        renderIngredientsGrid();
        renderStoryboardGrid();
    }

    function renderTimelineStudio() {
        const room = state.currentRoom;
        const track = $("timelineTrack");
        track.innerHTML = "";
        const shots = (room && room.storyboardShots) ? room.storyboardShots : [];
        const readyShots = shots.filter(s => s.videoUrl && s.videoUrl.length > 0);

        $("timelineSummaryText").textContent = `${readyShots.length}/${shots.length} Shot đã có video (.mp4)`;
        $("btnPlaySequence").disabled = readyShots.length === 0;
        $("btnPrevShot").disabled = readyShots.length === 0;
        $("btnNextShot").disabled = readyShots.length === 0;
        $("btnStitchFfmpeg").disabled = readyShots.length === 0 || !state.ffmpegAvailable;

        const dlFinal = $("btnDownloadFinalCut");
        if (room && room.finalVideoUrl) {
            dlFinal.classList.remove("hidden");
            dlFinal.href = room.finalVideoUrl;
        } else {
            dlFinal.classList.add("hidden");
        }

        $("ffmpegStatusLine").innerHTML = state.ffmpegAvailable
            ? `✓ <strong>FFmpeg sẵn sàng</strong> — ghép toàn bộ clip từ Google Flow / Muse thành 1 file <code>Final-Cut.mp4</code> chuẩn 1280×720.`
            : `ℹ️ Không tìm thấy FFmpeg trên máy — bạn vẫn phát nối tiếp toàn phim ngay trên Trình phát Timeline.`;

        shots.forEach((shot, idx) => {
            const hasVid = Boolean(shot.videoUrl);
            const clip = document.createElement("div");
            clip.className = "tl-clip" + (hasVid ? " ready" : "") + (state.seqIndex === idx ? " playing" : "");
            clip.innerHTML = `
                <div class="tl-clip-top">
                    <span>SHOT #${shot.shotNumber}</span>
                    <span>${hasVid ? "🎬 MP4" : (shot.durationText || "")}</span>
                </div>
                <div class="tl-clip-sub">${StudioMarkdown.escapeHtml(shot.shotSizeAndAngle || "")}</div>
            `;
            clip.addEventListener("click", () => {
                if (!hasVid) {
                    showToast("Shot #" + shot.shotNumber + " chưa có video — hãy tạo trên Google Flow (" + currentFlowVideoModel() + ") rồi Upload .mp4.");
                    return;
                }
                playShotInMonitor(idx, false);
            });
            track.appendChild(clip);
        });
    }

    function playShotInMonitor(shotIndex, autoAdvance) {
        const shots = (state.currentRoom && state.currentRoom.storyboardShots) ? state.currentRoom.storyboardShots : [];
        const shot = shots[shotIndex];
        if (!shot || !shot.videoUrl) return;

        state.seqIndex = shotIndex;
        state.seqPlaying = autoAdvance;
        const player = $("sequenceVideoPlayer");
        $("sequencePlaceholder").classList.add("hidden");
        player.classList.remove("hidden");
        $("sequenceHud").classList.remove("hidden");
        $("sequenceHudShot").textContent = "SHOT #" + shot.shotNumber + " (" + (shot.durationText || "") + ")";
        $("sequenceHudDesc").textContent = shot.shotSizeAndAngle + " — " + (shot.visualBlocking || "").slice(0, 75);

        player.src = shot.videoUrl;
        player.play().catch(() => {});
        renderTimelineStudio();
    }

    function renderIngredientsGrid() {
        const grid = $("ingredientsGrid");
        grid.innerHTML = "";
        const room = state.currentRoom;
        const ings = (room && room.flowIngredients) ? room.flowIngredients : [];
        if (ings.length === 0) {
            grid.innerHTML = `<div style="grid-column:1/-1;font-size:12.5px;color:var(--text-muted);padding:10px 0">Hoàn tất <strong>Chặng 2 (Nhân vật &amp; Mỹ thuật)</strong> trên Google AI Studio rồi bấm <strong>🔄 Tách lại Shot &amp; Ingredients</strong> để tạo prompt vẽ <strong>Nano Banana 3</strong>.</div>`;
            return;
        }

        ings.forEach(ing => {
            const card = document.createElement("div");
            card.className = "ing-card";
            card.innerHTML = `
                <div class="ing-top">
                    <strong style="font-size:12.5px">${StudioMarkdown.escapeHtml(ing.name)}</strong>
                    <span class="ing-cat">🍌 Nano Banana 3</span>
                </div>
                ${ing.refImageUrl ? `<img class="ing-thumb" src="${StudioMarkdown.escapeHtml(ing.refImageUrl)}" alt="${StudioMarkdown.escapeHtml(ing.name)}">` : ""}
                <div class="ing-desc">${StudioMarkdown.escapeHtml(ing.descriptionVi)}</div>
                <textarea class="ing-prompt" rows="3">${StudioMarkdown.escapeHtml(ing.promptEn)}</textarea>
                <div class="ing-actions">
                    <button class="btn btn-amber btn-sm btn-copy-ing">📋 Copy Nano Banana 3 &amp; Mở Flow ↗</button>
                    <label class="btn btn-secondary btn-sm" style="cursor:pointer">
                        ⬆ Upload ảnh
                        <input type="file" accept="image/png,image/jpeg,image/webp" class="hidden input-ing-file">
                    </label>
                </div>
            `;
            const pBox = card.querySelector(".ing-prompt");
            card.querySelector(".btn-copy-ing").addEventListener("click", () => {
                navigator.clipboard.writeText(pBox.value).then(() => {
                    showToast("Đã copy Prompt Nano Banana 3! Đang mở Google Flow Project...", "success");
                    window.open(currentFlowUrl(), "_blank", "noopener");
                });
            });
            card.querySelector(".input-ing-file").addEventListener("change", async (e) => {
                const file = e.target.files[0];
                if (!file) return;
                const ext = (file.name.split(".").pop() || "png").toLowerCase();
                try {
                    const res = await fetch("/api/rooms/" + encodeURIComponent(room.id) + "/video/ingredients/" + encodeURIComponent(ing.id) + "/upload?ext=" + encodeURIComponent(ext), {
                        method: "POST", body: file
                    });
                    const data = await res.json();
                    if (!res.ok) throw new Error(data.error || "Upload lỗi");
                    ing.refImageUrl = data.ingredient.refImageUrl;
                    renderIngredientsGrid();
                    showToast("Đã lưu ảnh Nano Banana 3 cho " + ing.name, "success");
                } catch (err) { showToast(err.message, "error"); }
            });
            grid.appendChild(card);
        });
    }

    function videoSourceLabel(src) {
        switch (src) {
            case "FLOW_OMNI_1_2": return "🌊 Omni 1.2";
            case "FLOW_VEO_3_1_LITE": return "🌊 Veo 3.1 Lite";
            case "FLOW_VEO_3_1_LITE_LP": return "🌊 Veo 3.1 Lite [LP]";
            case "MUSE_COOKIE": return "🍪 Muse Cookie";
            case "ANIMATIC_FFMPEG": return "🎞️ Animatic FFmpeg";
            default: return "🌊 Google Flow .mp4";
        }
    }

    function imageSourceLabel(src) {
        if (src === "NANO_BANANA_3") return "🍌 Nano Banana 3";
        if (src === "DEMO_SVG") return "";
        return src || "";
    }

    function renderStoryboardGrid() {
        const grid = $("storyboardGrid");
        grid.innerHTML = "";
        const room = state.currentRoom;
        if (!room || !room.storyboardShots || room.storyboardShots.length === 0) {
            grid.innerHTML = `<div class="empty-state" style="grid-column:1/-1"><h4>Chưa có bảng Shot List</h4><p>Dán kết quả họp từ <strong>Google AI Studio</strong> (hoặc hoàn tất Chặng 5) rồi bấm <strong>🔄 Tách lại Shot &amp; Ingredients</strong>.</p></div>`;
            return;
        }

        const activeVidModel = currentFlowVideoModel();
        const isMuseMode = state.videoConfig && state.videoConfig.provider === "MUSE_COOKIE";
        const museEndpointReady = isMuseMode && state.videoConfig.hasMuseCookie && state.videoConfig.museEndpointUrl;

        room.storyboardShots.forEach(shot => {
            const card = document.createElement("div");
            card.className = "shot-card";

            const paletteDots = (shot.paletteHexes || []).map(hex =>
                `<span class="hex-swatch"><span class="hex-dot" style="background:${hex}"></span>${hex}</span>`
            ).join(" ");

            let stageHtml;
            if (shot.videoUrl) {
                const posterAttr = shot.imageUrl ? ` poster="${StudioMarkdown.escapeHtml(shot.imageUrl)}"` : "";
                stageHtml = `<video src="${StudioMarkdown.escapeHtml(shot.videoUrl)}"${posterAttr} controls playsinline></video>
                             <span class="shot-source-badge video-ready">${videoSourceLabel(shot.videoSource)}</span>`;
            } else if (shot.imageUrl) {
                const imgBadge = imageSourceLabel(shot.imageSource);
                stageHtml = `<img src="${StudioMarkdown.escapeHtml(shot.imageUrl)}" alt="Shot #${shot.shotNumber}">`
                    + (imgBadge ? `<span class="shot-source-badge">${imgBadge}</span>` : "");
            } else {
                stageHtml = `<div class="shot-frame-empty">
                                <div style="font-size:24px">🍌</div>
                                <strong>Shot #${shot.shotNumber} — ${StudioMarkdown.escapeHtml(shot.shotSizeAndAngle)}</strong>
                                <span>Tạo ảnh <strong>Nano Banana 3</strong> hoặc video <strong>${StudioMarkdown.escapeHtml(activeVidModel)}</strong> trên Google Flow rồi Upload vào đây</span>
                             </div>`;
            }

            const isGen = shot.videoStatus === "GENERATING";

            card.innerHTML = `
                <div class="shot-frame">${stageHtml}</div>
                <div class="shot-card-body">
                    <div class="shot-head">
                        <span class="shot-num">SHOT #${shot.shotNumber} • ${StudioMarkdown.escapeHtml(shot.durationText || "")}</span>
                        <span class="shot-tech">${StudioMarkdown.escapeHtml(shot.cameraMoveAndLens || "")}</span>
                    </div>
                    <div style="font-size:12px;color:var(--amber-text);font-weight:600">${StudioMarkdown.escapeHtml(shot.shotSizeAndAngle || "")}</div>
                    <div class="shot-desc">${StudioMarkdown.escapeHtml(shot.visualBlocking || "")}</div>
                    <div class="shot-light"><strong>Ánh sáng:</strong> ${StudioMarkdown.escapeHtml(shot.lightingAndMood || "")}</div>
                    <div>${paletteDots}</div>

                    <div class="prompt-tabs">
                        <button type="button" class="ptab-btn active" data-ptype="image">🍌 Ảnh — Nano Banana 3</button>
                        <button type="button" class="ptab-btn" data-ptype="video">🎥 Video — ${StudioMarkdown.escapeHtml(activeVidModel)}</button>
                    </div>
                    <textarea class="shot-prompt-box" rows="3">${StudioMarkdown.escapeHtml(shot.imagePromptEn || shot.flowVideoPromptEn || "")}</textarea>
                    ${shot.videoError ? `<div class="shot-error-line">⚠ ${StudioMarkdown.escapeHtml(shot.videoError)}</div>` : ""}

                    <div class="shot-actions">
                        <button class="btn btn-amber btn-sm btn-copy-flow">📋 Copy Nano Banana 3 &amp; Mở Flow ↗</button>
                        <label class="btn btn-secondary btn-sm" style="cursor:pointer" title="Upload ảnh 16:9 tạo từ Nano Banana 3 vào Shot này">
                            ⬆ Upload Ảnh
                            <input type="file" accept="image/png,image/jpeg,image/webp" class="hidden input-shot-image">
                        </label>
                        <label class="btn btn-emerald btn-sm" style="cursor:pointer" title="Upload clip .mp4 tạo từ Google Flow (${StudioMarkdown.escapeHtml(activeVidModel)}) hoặc Muse">
                            ⬆ Upload .mp4
                            <input type="file" accept="video/mp4,video/webm,video/quicktime" class="hidden input-shot-video">
                        </label>
                        ${isMuseMode ? `<button class="btn btn-secondary btn-sm btn-gen-muse" ${isGen ? "disabled" : ""}>${isGen ? "⏳ Muse..." : (museEndpointReady ? "🍪 Tạo Muse" : "🍪 Mở Muse ↗")}</button>` : ""}
                        <button class="btn btn-ghost btn-sm btn-gen-animatic" ${!state.ffmpegAvailable ? "disabled" : ""} title="Dựng nhanh clip Animatic FFmpeg từ ảnh Shot này">🎞️ Animatic</button>
                    </div>
                </div>
            `;

            const pBox = card.querySelector(".shot-prompt-box");
            const copyBtn = card.querySelector(".btn-copy-flow");
            let activePType = "image";

            card.querySelectorAll(".ptab-btn").forEach(btn => {
                btn.addEventListener("click", () => {
                    card.querySelectorAll(".ptab-btn").forEach(b => b.classList.remove("active"));
                    btn.classList.add("active");
                    activePType = btn.dataset.ptype;
                    if (activePType === "video") {
                        pBox.value = shot.flowVideoPromptEn || "";
                        copyBtn.textContent = "📋 Copy Video (" + activeVidModel + ") & Mở Flow ↗";
                    } else {
                        pBox.value = shot.imagePromptEn || "";
                        copyBtn.textContent = "📋 Copy Nano Banana 3 & Mở Flow ↗";
                    }
                });
            });

            copyBtn.addEventListener("click", () => {
                navigator.clipboard.writeText(pBox.value).then(() => {
                    const label = activePType === "video"
                        ? ("Video Prompt (" + activeVidModel + ")")
                        : "Ảnh Prompt (Nano Banana 3)";
                    showToast("Đã copy " + label + " Shot #" + shot.shotNumber + "! Đang mở Google Flow...", "success");
                    window.open(currentFlowUrl(), "_blank", "noopener");
                });
            });

            card.querySelector(".input-shot-image").addEventListener("change", async (e) => {
                const file = e.target.files[0];
                if (!file) return;
                const ext = (file.name.split(".").pop() || "png").toLowerCase();
                try {
                    const res = await fetch("/api/rooms/" + encodeURIComponent(room.id) + "/storyboard/shots/" + shot.shotNumber + "/upload-image?ext=" + encodeURIComponent(ext), {
                        method: "POST", body: file
                    });
                    const data = await res.json();
                    if (!res.ok) throw new Error(data.error || "Upload ảnh lỗi");
                    const idx = state.currentRoom.storyboardShots.findIndex(s => s.shotNumber === shot.shotNumber);
                    if (idx >= 0) state.currentRoom.storyboardShots[idx] = data.shot;
                    renderStoryboardGrid();
                    showToast("Đã gắn ảnh Nano Banana 3 cho Shot #" + shot.shotNumber + "!", "success");
                } catch (err) { showToast(err.message, "error"); }
            });

            card.querySelector(".input-shot-video").addEventListener("change", async (e) => {
                const file = e.target.files[0];
                if (!file) return;
                const ext = (file.name.split(".").pop() || "mp4").toLowerCase();
                const modelParam = isMuseMode ? "muse" : activeVidModel;
                showToast("Đang tải video Shot #" + shot.shotNumber + " lên studio...");
                try {
                    const res = await fetch("/api/rooms/" + encodeURIComponent(room.id) + "/video/upload/" + shot.shotNumber
                            + "?ext=" + encodeURIComponent(ext) + "&model=" + encodeURIComponent(modelParam), {
                        method: "POST", body: file
                    });
                    const data = await res.json();
                    if (!res.ok) throw new Error(data.error || "Upload video lỗi");
                    const idx = state.currentRoom.storyboardShots.findIndex(s => s.shotNumber === shot.shotNumber);
                    if (idx >= 0) state.currentRoom.storyboardShots[idx] = data.shot;
                    renderStoryboardCount();
                    renderVideoStudioTab();
                    showToast("Đã gắn video (" + modelParam + ") cho Shot #" + shot.shotNumber + "!", "success");
                } catch (err) { showToast(err.message, "error"); }
            });

            const museBtn = card.querySelector(".btn-gen-muse");
            if (museBtn) {
                museBtn.addEventListener("click", async () => {
                    if (!state.videoConfig.hasMuseCookie) {
                        openVideoSettingsModal();
                        return;
                    }
                    if (!state.videoConfig.museEndpointUrl) {
                        navigator.clipboard.writeText(shot.flowVideoPromptEn || pBox.value).then(() => {
                            showToast("Đã copy Prompt Video! Đang mở Muse...", "success");
                            window.open(state.videoConfig.museWebUrl || "https://muse.ai", "_blank", "noopener");
                        });
                        return;
                    }
                    try {
                        await api("/api/rooms/" + encodeURIComponent(room.id) + "/video/shots/" + shot.shotNumber + "/generate-muse", {
                            method: "POST", body: JSON.stringify({ videoPromptEn: shot.flowVideoPromptEn || pBox.value.trim() })
                        });
                        showToast("Đã gửi Shot #" + shot.shotNumber + " sang Muse (Login Cookie)!", "success");
                    } catch (err) { showToast(err.message, "error"); }
                });
            }

            card.querySelector(".btn-gen-animatic").addEventListener("click", async () => {
                try {
                    showToast("🎞️ Đang dựng Animatic FFmpeg cho Shot #" + shot.shotNumber + "...");
                    const res = await api("/api/rooms/" + encodeURIComponent(room.id) + "/video/shots/" + shot.shotNumber + "/generate-animatic", {
                        method: "POST", body: "{}"
                    });
                    const idx = state.currentRoom.storyboardShots.findIndex(s => s.shotNumber === shot.shotNumber);
                    if (idx >= 0) state.currentRoom.storyboardShots[idx] = res.shot;
                    renderStoryboardCount();
                    renderVideoStudioTab();
                    showToast("✓ Đã dựng xong Animatic .mp4 cho Shot #" + shot.shotNumber + "!", "success");
                } catch (err) { showToast(err.message, "error"); }
            });

            grid.appendChild(card);
        });
    }

    // =========================================================================
    // ROLES & PRODUCTION BIBLE
    // =========================================================================
    function renderRolesTab() {
        const grid = $("rolesGrid");
        grid.innerHTML = "";
        state.agents.forEach(agent => {
            const card = document.createElement("div");
            card.className = "role-card";
            card.style.setProperty("--role-color", agent.color);
            card.innerHTML = `
                <div class="role-card-head">
                    <div class="role-card-title">
                        <div class="msg-avatar" style="background:${agent.color}">${StudioMarkdown.escapeHtml(agent.badgeText)}</div>
                        <div>
                            <h4>${agent.order}. ${StudioMarkdown.escapeHtml(agent.name)}</h4>
                            <span>${StudioMarkdown.escapeHtml(agent.englishTitle)} • <code>${StudioMarkdown.escapeHtml(agent.shortTag)}</code></span>
                        </div>
                    </div>
                    <span class="role-phase-badge">${StudioMarkdown.escapeHtml(agent.phase)}</span>
                </div>
                <p style="font-size:12.4px;color:var(--text-secondary)">${StudioMarkdown.escapeHtml(agent.summary)}</p>
                <div class="role-columns">
                    <div class="role-box owns"><h5>✓ Phụ trách</h5><ul>${(agent.owns || []).map(x => `<li>${StudioMarkdown.escapeHtml(x)}</li>`).join("")}</ul></div>
                    <div class="role-box bounds"><h5>✕ Không lấn sân</h5><ul>${(agent.boundaries || []).map(x => `<li>${StudioMarkdown.escapeHtml(x)}</li>`).join("")}</ul></div>
                </div>
                <div class="role-footer">
                    <span>Đầu ra: ${StudioMarkdown.escapeHtml(agent.outputFormatSummary)}</span>
                    <button class="btn btn-secondary btn-sm btn-edit-agent">✏ Xem / Sửa Prompt</button>
                </div>
            `;
            card.querySelector(".btn-edit-agent").addEventListener("click", () => openEditAgentModal(agent));
            grid.appendChild(card);
        });
    }

    function renderBibleTab() {
        const container = $("bibleContent");
        container.innerHTML = "";
        const room = state.currentRoom;
        if (!room || !room.deliverables) {
            container.innerHTML = `<div class="empty-state"><h4>Hồ sơ Sản xuất đang trống</h4></div>`;
            return;
        }
        let count = 0;
        state.pipelineStages.forEach(stage => {
            (stage.agentIds || []).forEach(aid => {
                const del = room.deliverables[stage.key + ":" + aid];
                const activeVer = del ? getActiveVersionObj(del) : null;
                if (!del || !activeVer) return;
                count++;
                const sec = document.createElement("div");
                sec.className = "bible-section";
                sec.style.setProperty("--accent-color", del.color || "#f59e0b");
                sec.innerHTML = `
                    <div class="bible-section-head">
                        <div>
                            <strong style="color:${del.color || "#f59e0b"}">${StudioMarkdown.escapeHtml(stage.label)}</strong>
                            <div style="font-size:12px;color:var(--text-secondary)">
                                ${StudioMarkdown.escapeHtml(del.agentName)} • <span class="ver-chip active">${StudioMarkdown.escapeHtml(activeVer.label)}</span>
                            </div>
                        </div>
                        <button class="btn btn-secondary btn-sm btn-bible-edit">✏ Sửa tay</button>
                    </div>
                    ${StudioMarkdown.render(activeVer.content)}
                `;
                sec.querySelector(".btn-bible-edit").addEventListener("click", () => openHostEditModal(del));
                container.appendChild(sec);
            });
        });
        if (count === 0) container.innerHTML = `<div class="empty-state"><h4>Hồ sơ Sản xuất đang trống</h4><p>Hãy dán kết quả họp từ <strong>Google AI Studio</strong> ở tab Phòng họp để tự động tổng hợp Hồ sơ Sản xuất.</p></div>`;
    }

    // =========================================================================
    // MODALS & ACTIONS
    // =========================================================================
    function openVideoSettingsModal() {
        const vc = state.videoConfig || {};
        const prov = vc.provider === "MUSE_COOKIE" ? "MUSE_COOKIE" : "GOOGLE_FLOW";
        document.querySelectorAll('#formVideoSettings input[name="videoProvider"]').forEach(r => { r.checked = r.value === prov; });
        $("inputFlowProjectUrl").value = vc.flowProjectUrl || DEFAULT_FLOW_URL;
        $("inputFlowVideoModel").value = vc.flowVideoModel || DEFAULT_FLOW_VIDEO_MODEL;
        $("inputMuseCookie").value = "";
        $("savedMuseCookieHint").textContent = vc.hasMuseCookie ? ("(Đã lưu: " + vc.museCookieMasked + ")") : "(Chưa lưu Cookie)";
        $("inputMuseEndpointUrl").value = vc.museEndpointUrl || "";
        $("inputMuseWebUrl").value = vc.museWebUrl || "https://muse.ai";
        $("inputPromptField").value = vc.promptFieldName || "prompt";
        $("inputAspectRatio").value = vc.aspectRatio || "16:9";
        $("inputDefaultDuration").value = vc.defaultDurationSec || 8;
        $("videoTestResultBox").classList.add("hidden");
        syncVideoSettingsVisibility();
        openModal("modalVideoSettings");
    }

    function syncVideoSettingsVisibility() {
        const sel = document.querySelector('#formVideoSettings input[name="videoProvider"]:checked')?.value || "GOOGLE_FLOW";
        $("museCookieFields").classList.toggle("hidden", sel !== "MUSE_COOKIE");
    }

    function collectVideoConfigPayload() {
        const provider = document.querySelector('#formVideoSettings input[name="videoProvider"]:checked')?.value || "GOOGLE_FLOW";
        const cookieVal = $("inputMuseCookie").value.trim();
        return {
            provider,
            flowProjectUrl: $("inputFlowProjectUrl").value.trim() || DEFAULT_FLOW_URL,
            flowVideoModel: $("inputFlowVideoModel").value || DEFAULT_FLOW_VIDEO_MODEL,
            museCookie: cookieVal ? cookieVal : "__KEEP__",
            museEndpointUrl: $("inputMuseEndpointUrl").value.trim(),
            museWebUrl: $("inputMuseWebUrl").value.trim() || "https://muse.ai",
            promptFieldName: $("inputPromptField").value.trim() || "prompt",
            aspectRatio: $("inputAspectRatio").value.trim() || "16:9",
            defaultDurationSec: parseInt($("inputDefaultDuration").value || "8", 10)
        };
    }

    function openHostEditModal(del) {
        const active = getActiveVersionObj(del);
        $("hostEditKey").value = del.key;
        $("hostEditTitle").textContent = "✏ Chủ tọa chỉnh sửa: " + del.agentName;
        $("hostEditNote").value = "";
        $("hostEditContent").value = active ? active.content : "";
        openModal("modalHostEdit");
    }

    function openEditAgentModal(agent) {
        $("editAgentId").value = agent.id;
        $("editAgentModalTitle").textContent = "System Prompt: " + agent.name;
        $("editAgentName").value = agent.name;
        $("editAgentSummary").value = agent.summary || "";
        $("editAgentPrompt").value = agent.systemPrompt || "";
        openModal("modalEditAgent");
    }

    async function approveStageAction(stageKey) {
        if (!state.currentRoom) return;
        try {
            await api("/api/rooms/" + encodeURIComponent(state.currentRoom.id) + "/stages/" + encodeURIComponent(stageKey) + "/approve", {
                method: "POST", body: JSON.stringify({ continueNext: false })
            });
            await loadAiStudioPacket("", "", "", "");
            showToast("Đã chốt bản chặng này!", "success");
        } catch (err) { showToast(err.message, "error"); }
    }

    function switchTab(tabName) {
        state.activeTab = tabName;
        document.querySelectorAll(".tab-btn").forEach(btn => btn.classList.toggle("active", btn.dataset.tab === tabName));
        document.querySelectorAll(".tab-panel").forEach(panel => panel.classList.toggle("active", panel.id === "tab-" + tabName));
        if (tabName === "bible") renderBibleTab();
        if (tabName === "storyboard") renderVideoStudioTab();
    }

    async function copyMasterPromptAndOpenAiStudio() {
        if (!state.currentRoom) return;
        await loadMasterPacket($("masterHostNote") ? $("masterHostNote").value.trim() : "");
        if (!state.currentMasterPacket) return;
        await navigator.clipboard.writeText(state.currentMasterPacket.masterPrompt || "");
        state.cockpitMode = "master";
        state.cockpitCollapsed = false;
        switchTab("meeting");
        renderAiStudioCockpit();
        showToast("⚡ Đã copy Master Prompt 7 AI! Đang mở Google AI Studio...", "success");
        window.open(AI_STUDIO_URL, "_blank", "noopener");
    }

    // =========================================================================
    // EVENT BINDINGS
    // =========================================================================
    function bindStaticEvents() {
        $("btnToggleSidebar").addEventListener("click", () => $("appShell").classList.toggle("sidebar-collapsed"));
        $("btnToggleTheme").addEventListener("click", toggleTheme);
        $("btnTogglePipeline").addEventListener("click", () => {
            state.pipelineCollapsed = !state.pipelineCollapsed;
            $("pipelineBar").classList.toggle("collapsed", state.pipelineCollapsed);
            $("btnTogglePipeline").textContent = state.pipelineCollapsed ? "▸ 7 Chặng" : "▾ 7 Chặng";
        });
        $("btnToggleCockpitBody").addEventListener("click", () => {
            state.cockpitCollapsed = !state.cockpitCollapsed;
            renderAiStudioCockpit();
        });

        $("btnCockpitModeMaster").addEventListener("click", () => {
            state.cockpitMode = "master";
            state.cockpitCollapsed = false;
            renderAiStudioCockpit();
        });
        $("btnCockpitModeSingle").addEventListener("click", () => {
            state.cockpitMode = "single";
            state.cockpitCollapsed = false;
            renderAiStudioCockpit();
        });

        document.querySelectorAll(".tab-btn").forEach(btn => btn.addEventListener("click", () => switchTab(btn.dataset.tab)));
        document.querySelectorAll("[data-close-modal]").forEach(btn => btn.addEventListener("click", () => closeModal(btn.dataset.closeModal)));
        document.querySelectorAll(".modal-overlay").forEach(ov => ov.addEventListener("click", e => { if (e.target === ov) ov.classList.add("hidden"); }));

        // 1-Click 4-Phase triggers (Header + New Room Modal + Return Ribbon + Stop)
        $("btnOneClickRun").addEventListener("click", () => {
            if (!state.currentRoom) return;
            triggerOneClickForCurrentRoom(false);
        });
        $("btnStop").addEventListener("click", () => {
            if (!state.currentRoom) return;
            api("/api/rooms/" + encodeURIComponent(state.currentRoom.id) + "/stop", { method: "POST" }).catch(e => showToast(e.message, "error"));
        });
        $("btnReturnToOneClickView").addEventListener("click", () => {
            state.silentViewActive = true;
            renderOneClickHud();
        });
        $("btnNewRoomOneClick").addEventListener("click", async () => {
            const premise = $("inputRoomPremise").value.trim();
            if (!premise) {
                showToast("Vui lòng nhập chủ đề phim trước khi bấm 1-Click.", "error");
                $("inputRoomPremise").focus();
                return;
            }
            const videoScope = document.querySelector('#formNewRoom input[name="oneClickVideoScope"]:checked')?.value || "TOP_2";
            const btn = $("btnNewRoomOneClick");
            btn.disabled = true;
            try {
                const res = await api("/api/rooms/one-click-launch", {
                    method: "POST",
                    body: JSON.stringify({
                        title: $("inputRoomTitle").value.trim(),
                        premise,
                        targetDuration: $("inputRoomDuration").value.trim(),
                        targetAudience: $("inputRoomAudience").value.trim(),
                        productionScale: $("inputRoomScale").value.trim(),
                        meetingDepth: "FAST",
                        attachedReferenceText: pendingRefText,
                        videoScope,
                        videoEngine: "AUTO"
                    })
                });
                closeModal("modalNewRoom");
                await refreshRoomListSilently();
                await selectRoom(res.room.id);
                state.silentViewActive = true;
                switchTab("meeting");
                renderOneClickHud();
                showToast("⚡ Đã khởi chạy 1-Click 4 Pha tự động: Họp 7 AI → Ảnh 16:9 → Video → Final-Cut.mp4!", "success");
            } catch (err) { showToast(err.message, "error"); }
            finally { btn.disabled = false; }
        });

        // Master Prompt Copy inside Google AI Studio Cockpit
        $("btnCopyMasterAndOpen").addEventListener("click", copyMasterPromptAndOpenAiStudio);
        $("masterHostNote").addEventListener("change", () => loadMasterPacket($("masterHostNote").value.trim()));
        $("btnToggleMasterPreview").addEventListener("click", () => $("masterPromptPreview").classList.toggle("hidden"));
        $("btnPasteMasterClipboard").addEventListener("click", async () => {
            try {
                const clip = await navigator.clipboard.readText();
                if (!clip) { showToast("Clipboard đang trống.", "error"); return; }
                $("masterPasteInput").value = clip;
                showToast("Đã dán kết quả từ Clipboard!");
            } catch (err) {
                showToast("Trình duyệt chặn đọc Clipboard tự động — bạn hãy bấm Ctrl+V vào ô dán.", "error");
                $("masterPasteInput").focus();
            }
        });
        $("btnSubmitMasterBundle").addEventListener("click", async () => {
            if (!state.currentRoom) return;
            const pasted = $("masterPasteInput").value.trim();
            if (!pasted) { showToast("Hãy dán kết quả 7 AI từ Google AI Studio vào ô trước.", "error"); return; }
            const btn = $("btnSubmitMasterBundle");
            btn.disabled = true;
            try {
                const res = await api("/api/rooms/" + encodeURIComponent(state.currentRoom.id) + "/aistudio/submit-master", {
                    method: "POST", body: JSON.stringify({ content: pasted })
                });
                $("masterPasteInput").value = "";
                const fresh = await api("/api/rooms/" + encodeURIComponent(state.currentRoom.id));
                state.currentRoom = fresh.room;
                renderCurrentRoom();
                showToast(`✓ Đã tách ${res.importedSections || 0} mục, ${res.ingredientsCount || 0} Ingredients (Nano Banana 3) & ${res.shotsCount || 0} Shot cho Google Flow!`, "success");
            } catch (err) {
                showToast(err.message, "error");
            } finally {
                btn.disabled = false;
            }
        });

        // Quick 3-option Google Flow Video Model selector bar in Tab 2
        document.querySelectorAll(".flow-vpill").forEach(btn => {
            btn.addEventListener("click", async () => {
                const model = btn.dataset.flowVideo;
                try {
                    const res = await api("/api/video-config", {
                        method: "PUT",
                        body: JSON.stringify({ provider: "GOOGLE_FLOW", flowVideoModel: model })
                    });
                    state.videoConfig = { ...state.videoConfig, ...res.videoConfig };
                    renderProviderPillAndFlowLinks();
                    renderStoryboardGrid();
                    showToast("Đã chọn model tạo Video Google Flow: " + model, "success");
                } catch (err) { showToast(err.message, "error"); }
            });
        });

        // Live room toggles
        $("toggleAutoDebate").addEventListener("change", async () => {
            if (!state.currentRoom) return;
            await api("/api/rooms/" + encodeURIComponent(state.currentRoom.id) + "/settings", {
                method: "PUT", body: JSON.stringify({ autoDebateEnabled: $("toggleAutoDebate").checked })
            });
            state.currentRoom.autoDebateEnabled = $("toggleAutoDebate").checked;
            renderPipelineTrack();
            await loadAiStudioPacket("", "", "", "");
        });
        $("togglePauseApproval").addEventListener("change", async () => {
            if (!state.currentRoom) return;
            await api("/api/rooms/" + encodeURIComponent(state.currentRoom.id) + "/settings", {
                method: "PUT", body: JSON.stringify({ pauseForApproval: $("togglePauseApproval").checked })
            });
            state.currentRoom.pauseForApproval = $("togglePauseApproval").checked;
        });

        // Single-stage AI Studio Cockpit controls
        [$("cockpitStageSelect"), $("cockpitAgentSelect"), $("cockpitTurnTypeSelect")].forEach(sel => {
            sel.addEventListener("change", () => {
                loadAiStudioPacket($("cockpitStageSelect").value, $("cockpitAgentSelect").value, $("cockpitTurnTypeSelect").value, $("cockpitHostNote").value.trim());
            });
        });
        $("cockpitHostNote").addEventListener("change", () => {
            loadAiStudioPacket($("cockpitStageSelect").value, $("cockpitAgentSelect").value, $("cockpitTurnTypeSelect").value, $("cockpitHostNote").value.trim());
        });
        $("btnCopyAndOpenAiStudio").addEventListener("click", async () => {
            await loadAiStudioPacket($("cockpitStageSelect").value, $("cockpitAgentSelect").value, $("cockpitTurnTypeSelect").value, $("cockpitHostNote").value.trim());
            if (!state.currentPacket) return;
            await navigator.clipboard.writeText(state.currentPacket.combinedPrompt || "");
            showToast("Đã copy Prompt cho [" + state.currentPacket.agentName + "]! Đang mở Google AI Studio...", "success");
            window.open(AI_STUDIO_URL, "_blank", "noopener");
        });
        $("btnCopySystemOnly").addEventListener("click", async () => {
            if (!state.currentPacket) return;
            await navigator.clipboard.writeText(state.currentPacket.systemPrompt || "");
            showToast("Đã copy System Instructions!", "success");
        });
        $("btnCopyHandoffOnly").addEventListener("click", async () => {
            if (!state.currentPacket) return;
            await navigator.clipboard.writeText(state.currentPacket.handoffPrompt || "");
            showToast("Đã copy Yêu cầu & Hồ sơ bàn giao!", "success");
        });
        $("btnTogglePromptPreview").addEventListener("click", () => $("cockpitPromptPreview").classList.toggle("hidden"));
        $("btnPasteClipboard").addEventListener("click", async () => {
            try {
                const clip = await navigator.clipboard.readText();
                if (!clip) { showToast("Clipboard đang trống.", "error"); return; }
                $("cockpitPasteInput").value = clip;
                showToast("Đã dán từ Clipboard!");
            } catch (err) {
                showToast("Hãy bấm Ctrl+V vào ô dán.", "error");
                $("cockpitPasteInput").focus();
            }
        });
        $("btnSubmitAiStudio").addEventListener("click", async () => {
            if (!state.currentRoom || !state.currentPacket) return;
            const pasted = $("cockpitPasteInput").value.trim();
            if (!pasted) { showToast("Hãy dán câu trả lời từ Google AI Studio vào ô trước khi lưu.", "error"); return; }
            try {
                const res = await api("/api/rooms/" + encodeURIComponent(state.currentRoom.id) + "/aistudio/submit", {
                    method: "POST",
                    body: JSON.stringify({
                        stageKey: state.currentPacket.stageKey,
                        agentId: state.currentPacket.agentId,
                        turnType: state.currentPacket.turnType,
                        content: pasted,
                        hostNote: $("cockpitHostNote").value.trim()
                    })
                });
                $("cockpitPasteInput").value = "";
                $("cockpitHostNote").value = "";
                if (res.nextPacket) {
                    state.currentPacket = res.nextPacket;
                    renderAiStudioCockpit();
                }
                showToast("Đã lưu kết quả từ Google AI Studio & sang lượt kế!", "success");
            } catch (err) { showToast(err.message, "error"); }
        });

        $("btnSyncStale").addEventListener("click", async () => {
            if (!state.currentRoom) return;
            state.cockpitMode = "single";
            state.cockpitCollapsed = false;
            await loadAiStudioPacket("", "", "", "");
            showToast("Đã nạp chặng cần đồng bộ vào Google AI Studio Cockpit!");
        });

        // New room (Clean Google AI Studio)
        let pendingRefText = "";
        $("btnOpenNewRoom").addEventListener("click", () => {
            $("formNewRoom").reset();
            pendingRefText = "";
            if ($("refFileStatus")) $("refFileStatus").textContent = "";
            openModal("modalNewRoom");
            setTimeout(() => $("inputRoomPremise").focus(), 40);
        });
        if ($("inputRefFile")) {
            $("inputRefFile").addEventListener("change", (e) => {
                const file = e.target.files[0];
                if (!file) { pendingRefText = ""; $("refFileStatus").textContent = ""; return; }
                const reader = new FileReader();
                reader.onload = () => {
                    pendingRefText = String(reader.result || "").slice(0, 12000);
                    $("refFileStatus").textContent = "✓ Đã đọc tệp " + file.name + " (" + pendingRefText.length + " ký tự)";
                };
                reader.readAsText(file, "UTF-8");
            });
        }
        document.querySelectorAll(".preset-btn").forEach(btn => {
            btn.addEventListener("click", () => {
                const p = PRESETS[btn.dataset.preset];
                if (!p) return;
                $("inputRoomTitle").value = p.title;
                $("inputRoomPremise").value = p.premise;
                $("inputRoomDuration").value = p.targetDuration;
                $("inputRoomAudience").value = p.targetAudience;
                $("inputRoomScale").value = p.productionScale;
            });
        });
        $("formNewRoom").addEventListener("submit", async (e) => {
            e.preventDefault();
            try {
                const res = await api("/api/rooms", {
                    method: "POST",
                    body: JSON.stringify({
                        title: $("inputRoomTitle").value.trim(),
                        premise: $("inputRoomPremise").value.trim(),
                        targetDuration: $("inputRoomDuration").value.trim(),
                        targetAudience: $("inputRoomAudience").value.trim(),
                        productionScale: $("inputRoomScale").value.trim(),
                        attachedReferenceText: pendingRefText,
                        autoDebateEnabled: true,
                        pauseForApproval: false,
                        executionMode: "AI_STUDIO_WEB",
                        startMode: "none"
                    })
                });
                closeModal("modalNewRoom");
                await refreshRoomListSilently();
                state.cockpitMode = "master";
                state.cockpitCollapsed = false;
                await selectRoom(res.room.id);
                switchTab("meeting");
                showToast("✓ Đã tạo phòng \"" + res.room.title + "\"! Bấm ⚡ Copy Master Prompt 7 AI để mở Google AI Studio.", "success");
            } catch (err) { showToast(err.message, "error"); }
        });

        // Stage modal (Google AI Studio only)
        $("formRerunStage").addEventListener("submit", async (e) => {
            e.preventDefault();
            const stKey = $("rerunStageKey").value;
            const note = $("rerunStageNote").value.trim();
            closeModal("modalRerunStage");
            state.cockpitMode = "single";
            state.cockpitCollapsed = false;
            $("cockpitHostNote").value = note;
            await loadAiStudioPacket(stKey, "", "DRAFT", note);
            showToast("Đã nạp chặng vào Google AI Studio Cockpit!");
        });
        $("btnDebateFromStageModal").addEventListener("click", async () => {
            const stKey = $("rerunStageKey").value;
            closeModal("modalRerunStage");
            state.cockpitMode = "single";
            state.cockpitCollapsed = false;
            await loadAiStudioPacket(stKey, "", "CRITIQUE", "");
            showToast("Đã nạp Phản biện vào Google AI Studio Cockpit!");
        });

        // Host direct edit
        $("formHostEdit").addEventListener("submit", async (e) => {
            e.preventDefault();
            const key = $("hostEditKey").value;
            try {
                const res = await api("/api/rooms/" + encodeURIComponent(state.currentRoom.id) + "/deliverables/" + encodeURIComponent(key), {
                    method: "PUT", body: JSON.stringify({ content: $("hostEditContent").value, editNote: $("hostEditNote").value.trim() })
                });
                state.currentRoom.deliverables[key] = res.deliverable;
                closeModal("modalHostEdit");
                renderMeetingFeed();
                renderBibleTab();
                showToast("Đã lưu phiên bản Chủ tọa chỉnh sửa!", "success");
            } catch (err) { showToast(err.message, "error"); }
        });

        // Sequence Player & FFmpeg Stitching
        const player = $("sequenceVideoPlayer");
        player.addEventListener("ended", () => {
            if (!state.seqPlaying || !state.currentRoom) return;
            const shots = state.currentRoom.storyboardShots || [];
            for (let i = state.seqIndex + 1; i < shots.length; i++) {
                if (shots[i].videoUrl) { playShotInMonitor(i, true); return; }
            }
            state.seqPlaying = false;
            showToast("Đã phát hết các Shot trong Timeline!", "success");
        });
        $("btnPlaySequence").addEventListener("click", () => {
            const shots = (state.currentRoom && state.currentRoom.storyboardShots) || [];
            const firstIdx = shots.findIndex(s => s.videoUrl);
            if (firstIdx >= 0) playShotInMonitor(firstIdx, true);
        });
        $("btnPrevShot").addEventListener("click", () => {
            const shots = (state.currentRoom && state.currentRoom.storyboardShots) || [];
            for (let i = Math.max(0, state.seqIndex) - 1; i >= 0; i--) {
                if (shots[i].videoUrl) { playShotInMonitor(i, false); return; }
            }
        });
        $("btnNextShot").addEventListener("click", () => {
            const shots = (state.currentRoom && state.currentRoom.storyboardShots) || [];
            for (let i = state.seqIndex + 1; i < shots.length; i++) {
                if (shots[i].videoUrl) { playShotInMonitor(i, false); return; }
            }
        });
        $("btnStitchFfmpeg").addEventListener("click", async () => {
            if (!state.currentRoom) return;
            const btn = $("btnStitchFfmpeg");
            btn.disabled = true;
            btn.textContent = "⏳ FFmpeg đang ghép...";
            try {
                const res = await api("/api/rooms/" + encodeURIComponent(state.currentRoom.id) + "/video/stitch", { method: "POST" });
                state.currentRoom.finalVideoUrl = res.finalVideoUrl;
                renderTimelineStudio();
                $("sequencePlaceholder").classList.add("hidden");
                player.classList.remove("hidden");
                $("sequenceHud").classList.remove("hidden");
                $("sequenceHudShot").textContent = "FINAL CUT (" + res.stitchedClips + " Shots)";
                $("sequenceHudDesc").textContent = "Ghép hoàn chỉnh bằng FFmpeg • " + Math.round((res.sizeBytes || 0) / 1024) + " KB";
                player.src = res.finalVideoUrl;
                player.play().catch(() => {});
                showToast("Ghép xuất Final Cut .mp4 thành công!", "success");
            } catch (err) { showToast(err.message, "error"); }
            finally { btn.disabled = false; btn.textContent = "🎞️ Ghép Final Cut (.mp4)"; }
        });

        $("btnExtractStoryboard").addEventListener("click", async () => {
            if (!state.currentRoom) return;
            try {
                const res = await api("/api/rooms/" + encodeURIComponent(state.currentRoom.id) + "/storyboard/extract", { method: "POST", body: "{}" });
                state.currentRoom.storyboardShots = res.shots || [];
                state.currentRoom.flowIngredients = res.ingredients || [];
                renderStoryboardCount();
                renderVideoStudioTab();
                showToast("Đã tách " + state.currentRoom.storyboardShots.length + " Shot & bộ Flow Ingredients (Nano Banana 3)!", "success");
            } catch (err) { showToast(err.message, "error"); }
        });

        // Google Flow & Muse Cookie Settings modal
        $("btnOpenVideoSettings").addEventListener("click", openVideoSettingsModal);
        $("btnOpenVideoSettingsBar").addEventListener("click", openVideoSettingsModal);
        document.querySelectorAll('#formVideoSettings input[name="videoProvider"]').forEach(r => {
            r.addEventListener("change", syncVideoSettingsVisibility);
        });
        $("btnTestVideoConfig").addEventListener("click", async () => {
            const box = $("videoTestResultBox");
            box.className = "test-result full";
            box.textContent = "Đang kiểm tra cấu hình...";
            try {
                const res = await api("/api/video-config/test", { method: "POST", body: JSON.stringify(collectVideoConfigPayload()) });
                box.className = "test-result full " + (res.ok ? "ok" : "fail");
                box.textContent = res.message;
            } catch (err) {
                box.className = "test-result full fail";
                box.textContent = err.message;
            }
        });
        $("formVideoSettings").addEventListener("submit", async (e) => {
            e.preventDefault();
            try {
                const res = await api("/api/video-config", { method: "PUT", body: JSON.stringify(collectVideoConfigPayload()) });
                state.videoConfig = { ...state.videoConfig, ...res.videoConfig };
                renderProviderPillAndFlowLinks();
                renderStoryboardGrid();
                closeModal("modalVideoSettings");
                showToast("Đã lưu cấu hình Google Flow / Muse Cookie!", "success");
            } catch (err) { showToast(err.message, "error"); }
        });

        // Quick audits & composer -> load straight into Google AI Studio Cockpit
        $("btnSendChat").addEventListener("click", sendToAiStudioCockpit);
        $("chatInput").addEventListener("keydown", (e) => { if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); sendToAiStudioCockpit(); } });
        document.querySelectorAll("[data-audit]").forEach(btn => {
            btn.addEventListener("click", async () => {
                if (!state.currentRoom) return;
                const mapAudit = {
                    psychological_audit: ["character", "Thực hiện Kiểm toán tâm lý cho kịch bản hiện tại, chỉ ra chỗ phi logic mà không viết thay kịch bản."],
                    sonic_sync_audit: ["audio_script", "Đối chiếu kịch bản thoại & đảm bảo Sonic Motifs, VO và thẻ [AMB]/[SFX]/[MUSIC]/[SILENCE] khớp từng giây."],
                    editing_audit: ["editor", "Rà soát Shot List của tổ Quay phim để cảnh báo lỗi khó dựng và đề xuất J-Cut/L-Cut."],
                    director_signoff: ["director", "Thực hiện Tổng duyệt Đạo diễn toàn bộ 6 tổ, kiểm tra nhất quán và chốt bấm máy."]
                };
                const [aid, note] = mapAudit[btn.dataset.audit] || ["director", ""];
                state.cockpitMode = "single";
                state.cockpitCollapsed = false;
                $("cockpitHostNote").value = note;
                await loadAiStudioPacket("discussion", aid, "DISCUSSION", note);
                showToast("Đã nạp yêu cầu kiểm tra chéo vào Google AI Studio Cockpit!");
            });
        });

        // Edit Agent & Reset
        $("formEditAgent").addEventListener("submit", async (e) => {
            e.preventDefault();
            const id = $("editAgentId").value;
            try {
                const res = await api("/api/agents/" + encodeURIComponent(id), {
                    method: "PUT",
                    body: JSON.stringify({
                        name: $("editAgentName").value.trim(),
                        summary: $("editAgentSummary").value.trim(),
                        systemPrompt: $("editAgentPrompt").value
                    })
                });
                const idx = state.agents.findIndex(a => a.id === id);
                if (idx >= 0) state.agents[idx] = res.agent;
                rebuildAgentMap();
                renderAgentRoster();
                renderSelectDropdowns();
                renderRoleFilterBar();
                renderRolesTab();
                closeModal("modalEditAgent");
                showToast("Đã cập nhật Prompt cho " + res.agent.name, "success");
            } catch (err) { showToast(err.message, "error"); }
        });
        $("btnResetAgents").addEventListener("click", async () => {
            if (!confirm("Khôi phục toàn bộ 7 System Prompt gốc?")) return;
            const res = await api("/api/agents/reset", { method: "POST" });
            state.agents = res.agents || [];
            rebuildAgentMap();
            renderAgentRoster();
            renderSelectDropdowns();
            renderRoleFilterBar();
            renderRolesTab();
            showToast("Đã khôi phục 7 Prompt gốc!", "success");
        });
        $("btnCopyBible").addEventListener("click", async () => {
            if (!state.currentRoom) return;
            const res = await fetch("/api/rooms/" + encodeURIComponent(state.currentRoom.id) + "/export");
            await navigator.clipboard.writeText(await res.text());
            showToast("Đã sao chép Markdown!", "success");
        });
    }

    async function sendToAiStudioCockpit() {
        if (!state.currentRoom) return;
        const input = $("chatInput");
        const message = input.value.trim();
        if (!message) return;
        let aid = $("targetAgentSelect").value || "director";
        state.agents.forEach(a => {
            if (message.toLowerCase().includes(a.shortTag.toLowerCase())) aid = a.id;
        });
        state.cockpitMode = "single";
        state.cockpitCollapsed = false;
        $("cockpitHostNote").value = message;
        input.value = "";
        await loadAiStudioPacket("discussion", aid, "DISCUSSION", message);
        showToast("Đã nạp câu hỏi vào Google AI Studio Cockpit — bấm Copy & Mở AI Studio!");
    }

    function getActiveVersionObj(del) {
        if (!del || !del.versions || del.versions.length === 0) return null;
        return del.versions.find(v => v.version === del.activeVersion) || del.versions[del.versions.length - 1];
    }

    function roleTagHtml(tag, versionNumber) {
        if (!tag || tag === "BRIEF" || tag === "DISCUSSION") return "";
        const vText = versionNumber > 0 ? (" v" + versionNumber) : "";
        switch (tag) {
            case "DRAFT": return `<span class="role-tag-badge DRAFT">Bản nháp${vText}</span>`;
            case "CRITIQUE": return `<span class="role-tag-badge CRITIQUE">⚔ Phản biện</span>`;
            case "ARBITRATION": return `<span class="role-tag-badge ARBITRATION">⚖ Phân xử</span>`;
            case "REVISION": return `<span class="role-tag-badge REVISION">✨ Hoàn thiện${vText}</span>`;
            case "HOST_EDIT": return `<span class="role-tag-badge HOST_EDIT">✏ Chủ tọa sửa${vText}</span>`;
            default: return "";
        }
    }

    function scrollFeedToBottom() {
        requestAnimationFrame(() => {
            const feed = $("meetingFeed");
            if (feed) feed.scrollTop = feed.scrollHeight;
        });
    }

    // =========================================================================
    // 1-CLICK 4-PHASE SILENT HUD & STUDIO RESULT SHOWCASE (FLOW + MUSE COOKIE)
    // =========================================================================
    async function triggerOneClickForCurrentRoom(rerunMeeting) {
        const room = state.currentRoom;
        if (!room) return;
        const videoScope = $("headerOneClickScope") ? $("headerOneClickScope").value : "TOP_2";
        try {
            await api("/api/rooms/" + encodeURIComponent(room.id) + "/one-click", {
                method: "POST",
                body: JSON.stringify({ videoScope, videoEngine: "AUTO", rerunMeeting: Boolean(rerunMeeting) })
            });
            state.silentViewActive = true;
            switchTab("meeting");
            renderOneClickHud();
            showToast("⚡ Đang chạy tự động trọn 4 Pha (Họp 7 AI → Ảnh 16:9 → Video → Ghép Final-Cut.mp4)!", "success");
        } catch (err) {
            showToast(err.message, "error");
        }
    }

    function videoBadgeClass(src) {
        if (src && src.startsWith("FLOW_")) return "veo";
        if (src === "MUSE_COOKIE") return "muse";
        if (src === "ANIMATIC_FFMPEG") return "animatic";
        return "";
    }

    function renderOneClickHud() {
        const hud = $("oneClickHud");
        const ribbon = $("oneClickReturnRibbon");
        if (!hud || !ribbon) return;

        const room = state.currentRoom;
        const oc = room && room.oneClickState ? room.oneClickState : null;
        const hasOcContext = Boolean(oc && (oc.active || oc.phase === "DONE" || oc.phase === "ERROR"));
        const showHud = Boolean(hasOcContext && state.silentViewActive);

        hud.classList.toggle("hidden", !showHud);
        ribbon.classList.toggle("hidden", !(hasOcContext && !showHud));
        if (hasOcContext && !showHud && $("oneClickReturnText")) {
            $("oneClickReturnText").innerHTML = oc.active
                ? `⏳ <strong>1-Click 4 Pha đang chạy (${oc.progressPercent || 0}%)</strong> — ${StudioMarkdown.escapeHtml(oc.currentStepText || "")}`
                : `👁 Bạn đang xem <strong>Biên bản họp 7 AI &amp; Google AI Studio Cockpit</strong> của dự án đã chạy 1-Click.`;
        }

        const meetingChrome = [
            $("pipelineBar"),
            $("approvalBanner"),
            $("aiStudioCockpit"),
            $("roleFilterBar"),
            $("meetingFeed"),
            document.querySelector(".composer-shell")
        ];
        if (showHud) {
            meetingChrome.forEach(el => { if (el) el.classList.add("hidden"); });
        } else {
            if ($("pipelineBar")) $("pipelineBar").classList.remove("hidden");
            if ($("aiStudioCockpit")) $("aiStudioCockpit").classList.remove("hidden");
            if ($("roleFilterBar")) $("roleFilterBar").classList.remove("hidden");
            if ($("meetingFeed")) $("meetingFeed").classList.remove("hidden");
            const comp = document.querySelector(".composer-shell");
            if (comp) comp.classList.remove("hidden");
            renderApprovalBanner();
            hud.innerHTML = "";
            return;
        }

        const shots = room.storyboardShots || [];
        const readyVids = shots.filter(s => s.videoUrl && s.videoUrl.length > 0);
        const warnings = oc.warnings || [];
        const isDone = !oc.active && oc.phase === "DONE";
        const isError = !oc.active && oc.phase === "ERROR";
        const activeVidModel = currentFlowVideoModel();
        const isMuseMode = state.videoConfig && state.videoConfig.provider === "MUSE_COOKIE";
        const scopeLabel = oc.videoScope === "ALL_SHOTS" ? "Toàn bộ Shot"
            : (oc.videoScope === "IMAGES_ONLY" ? "Chỉ Ảnh 16:9" : "2 Shot chính");

        const phaseDefs = [
            { key: "MEETING", num: "PHA 1", icon: "🤖", title: "Họp 7 AI & Prompt", desc: "Tự họp 7 tổ & xuất bộ Prompt Flow / AI Studio" },
            { key: "IMAGES", num: "PHA 2", icon: "🍌", title: "Tạo Ảnh 16:9", desc: "Dựng ảnh 16:9 + Prompt Nano Banana 3" },
            { key: "VIDEOS", num: "PHA 3", icon: "🎥", title: "Tạo Video", desc: (isMuseMode ? "Muse Cookie / Animatic (" : "Animatic + Prompt " + activeVidModel + " (") + scopeLabel + ")" },
            { key: "STITCHING", num: "PHA 4", icon: "🎞️", title: "Ghép Final Cut", desc: "FFmpeg chuẩn hóa & xuất Final-Cut.mp4" }
        ];
        const orderIdx = { IDLE: -1, MEETING: 0, IMAGES: 1, VIDEOS: 2, STITCHING: 3, DONE: 4, ERROR: -1 };
        const curIdx = orderIdx[oc.phase] != null ? orderIdx[oc.phase] : -1;

        const phasesHtml = phaseDefs.map((p, idx) => {
            let cls = "pending";
            let statusTxt = "○ Chờ";
            if (oc.videoScope === "IMAGES_ONLY" && idx >= 2) {
                cls = "skipped";
                statusTxt = "— Bỏ qua";
            } else if (isDone || curIdx > idx) {
                cls = "done";
                statusTxt = "✓ Xong";
            } else if (oc.active && curIdx === idx) {
                cls = "active";
                statusTxt = "● Đang chạy";
            }
            return `
                <div class="oc-phase-card ${cls}">
                    <div class="oc-phase-top"><span>${p.num}</span><span>${statusTxt}</span></div>
                    <div class="oc-phase-title">${p.icon} ${p.title}</div>
                    <div class="oc-phase-desc">${StudioMarkdown.escapeHtml(p.desc)}</div>
                </div>
            `;
        }).join("");

        const warningsHtml = warnings.length > 0 ? `
            <div class="oneclick-warnings">
                <strong>ℹ️ Ghi chú luồng tự động (Google AI Studio • Google Flow • Muse Cookie):</strong>
                ${warnings.map(w => `<div>• ${StudioMarkdown.escapeHtml(w)}</div>`).join("")}
            </div>
        ` : "";

        const galleryHtml = shots.length > 0 ? `
            <div class="oneclick-panel">
                <div class="oneclick-head">
                    <div>
                        <div class="oneclick-kicker">🎞️ LƯỚI 16:9 (${shots.length} SHOT • ${readyVids.length} VIDEO • ẢNH: NANO BANANA 3 • VIDEO: ${StudioMarkdown.escapeHtml(activeVidModel)})</div>
                        <h3 style="font-size:15.5px">Ảnh &amp; Video từng Shot — Thay clip thật từ Google Flow / Muse rồi ghép lại Final Cut</h3>
                    </div>
                    <div style="display:flex;gap:7px;flex-wrap:wrap">
                        <a class="btn btn-oneclick btn-sm" href="${StudioMarkdown.escapeHtml(currentFlowUrl())}" target="_blank" rel="noopener">🌊 Mở Google Flow ↗</a>
                        <button type="button" class="btn btn-emerald btn-sm" id="btnOcRestitch" ${readyVids.length === 0 || !state.ffmpegAvailable ? "disabled" : ""}>🎞️ Ghép lại Final-Cut.mp4</button>
                        <button type="button" class="btn btn-secondary btn-sm" id="btnOcOpenVideoStudio">🎬 Mở Xưởng Flow &amp; Muse</button>
                    </div>
                </div>
                <div class="oneclick-gallery-grid">
                    ${shots.map(s => {
                        const hasVid = Boolean(s.videoUrl);
                        const hasImg = Boolean(s.imageUrl);
                        const badgeText = hasVid ? videoSourceLabel(s.videoSource)
                            : (s.imageSource === "NANO_BANANA_3" ? "🍌 Nano Banana 3" : "📐 Khung 16:9");
                        const badgeCls = hasVid ? videoBadgeClass(s.videoSource) : "";
                        const posterAttr = hasImg ? ` poster="${StudioMarkdown.escapeHtml(s.imageUrl)}"` : "";
                        const mediaHtml = hasVid
                            ? `<video src="${StudioMarkdown.escapeHtml(s.videoUrl)}"${posterAttr} controls playsinline muted></video>`
                            : (hasImg ? `<img src="${StudioMarkdown.escapeHtml(s.imageUrl)}" alt="Shot #${s.shotNumber}">` : `<div style="height:100%;display:flex;align-items:center;justify-content:center;color:var(--text-muted);font-size:12px">Đang dựng...</div>`);
                        return `
                            <div class="oc-shot-tile">
                                <div class="oc-shot-media">
                                    ${mediaHtml}
                                    <span class="oc-shot-badge ${badgeCls}">${badgeText}</span>
                                </div>
                                <div class="oc-shot-foot">
                                    <div class="oc-shot-foot-top">
                                        <span>SHOT #${s.shotNumber}</span>
                                        <span style="font-size:11px;color:var(--text-muted)">${StudioMarkdown.escapeHtml(s.durationText || "")}</span>
                                    </div>
                                    <div class="oc-shot-foot-desc">${StudioMarkdown.escapeHtml(s.visualBlocking || s.shotSizeAndAngle || "")}</div>
                                    <div class="oc-shot-foot-actions">
                                        <button type="button" class="btn btn-amber btn-sm btn-oc-copy-img" data-shot="${s.shotNumber}" title="Copy Prompt Ảnh Nano Banana 3 & mở Google Flow">🍌 Ảnh Flow</button>
                                        <button type="button" class="btn btn-secondary btn-sm btn-oc-copy-vid" data-shot="${s.shotNumber}" title="Copy Prompt Video (${StudioMarkdown.escapeHtml(activeVidModel)}) & mở Google Flow">🎥 Video Flow</button>
                                        <label class="btn btn-emerald btn-sm" style="cursor:pointer" title="Upload clip .mp4 thật từ Google Flow / Muse thay thế Shot này">
                                            ⬆ .mp4
                                            <input type="file" accept="video/mp4,video/webm,video/quicktime" class="hidden input-oc-shot-vid" data-shot="${s.shotNumber}">
                                        </label>
                                    </div>
                                </div>
                            </div>
                        `;
                    }).join("")}
                </div>
            </div>
        ` : "";

        if (isDone) {
            const hasFinal = Boolean(room.finalVideoUrl);
            const firstVisual = shots.find(s => s.videoUrl || s.imageUrl);
            const firstImgShot = shots.find(s => s.imageUrl);
            const finalPoster = firstImgShot ? ` poster="${StudioMarkdown.escapeHtml(firstImgShot.imageUrl)}"` : "";
            const heroMediaHtml = hasFinal
                ? `<video id="ocFinalVideoPlayer" src="${StudioMarkdown.escapeHtml(room.finalVideoUrl)}"${finalPoster} controls playsinline></video>`
                : (firstVisual && firstVisual.videoUrl
                    ? `<video src="${StudioMarkdown.escapeHtml(firstVisual.videoUrl)}"${finalPoster} controls playsinline></video>`
                    : (firstVisual && firstVisual.imageUrl
                        ? `<img src="${StudioMarkdown.escapeHtml(firstVisual.imageUrl)}" style="width:100%;height:100%;object-fit:cover" alt="Preview">`
                        : `<div style="color:var(--text-muted);padding:24px;text-align:center">Chưa có Final-Cut.mp4 — mở Xưởng Flow &amp; Muse để ghép video.</div>`));

            hud.innerHTML = `
                <div class="oneclick-panel done">
                    <div class="oneclick-head">
                        <div>
                            <div class="oneclick-kicker">✓ 1-CLICK HOÀN TẤT 4 PHA — SẴN SÀNG PHÁT</div>
                            <h3>🎬 Thành Phẩm Phim: ${StudioMarkdown.escapeHtml(room.title)}</h3>
                            <div class="oneclick-sub">${StudioMarkdown.escapeHtml(oc.currentStepText || "")}</div>
                        </div>
                        <div class="oneclick-head-actions">
                            <button type="button" class="btn btn-secondary btn-sm" id="btnOcViewTranscript">👁 Xem biên bản 7 AI &amp; AI Studio</button>
                            <button type="button" class="btn btn-oneclick btn-sm" id="btnOcRerun">↻ Chạy lại 1-Click</button>
                        </div>
                    </div>

                    <div class="oneclick-phases-grid">${phasesHtml}</div>

                    <div class="showcase-hero-grid">
                        <div class="showcase-player-box">${heroMediaHtml}</div>
                        <div class="showcase-side-card">
                            <h4>🎬 Chốt bấm máy từ Đạo diễn</h4>
                            <div class="showcase-director-md">${StudioMarkdown.render(oc.summaryNotes || "Đã hoàn tất 7 tổ kịch bản, ảnh 16:9, video và ghép Final-Cut.mp4.")}</div>
                            <div class="showcase-cta-stack">
                                ${hasFinal ? `<a class="btn btn-emerald btn-sm" href="${StudioMarkdown.escapeHtml(room.finalVideoUrl)}" download="Final-Cut.mp4">⬇ Tải Final-Cut.mp4</a>` : ""}
                                <button type="button" class="btn btn-amber btn-sm" id="btnOcHeroOpenStudio">🎬 Xưởng Flow &amp; Muse</button>
                                <a class="btn btn-secondary btn-sm" href="/api/rooms/${encodeURIComponent(room.id)}/export/print" target="_blank">🖨️ In PDF</a>
                                <button type="button" class="btn btn-ghost btn-sm" id="btnOcHeroTranscript">👁 Xem biên bản 7 AI</button>
                            </div>
                        </div>
                    </div>
                    ${warningsHtml}
                </div>
                ${galleryHtml}
            `;
        } else {
            hud.innerHTML = `
                <div class="oneclick-panel ${oc.active ? "running" : ""}">
                    <div class="oneclick-head">
                        <div>
                            <div class="oneclick-kicker">${oc.active ? "⚡ HỘP ĐEN 4 PHA ĐANG CHẠY TỰ ĐỘNG" : "⚠ 1-CLICK GẶP SỰ CỐ"}</div>
                            <h3>${StudioMarkdown.escapeHtml(room.title)}</h3>
                            <div class="oneclick-sub">Đang tự động họp 7 AI &amp; viết prompt → dựng ảnh 16:9 → tạo video → ghép Final-Cut.mp4.</div>
                        </div>
                        <div class="oneclick-head-actions">
                            <button type="button" class="btn btn-secondary btn-sm" id="btnOcViewTranscript">👁 Xem biên bản 7 AI</button>
                            ${oc.active
                                ? `<button type="button" class="btn btn-danger btn-sm" id="btnOcStop">⏹ Dừng</button>`
                                : `<button type="button" class="btn btn-oneclick btn-sm" id="btnOcRerun">↻ Thử chạy lại</button>`}
                        </div>
                    </div>

                    <div class="oneclick-progress-wrap">
                        <div class="oneclick-progress-bar">
                            <div class="oneclick-progress-fill" style="width:${oc.progressPercent || 5}%"></div>
                        </div>
                        <div class="oneclick-live-line">
                            <span>${oc.active ? '<span class="spinner" style="display:inline-block;margin-right:6px;vertical-align:middle"></span>' : ""}${StudioMarkdown.escapeHtml(oc.currentStepText || (isError ? "Đã dừng do lỗi." : "Đang chuẩn bị..."))}</span>
                            <span class="oneclick-pct">${oc.progressPercent || 0}%</span>
                        </div>
                    </div>

                    <div class="oneclick-phases-grid">${phasesHtml}</div>
                    ${warningsHtml}
                </div>
                ${galleryHtml}
            `;
        }

        const bindToggleTranscript = (id) => {
            const b = $(id);
            if (b) b.addEventListener("click", () => {
                state.silentViewActive = false;
                renderOneClickHud();
                renderMeetingFeed();
                scrollFeedToBottom();
            });
        };
        bindToggleTranscript("btnOcViewTranscript");
        bindToggleTranscript("btnOcHeroTranscript");

        if ($("btnOcStop")) {
            $("btnOcStop").addEventListener("click", () => {
                api("/api/rooms/" + encodeURIComponent(room.id) + "/one-click/stop", { method: "POST" }).catch(e => showToast(e.message, "error"));
            });
        }
        if ($("btnOcRerun")) $("btnOcRerun").addEventListener("click", () => triggerOneClickForCurrentRoom(false));
        if ($("btnOcOpenVideoStudio")) $("btnOcOpenVideoStudio").addEventListener("click", () => switchTab("storyboard"));
        if ($("btnOcHeroOpenStudio")) $("btnOcHeroOpenStudio").addEventListener("click", () => switchTab("storyboard"));
        if ($("btnOcRestitch")) {
            $("btnOcRestitch").addEventListener("click", async () => {
                try {
                    const res = await api("/api/rooms/" + encodeURIComponent(room.id) + "/video/stitch", { method: "POST" });
                    state.currentRoom.finalVideoUrl = res.finalVideoUrl;
                    renderOneClickHud();
                    showToast("✓ Đã ghép lại Final-Cut.mp4 mới nhất!", "success");
                } catch (err) { showToast(err.message, "error"); }
            });
        }

        hud.querySelectorAll(".btn-oc-copy-img").forEach(btn => {
            btn.addEventListener("click", () => {
                const s = shots.find(x => x.shotNumber === parseInt(btn.dataset.shot, 10));
                if (!s) return;
                navigator.clipboard.writeText(s.imagePromptEn || "").then(() => {
                    showToast("Đã copy Prompt Nano Banana 3 Shot #" + s.shotNumber + "! Đang mở Google Flow...", "success");
                    window.open(currentFlowUrl(), "_blank", "noopener");
                });
            });
        });
        hud.querySelectorAll(".btn-oc-copy-vid").forEach(btn => {
            btn.addEventListener("click", () => {
                const s = shots.find(x => x.shotNumber === parseInt(btn.dataset.shot, 10));
                if (!s) return;
                navigator.clipboard.writeText(s.flowVideoPromptEn || "").then(() => {
                    showToast("Đã copy Prompt Video (" + activeVidModel + ") Shot #" + s.shotNumber + "! Đang mở Google Flow...", "success");
                    window.open(currentFlowUrl(), "_blank", "noopener");
                });
            });
        });
        hud.querySelectorAll(".input-oc-shot-vid").forEach(inp => {
            inp.addEventListener("change", async (e) => {
                const file = e.target.files[0];
                if (!file) return;
                const shotNum = parseInt(inp.dataset.shot, 10);
                const ext = (file.name.split(".").pop() || "mp4").toLowerCase();
                const modelParam = isMuseMode ? "muse" : activeVidModel;
                try {
                    const res = await fetch("/api/rooms/" + encodeURIComponent(room.id) + "/video/upload/" + shotNum
                            + "?ext=" + encodeURIComponent(ext) + "&model=" + encodeURIComponent(modelParam), {
                        method: "POST", body: file
                    });
                    const data = await res.json();
                    if (!res.ok) throw new Error(data.error || "Upload lỗi");
                    const idx = state.currentRoom.storyboardShots.findIndex(x => x.shotNumber === shotNum);
                    if (idx >= 0) state.currentRoom.storyboardShots[idx] = data.shot;
                    renderStoryboardCount();
                    renderOneClickHud();
                    showToast("✓ Đã thay clip thật (" + modelParam + ") cho Shot #" + shotNum + "! Bấm '🎞️ Ghép lại Final-Cut.mp4' để cập nhật phim.", "success");
                } catch (err) { showToast(err.message, "error"); }
            });
        });
    }

    function statusLabel(status) {
        switch (status) {
            case "PAUSED": return "Đang họp";
            case "AWAITING_APPROVAL": return "Chờ duyệt";
            case "COMPLETED": return "Hoàn tất 7 chặng";
            default: return "Sẵn sàng";
        }
    }

    document.addEventListener("DOMContentLoaded", init);
})();
