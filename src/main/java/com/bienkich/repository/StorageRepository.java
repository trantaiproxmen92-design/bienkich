package com.bienkich.repository;

import com.bienkich.model.AgentRole;
import com.bienkich.model.LlmConfig;
import com.bienkich.model.MeetingRoom;
import com.bienkich.model.VideoConfig;
import com.bienkich.service.DefaultAgentsFactory;
import com.bienkich.util.JsonCodec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Thread-safe UTF-8 JSON file persistence for agents, LLM settings, and meeting rooms.
 */
public class StorageRepository {

    private final Path dataDir;
    private final Path meetingsDir;
    private final Path mediaDir;
    private final Path agentsFile;
    private final Path configFile;
    private final Path videoConfigFile;

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Map<String, AgentRole> agentsById = new LinkedHashMap<>();
    private final Map<String, MeetingRoom> roomsById = new ConcurrentHashMap<>();
    private LlmConfig llmConfig = new LlmConfig();
    private VideoConfig videoConfig = new VideoConfig();

    public StorageRepository(Path dataDir) {
        this.dataDir = dataDir;
        this.meetingsDir = dataDir.resolve("meetings");
        this.mediaDir = dataDir.resolve("media");
        this.agentsFile = dataDir.resolve("agents.json");
        this.configFile = dataDir.resolve("config.json");
        this.videoConfigFile = dataDir.resolve("video_config.json");
        init();
    }

    private void init() {
        try {
            Files.createDirectories(meetingsDir);
            Files.createDirectories(mediaDir);
            loadOrSeedAgents();
            loadOrSeedConfig();
            loadOrSeedVideoConfig();
            loadOrSeedRooms();
        } catch (IOException e) {
            throw new RuntimeException("Failed to initialize storage repository at " + dataDir, e);
        }
    }

    private void loadOrSeedAgents() throws IOException {
        if (Files.exists(agentsFile)) {
            String raw = Files.readString(agentsFile, StandardCharsets.UTF_8);
            List<Object> list = JsonCodec.parseArray(raw);
            agentsById.clear();
            for (Object item : list) {
                AgentRole role = AgentRole.fromMap(JsonCodec.asMap(item));
                if (!role.getId().isBlank()) {
                    agentsById.put(role.getId(), role);
                }
            }
            if (agentsById.size() == 7) {
                return;
            }
        }
        List<AgentRole> defaults = DefaultAgentsFactory.createDefaultAgents();
        agentsById.clear();
        for (AgentRole role : defaults) {
            agentsById.put(role.getId(), role);
        }
        persistAgentsUnlocked();
    }

    private void loadOrSeedConfig() throws IOException {
        if (Files.exists(configFile)) {
            String raw = Files.readString(configFile, StandardCharsets.UTF_8);
            this.llmConfig = LlmConfig.fromMap(JsonCodec.parseObject(raw));
        } else {
            this.llmConfig = new LlmConfig();
            persistConfigUnlocked();
        }
    }

    private void loadOrSeedVideoConfig() throws IOException {
        if (Files.exists(videoConfigFile)) {
            String raw = Files.readString(videoConfigFile, StandardCharsets.UTF_8);
            this.videoConfig = VideoConfig.fromMap(JsonCodec.parseObject(raw));
        } else {
            this.videoConfig = new VideoConfig();
            persistVideoConfigUnlocked();
        }
    }

    private void loadOrSeedRooms() throws IOException {
        roomsById.clear();
        try (var stream = Files.list(meetingsDir)) {
            stream.filter(p -> p.getFileName().toString().endsWith(".json")).forEach(path -> {
                try {
                    String raw = Files.readString(path, StandardCharsets.UTF_8);
                    MeetingRoom room = MeetingRoom.fromMap(JsonCodec.parseObject(raw));
                    if (!room.getId().isBlank()) {
                        // Reset any previously running room or One-Click job to PAUSED on clean boot
                        if ("RUNNING".equals(room.getStatus())) {
                            room.setStatus("PAUSED");
                        }
                        if (room.getOneClickState().isActive()) {
                            room.getOneClickState().setActive(false);
                        }
                        roomsById.put(room.getId(), room);
                    }
                } catch (Exception ex) {
                    System.err.println("[Storage] Could not load meeting file " + path + ": " + ex.getMessage());
                }
            });
        }
        if (roomsById.isEmpty()) {
            MeetingRoom sample = DefaultAgentsFactory.createSampleVanConNongRoom(getAllAgents());
            saveRoom(sample);
        }
    }

    public List<AgentRole> getAllAgents() {
        lock.readLock().lock();
        try {
            List<AgentRole> list = new ArrayList<>();
            for (AgentRole role : agentsById.values()) {
                list.add(role.copy());
            }
            list.sort(Comparator.comparingInt(AgentRole::getOrder));
            return list;
        } finally {
            lock.readLock().unlock();
        }
    }

    public AgentRole getAgent(String id) {
        lock.readLock().lock();
        try {
            AgentRole role = agentsById.get(id);
            return role == null ? null : role.copy();
        } finally {
            lock.readLock().unlock();
        }
    }

    public AgentRole updateAgent(String id, Map<String, Object> patch) {
        lock.writeLock().lock();
        try {
            AgentRole existing = agentsById.get(id);
            if (existing == null) {
                return null;
            }
            if (patch.containsKey("name")) {
                String val = JsonCodec.asString(patch.get("name"), existing.getName()).trim();
                if (!val.isBlank()) existing.setName(val);
            }
            if (patch.containsKey("summary")) {
                existing.setSummary(JsonCodec.asString(patch.get("summary"), existing.getSummary()));
            }
            if (patch.containsKey("systemPrompt")) {
                String prompt = JsonCodec.asString(patch.get("systemPrompt"), existing.getSystemPrompt());
                if (!prompt.isBlank()) existing.setSystemPrompt(prompt);
            }
            if (patch.containsKey("customModel")) {
                existing.setCustomModel(JsonCodec.asString(patch.get("customModel"), "").trim());
            }
            if (patch.containsKey("owns")) {
                List<String> owns = JsonCodec.asStringList(patch.get("owns"));
                if (!owns.isEmpty()) existing.setOwns(owns);
            }
            if (patch.containsKey("boundaries")) {
                List<String> boundaries = JsonCodec.asStringList(patch.get("boundaries"));
                if (!boundaries.isEmpty()) existing.setBoundaries(boundaries);
            }
            persistAgentsUnlocked();
            return existing.copy();
        } catch (IOException e) {
            throw new RuntimeException("Failed to persist agent update", e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public List<AgentRole> resetDefaultAgents() {
        lock.writeLock().lock();
        try {
            List<AgentRole> defaults = DefaultAgentsFactory.createDefaultAgents();
            agentsById.clear();
            for (AgentRole role : defaults) {
                agentsById.put(role.getId(), role);
            }
            persistAgentsUnlocked();
            return getAllAgents();
        } catch (IOException e) {
            throw new RuntimeException("Failed to reset default agents", e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public LlmConfig getLlmConfig() {
        lock.readLock().lock();
        try {
            return LlmConfig.fromMap(llmConfig.toMap(false));
        } finally {
            lock.readLock().unlock();
        }
    }

    public LlmConfig updateLlmConfig(Map<String, Object> patch) {
        lock.writeLock().lock();
        try {
            if (patch.containsKey("provider")) {
                String p = JsonCodec.asString(patch.get("provider"), "DEMO").trim().toUpperCase();
                if (p.equals("DEMO") || p.equals("GEMINI") || p.equals("OPENAI_COMPATIBLE")) {
                    llmConfig.setProvider(p);
                }
            }
            if (patch.containsKey("apiKey")) {
                String k = JsonCodec.asString(patch.get("apiKey"), "");
                // Allow preserving existing key if frontend sends special sentinel or empty when not changed
                if (!"__KEEP__".equals(k)) {
                    llmConfig.setApiKey(k.trim());
                }
            }
            if (patch.containsKey("baseUrl")) {
                llmConfig.setBaseUrl(JsonCodec.asString(patch.get("baseUrl"), "").trim());
            }
            if (patch.containsKey("model")) {
                llmConfig.setModel(JsonCodec.asString(patch.get("model"), "").trim());
            }
            if (patch.containsKey("imageModel")) {
                llmConfig.setImageModel(JsonCodec.asString(patch.get("imageModel"), "").trim());
            }
            if (patch.containsKey("videoModel")) {
                llmConfig.setVideoModel(JsonCodec.asString(patch.get("videoModel"), "").trim());
            }
            if (patch.containsKey("temperature")) {
                double t = JsonCodec.asDouble(patch.get("temperature"), llmConfig.getTemperature());
                llmConfig.setTemperature(Math.max(0.0, Math.min(2.0, t)));
            }
            if (patch.containsKey("maxTokens")) {
                int mt = JsonCodec.asInt(patch.get("maxTokens"), llmConfig.getMaxTokens());
                llmConfig.setMaxTokens(Math.max(256, Math.min(32768, mt)));
            }
            if (patch.containsKey("minRequestIntervalMs")) {
                int pace = JsonCodec.asInt(patch.get("minRequestIntervalMs"), llmConfig.getMinRequestIntervalMs());
                llmConfig.setMinRequestIntervalMs(Math.max(0, Math.min(15000, pace)));
            }
            persistConfigUnlocked();
            return LlmConfig.fromMap(llmConfig.toMap(false));
        } catch (IOException e) {
            throw new RuntimeException("Failed to persist LLM config", e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public VideoConfig getVideoConfig() {
        lock.readLock().lock();
        try {
            return VideoConfig.fromMap(videoConfig.toMap(false));
        } finally {
            lock.readLock().unlock();
        }
    }

    public VideoConfig updateVideoConfig(Map<String, Object> patch) {
        lock.writeLock().lock();
        try {
            if (patch.containsKey("provider")) {
                String p = JsonCodec.asString(patch.get("provider"), "GOOGLE_FLOW").trim().toUpperCase();
                if (p.equals("GOOGLE_FLOW") || p.equals("MUSE_COOKIE")) {
                    videoConfig.setProvider(p);
                }
            }
            if (patch.containsKey("flowProjectUrl")) {
                String u = JsonCodec.asString(patch.get("flowProjectUrl"), VideoConfig.DEFAULT_FLOW_PROJECT_URL).trim();
                videoConfig.setFlowProjectUrl(u.isBlank() ? VideoConfig.DEFAULT_FLOW_PROJECT_URL : u);
            }
            if (patch.containsKey("flowVideoModel")) {
                videoConfig.setFlowVideoModel(JsonCodec.asString(patch.get("flowVideoModel"), VideoConfig.VIDEO_MODEL_VEO_3_1_LITE_LP));
            }
            if (patch.containsKey("museCookie")) {
                String c = JsonCodec.asString(patch.get("museCookie"), "");
                if (!"__KEEP__".equals(c)) {
                    videoConfig.setMuseCookie(c.trim());
                }
            }
            if (patch.containsKey("museEndpointUrl")) {
                videoConfig.setMuseEndpointUrl(JsonCodec.asString(patch.get("museEndpointUrl"), "").trim());
            }
            if (patch.containsKey("promptFieldName")) {
                String pf = JsonCodec.asString(patch.get("promptFieldName"), "prompt").trim();
                if (!pf.isBlank()) videoConfig.setPromptFieldName(pf);
            }
            if (patch.containsKey("museWebUrl")) {
                videoConfig.setMuseWebUrl(JsonCodec.asString(patch.get("museWebUrl"), "https://muse.ai").trim());
            }
            if (patch.containsKey("aspectRatio")) {
                videoConfig.setAspectRatio(JsonCodec.asString(patch.get("aspectRatio"), "16:9").trim());
            }
            if (patch.containsKey("defaultDurationSec")) {
                int d = JsonCodec.asInt(patch.get("defaultDurationSec"), 8);
                videoConfig.setDefaultDurationSec(Math.max(3, Math.min(15, d)));
            }
            persistVideoConfigUnlocked();
            return VideoConfig.fromMap(videoConfig.toMap(false));
        } catch (IOException e) {
            throw new RuntimeException("Failed to persist video config", e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public Path resolveMediaFile(String roomId, String fileName) {
        Path roomMediaDir = mediaDir.resolve(sanitizeFilename(roomId)).normalize();
        Path target = roomMediaDir.resolve(sanitizeFilename(fileName)).normalize();
        if (!target.startsWith(roomMediaDir) || !Files.isRegularFile(target)) {
            return null;
        }
        return target;
    }

    public Path getRoomMediaDir(String roomId) {
        Path dir = mediaDir.resolve(sanitizeFilename(roomId));
        try {
            Files.createDirectories(dir);
        } catch (IOException ignored) {
        }
        return dir;
    }

    private void persistVideoConfigUnlocked() throws IOException {
        atomicWrite(videoConfigFile, JsonCodec.stringifyPretty(videoConfig.toMap(false)));
    }

    public List<MeetingRoom> listRooms() {
        List<MeetingRoom> list = new ArrayList<>(roomsById.values());
        list.sort((a, b) -> {
            String ua = a.getUpdatedAt() == null ? "" : a.getUpdatedAt();
            String ub = b.getUpdatedAt() == null ? "" : b.getUpdatedAt();
            return ub.compareTo(ua);
        });
        return list;
    }

    public MeetingRoom getRoom(String id) {
        return roomsById.get(id);
    }

    public void saveRoom(MeetingRoom room) {
        lock.writeLock().lock();
        try {
            roomsById.put(room.getId(), room);
            Path file = meetingsDir.resolve(sanitizeFilename(room.getId()) + ".json");
            atomicWrite(file, JsonCodec.stringifyPretty(room.toMap()));
        } catch (IOException e) {
            throw new RuntimeException("Failed to save meeting room " + room.getId(), e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public boolean deleteRoom(String id) {
        lock.writeLock().lock();
        try {
            MeetingRoom removed = roomsById.remove(id);
            if (removed == null) {
                return false;
            }
            Path file = meetingsDir.resolve(sanitizeFilename(id) + ".json");
            Files.deleteIfExists(file);
            deleteRoomMediaUnlocked(id);
            return true;
        } catch (IOException e) {
            throw new RuntimeException("Failed to delete meeting room " + id, e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public Path saveMediaFile(String roomId, String fileName, byte[] data) {
        try {
            Path roomMediaDir = mediaDir.resolve(sanitizeFilename(roomId));
            Files.createDirectories(roomMediaDir);
            Path target = roomMediaDir.resolve(sanitizeFilename(fileName));
            Files.write(target, data);
            return target;
        } catch (IOException e) {
            throw new RuntimeException("Failed to save media file " + fileName, e);
        }
    }

    public byte[] readMediaFile(String roomId, String fileName) {
        try {
            Path roomMediaDir = mediaDir.resolve(sanitizeFilename(roomId)).normalize();
            Path target = roomMediaDir.resolve(sanitizeFilename(fileName)).normalize();
            if (!target.startsWith(roomMediaDir) || !Files.isRegularFile(target)) {
                return null;
            }
            return Files.readAllBytes(target);
        } catch (IOException e) {
            return null;
        }
    }

    private void deleteRoomMediaUnlocked(String roomId) {
        Path roomMediaDir = mediaDir.resolve(sanitizeFilename(roomId));
        if (!Files.isDirectory(roomMediaDir)) return;
        try (var stream = Files.walk(roomMediaDir)) {
            stream.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (IOException ignored) {}
            });
        } catch (IOException ignored) {
        }
    }

    private void persistAgentsUnlocked() throws IOException {
        List<Map<String, Object>> serialized = new ArrayList<>();
        List<AgentRole> sorted = new ArrayList<>(agentsById.values());
        sorted.sort(Comparator.comparingInt(AgentRole::getOrder));
        for (AgentRole role : sorted) {
            serialized.add(role.toMap());
        }
        atomicWrite(agentsFile, JsonCodec.stringifyPretty(serialized));
    }

    private void persistConfigUnlocked() throws IOException {
        atomicWrite(configFile, JsonCodec.stringifyPretty(llmConfig.toMap(false)));
    }

    private static void atomicWrite(Path target, String content) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String sanitizeFilename(String id) {
        return id.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
