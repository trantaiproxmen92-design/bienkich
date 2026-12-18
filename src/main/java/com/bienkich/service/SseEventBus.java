package com.bienkich.service;

import com.bienkich.util.JsonCodec;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Thread-safe Server-Sent Events (SSE) broadcaster delivering live meeting updates
 * (agent thinking, message added, stage status changed, errors) per room.
 */
public class SseEventBus {

    public static final class SseClient {
        private final OutputStream out;
        private final Object writeLock = new Object();
        private volatile boolean closed = false;

        public SseClient(OutputStream out) {
            this.out = out;
        }

        public boolean send(String eventName, String jsonPayload) {
            if (closed) {
                return false;
            }
            StringBuilder frame = new StringBuilder();
            frame.append("event: ").append(eventName).append('\n');
            for (String line : jsonPayload.split("\n", -1)) {
                frame.append("data: ").append(line).append('\n');
            }
            frame.append('\n');
            byte[] bytes = frame.toString().getBytes(StandardCharsets.UTF_8);
            synchronized (writeLock) {
                if (closed) {
                    return false;
                }
                try {
                    out.write(bytes);
                    out.flush();
                    return true;
                } catch (IOException e) {
                    close();
                    return false;
                }
            }
        }

        public boolean sendComment(String comment) {
            if (closed) {
                return false;
            }
            byte[] bytes = (": " + comment + "\n\n").getBytes(StandardCharsets.UTF_8);
            synchronized (writeLock) {
                if (closed) {
                    return false;
                }
                try {
                    out.write(bytes);
                    out.flush();
                    return true;
                } catch (IOException e) {
                    close();
                    return false;
                }
            }
        }

        public void close() {
            closed = true;
            try {
                out.close();
            } catch (IOException ignored) {
            }
        }

        public boolean isClosed() {
            return closed;
        }
    }

    private final Map<String, Set<SseClient>> roomClients = new ConcurrentHashMap<>();
    private final ScheduledExecutorService heartbeatExecutor;

    public SseEventBus() {
        this.heartbeatExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "sse-heartbeat");
            t.setDaemon(true);
            return t;
        });
        this.heartbeatExecutor.scheduleAtFixedRate(this::sendHeartbeats, 15, 15, TimeUnit.SECONDS);
    }

    public SseClient subscribe(String roomId, OutputStream out) {
        SseClient client = new SseClient(out);
        roomClients.computeIfAbsent(roomId, k -> new CopyOnWriteArraySet<>()).add(client);
        client.send("connected", JsonCodec.stringify(Map.of("roomId", roomId)));
        return client;
    }

    public void unsubscribe(String roomId, SseClient client) {
        Set<SseClient> set = roomClients.get(roomId);
        if (set != null) {
            set.remove(client);
            if (set.isEmpty()) {
                roomClients.remove(roomId, set);
            }
        }
        client.close();
    }

    public void publish(String roomId, String eventName, Object payload) {
        Set<SseClient> set = roomClients.get(roomId);
        if (set == null || set.isEmpty()) {
            return;
        }
        String json = JsonCodec.stringify(payload);
        for (SseClient client : set) {
            if (!client.send(eventName, json)) {
                set.remove(client);
            }
        }
    }

    private void sendHeartbeats() {
        for (Map.Entry<String, Set<SseClient>> entry : roomClients.entrySet()) {
            Set<SseClient> set = entry.getValue();
            for (SseClient client : set) {
                if (!client.sendComment("ping")) {
                    set.remove(client);
                }
            }
        }
    }

    public void shutdown() {
        heartbeatExecutor.shutdownNow();
        for (Set<SseClient> set : roomClients.values()) {
            for (SseClient client : set) {
                client.close();
            }
        }
        roomClients.clear();
    }
}
