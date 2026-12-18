package com.bienkich.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Defines the canonical 7-stage (8-turn) handoff pipeline from the shared Gemini chat:
 * 1. Director Vision -> 2. Character + Art (Parallel) -> 3. Screenwriter -> 4. Audio Scriptwriter
 * -> 5. Storyboard & DOP -> 6. Editor & Post Sound -> 7. Director Final Sign-off.
 */
public enum PipelineStage {
    STAGE_1_DIRECTOR_VISION(
            0,
            "stage_1_director_vision",
            "Chặng 1 — Đạo diễn chốt Tầm nhìn",
            "Chuyển hóa ý tưởng thô thành Creative Brief, định hướng cho 6 tổ chuyên môn và đánh giá tính khả thi.",
            List.of("director"),
            false,
            List.of()
    ),
    STAGE_2_WORLD_AND_CHARACTER(
            1,
            "stage_2_world_and_character",
            "Chặng 2 — Nhân vật & Mỹ thuật (Song song)",
            "Hai tổ Nhân vật & Tâm lý và Bối cảnh & Mỹ thuật họp song song để xây dựng con người và thế giới thị giác.",
            List.of("character", "art"),
            true,
            List.of("stage_1_director_vision")
    ),
    STAGE_3_SCREENPLAY_DIALOGUE(
            2,
            "stage_3_screenplay_dialogue",
            "Chặng 3 — Biên kịch & Thoại",
            "Viết kịch bản phân cảnh chuẩn quốc tế, lời thoại giàu ẩn ý (Subtext) dựa trên nền tảng tâm lý & bối cảnh.",
            List.of("screenwriter"),
            false,
            List.of("stage_1_director_vision", "stage_2_world_and_character")
    ),
    STAGE_4_AUDIO_SCRIPT(
            3,
            "stage_4_audio_script",
            "Chặng 4 — Biên kịch & Âm thanh (Tiền kỳ)",
            "Thiết kế Sonic Motifs, lời bình/VO và cài cắm thẻ âm thanh [AMB] [SFX] [MUSIC] [SILENCE] vào kịch bản.",
            List.of("audio_script"),
            false,
            List.of("stage_1_director_vision", "stage_2_world_and_character", "stage_3_screenplay_dialogue")
    ),
    STAGE_5_STORYBOARD_DOP(
            4,
            "stage_5_storyboard_dop",
            "Chặng 5 — Storyboard & Quay phim (DOP)",
            "Chuyển kịch bản thành bảng Shot List chi tiết: cỡ cảnh, góc máy, chuyển động, ống kính, blocking và ánh sáng.",
            List.of("cinematographer"),
            false,
            List.of("stage_1_director_vision", "stage_2_world_and_character", "stage_3_screenplay_dialogue", "stage_4_audio_script")
    ),
    STAGE_6_POST_EDIT_SOUND(
            5,
            "stage_6_post_edit_sound",
            "Chặng 6 — Dựng phim & Âm thanh (Hậu kỳ)",
            "Thiết kế nhịp cắt (Pacing), chuyển cảnh (J-Cut/L-Cut), bản đồ âm thanh đa lớp và rà soát lỗi khó dựng.",
            List.of("editor"),
            false,
            List.of("stage_1_director_vision", "stage_3_screenplay_dialogue", "stage_4_audio_script", "stage_5_storyboard_dop")
    ),
    STAGE_7_DIRECTOR_SIGNOFF(
            6,
            "stage_7_director_signoff",
            "Chặng 7 — Đạo diễn Tổng duyệt (Sign-off)",
            "Kiểm tra tính nhất quán giữa toàn bộ 7 khâu, chấm điểm khả thi sản xuất và chốt điều kiện bấm máy.",
            List.of("director"),
            false,
            List.of(
                    "stage_1_director_vision",
                    "stage_2_world_and_character",
                    "stage_3_screenplay_dialogue",
                    "stage_4_audio_script",
                    "stage_5_storyboard_dop",
                    "stage_6_post_edit_sound"
            )
    );

    private final int index;
    private final String key;
    private final String label;
    private final String description;
    private final List<String> agentIds;
    private final boolean parallel;
    private final List<String> upstreamStageKeys;

    PipelineStage(int index, String key, String label, String description,
                  List<String> agentIds, boolean parallel, List<String> upstreamStageKeys) {
        this.index = index;
        this.key = key;
        this.label = label;
        this.description = description;
        this.agentIds = agentIds;
        this.parallel = parallel;
        this.upstreamStageKeys = upstreamStageKeys;
    }

    public int getIndex() { return index; }
    public String getKey() { return key; }
    public String getLabel() { return label; }
    public String getDescription() { return description; }
    public List<String> getAgentIds() { return agentIds; }
    public boolean isParallel() { return parallel; }
    public List<String> getUpstreamStageKeys() { return upstreamStageKeys; }

    public static PipelineStage byKey(String key) {
        for (PipelineStage stage : values()) {
            if (stage.key.equals(key)) {
                return stage;
            }
        }
        return null;
    }

    public static PipelineStage byIndex(int idx) {
        for (PipelineStage stage : values()) {
            if (stage.index == idx) {
                return stage;
            }
        }
        return null;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("index", index);
        map.put("key", key);
        map.put("label", label);
        map.put("description", description);
        map.put("agentIds", agentIds);
        map.put("parallel", parallel);
        map.put("upstreamStageKeys", upstreamStageKeys);
        return map;
    }
}
