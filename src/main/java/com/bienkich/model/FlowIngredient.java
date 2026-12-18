package com.bienkich.model;

import com.bienkich.util.JsonCodec;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Represents a reusable Google Flow "Ingredient" (Character, Location/Set, or Hero Prop)
 * used to maintain visual consistency across all generated video shots.
 */
public class FlowIngredient {
    private String id;
    private String category;    // CHARACTER, LOCATION, HERO_PROP
    private String name;
    private String descriptionVi;
    private String promptEn;
    private String refImageUrl; // Optional uploaded reference image (.png/.jpg)

    public FlowIngredient() {
    }

    public FlowIngredient(String id, String category, String name, String descriptionVi, String promptEn) {
        this.id = id;
        this.category = category;
        this.name = name;
        this.descriptionVi = descriptionVi;
        this.promptEn = promptEn;
        this.refImageUrl = "";
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", safe(id));
        map.put("category", safe(category));
        map.put("name", safe(name));
        map.put("descriptionVi", safe(descriptionVi));
        map.put("promptEn", safe(promptEn));
        map.put("refImageUrl", safe(refImageUrl));
        return map;
    }

    public static FlowIngredient fromMap(Map<String, Object> map) {
        FlowIngredient ing = new FlowIngredient();
        ing.id = JsonCodec.asString(map.get("id"), "");
        ing.category = JsonCodec.asString(map.get("category"), "HERO_PROP");
        ing.name = JsonCodec.asString(map.get("name"), "");
        ing.descriptionVi = JsonCodec.asString(map.get("descriptionVi"), "");
        ing.promptEn = JsonCodec.asString(map.get("promptEn"), "");
        ing.refImageUrl = JsonCodec.asString(map.get("refImageUrl"), "");
        return ing;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescriptionVi() { return descriptionVi; }
    public void setDescriptionVi(String descriptionVi) { this.descriptionVi = descriptionVi; }

    public String getPromptEn() { return promptEn; }
    public void setPromptEn(String promptEn) { this.promptEn = promptEn; }

    public String getRefImageUrl() { return refImageUrl; }
    public void setRefImageUrl(String refImageUrl) { this.refImageUrl = refImageUrl; }
}
