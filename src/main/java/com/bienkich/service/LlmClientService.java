package com.bienkich.service;

import com.bienkich.model.LlmConfig;
import com.bienkich.util.JsonCodec;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Pure Java 17 HttpClient integration for Google Gemini API and OpenAI-compatible APIs.
 * Supports:
 * - Real token-by-token SSE streaming (Gemini :streamGenerateContent?alt=sse & OpenAI stream:true)
 * - Exponential backoff retry on transient HTTP 429 / 5xx errors
 * - Real & estimated token usage telemetry
 * - Real AI Image Generation (Gemini Imagen / Gemini Native Image & OpenAI Images API)
 */
public class LlmClientService {

    public record LlmResult(String text, String providerLabel, long durationMs, int inputTokens, int outputTokens) {
    }

    public record ImageResult(byte[] bytes, String extension, String sourceLabel) {
    }

    public record VideoResult(byte[] bytes, String extension, String sourceLabel, String modelUsed) {
    }

    private static final class RetryableHttpException extends RuntimeException {
        final int statusCode;

        RetryableHttpException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }
    }

    @FunctionalInterface
    public interface RetryNoticeListener {
        void onRetryWait(int attempt, int waitSeconds, String reason);
    }

    private volatile HttpClient httpClient;
    private final Object pacingLock = new Object();
    private long lastRemoteRequestAtMs = 0L;

    public LlmClientService() {
    }

    private HttpClient client() {
        HttpClient c = httpClient;
        if (c == null) {
            synchronized (this) {
                c = httpClient;
                if (c == null) {
                    c = HttpClient.newBuilder()
                            .connectTimeout(Duration.ofSeconds(25))
                            .followRedirects(HttpClient.Redirect.NORMAL)
                            .build();
                    httpClient = c;
                }
            }
        }
        return c;
    }

    public static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) return 0;
        // Vietnamese + Markdown averages ~3.4 characters per token
        return Math.max(1, (int) Math.ceil(text.length() / 3.4));
    }

    public LlmResult generate(LlmConfig config, String overrideModel, String systemPrompt, String userPrompt) throws Exception {
        return generateStream(config, overrideModel, systemPrompt, userPrompt, null, new AtomicBoolean(false));
    }

    public LlmResult generateStream(LlmConfig config,
                                    String overrideModel,
                                    String systemPrompt,
                                    String userPrompt,
                                    Consumer<String> onChunk,
                                    AtomicBoolean cancelToken) throws Exception {
        return generateStream(config, overrideModel, systemPrompt, userPrompt, onChunk, null, cancelToken);
    }

    public LlmResult generateStream(LlmConfig config,
                                    String overrideModel,
                                    String systemPrompt,
                                    String userPrompt,
                                    Consumer<String> onChunk,
                                    RetryNoticeListener retryListener,
                                    AtomicBoolean cancelToken) throws Exception {
        String provider = config.getProvider() == null ? "DEMO" : config.getProvider().toUpperCase();
        String model = (overrideModel != null && !overrideModel.isBlank())
                ? overrideModel.trim()
                : (config.getModel() == null || config.getModel().isBlank() ? defaultModelFor(provider) : config.getModel().trim());

        long[] backoffsMs = {5000L, 12000L, 25000L};
        Exception lastErr = null;
        for (int attempt = 0; attempt <= backoffsMs.length; attempt++) {
            if (cancelToken != null && cancelToken.get()) {
                throw new InterruptedException("Đã dừng cuộc họp theo yêu cầu Chủ tọa.");
            }
            enforceFreeTierPacing(config.getMinRequestIntervalMs(), cancelToken);
            try {
                long start = System.currentTimeMillis();
                return switch (provider) {
                    case "GEMINI" -> streamGemini(config, model, systemPrompt, userPrompt, onChunk, cancelToken, start);
                    case "OPENAI_COMPATIBLE" -> streamOpenAiCompatible(config, model, systemPrompt, userPrompt, onChunk, cancelToken, start);
                    default -> throw new IllegalStateException("LlmClientService called with non-remote provider: " + provider);
                };
            } catch (RetryableHttpException | IOException ex) {
                lastErr = ex;
                if (attempt < backoffsMs.length) {
                    long waitMs = backoffsMs[attempt];
                    if (retryListener != null) {
                        retryListener.onRetryWait(attempt + 1, (int) Math.ceil(waitMs / 1000.0), ex.getMessage());
                    }
                    sleepQuiet(waitMs, cancelToken);
                } else {
                    throw ex;
                }
            }
        }
        throw lastErr != null ? lastErr : new RuntimeException("Gọi LLM thất bại.");
    }

    private void enforceFreeTierPacing(int minIntervalMs, AtomicBoolean cancelToken) {
        if (minIntervalMs <= 0) return;
        long waitNeeded;
        synchronized (pacingLock) {
            long now = System.currentTimeMillis();
            long elapsed = now - lastRemoteRequestAtMs;
            waitNeeded = (lastRemoteRequestAtMs > 0 && elapsed < minIntervalMs) ? (minIntervalMs - elapsed) : 0L;
            lastRemoteRequestAtMs = now + waitNeeded;
        }
        if (waitNeeded > 0) {
            sleepQuiet(waitNeeded, cancelToken);
        }
    }

    public ImageResult generateImage(LlmConfig config, String promptEn) throws Exception {
        String provider = config.getProvider() == null ? "DEMO" : config.getProvider().toUpperCase();
        if ("GEMINI".equals(provider)) {
            return generateGeminiImage(config, promptEn);
        }
        if ("OPENAI_COMPATIBLE".equals(provider)) {
            return generateOpenAiImage(config, promptEn);
        }
        throw new IllegalStateException("Provider hiện tại là DEMO, không gọi API ảnh từ xa.");
    }

    /**
     * Calls Google AI Studio official Veo Video API (:predictLongRunning + operation polling)
     * using the same single Gemini API Key (x-goog-api-key header).
     * Automatically attaches startImageBytes when provided for Image-to-Video character consistency.
     */
    public VideoResult generateVeoVideo(LlmConfig config,
                                        String promptEn,
                                        byte[] startImageBytes,
                                        String startImageMime,
                                        int durationSec,
                                        AtomicBoolean cancelToken) throws Exception {
        if (config == null || !"GEMINI".equalsIgnoreCase(config.getProvider())) {
            throw new IllegalStateException("Veo Video API yêu cầu chọn nguồn Google AI Studio (Gemini API).");
        }
        if (config.getApiKey() == null || config.getApiKey().isBlank()) {
            throw new IllegalArgumentException("Chưa cấu hình Google AI Studio API Key để gọi Veo Video API.");
        }
        if (cancelToken != null && cancelToken.get()) {
            throw new InterruptedException("Đã dừng tạo video theo yêu cầu Chủ tọa.");
        }

        String apiKey = config.getApiKey().trim();
        String videoModel = (config.getVideoModel() == null || config.getVideoModel().isBlank())
                ? "veo-3.1-generate-preview"
                : config.getVideoModel().trim();
        String encodedModel = URLEncoder.encode(videoModel, StandardCharsets.UTF_8);
        String startEndpoint = "https://generativelanguage.googleapis.com/v1beta/models/"
                + encodedModel + ":predictLongRunning";

        Map<String, Object> instance = new LinkedHashMap<>();
        instance.put("prompt", promptEn);
        if (startImageBytes != null && startImageBytes.length > 0) {
            Map<String, Object> imgMap = new LinkedHashMap<>();
            imgMap.put("bytesBase64Encoded", Base64.getEncoder().encodeToString(startImageBytes));
            imgMap.put("mimeType", (startImageMime == null || startImageMime.isBlank()) ? "image/png" : startImageMime);
            instance.put("image", imgMap);
        }

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("sampleCount", 1);
        params.put("aspectRatio", "16:9");
        int clampedDur = Math.max(4, Math.min(8, durationSec > 0 ? durationSec : 6));
        params.put("durationSeconds", clampedDur);
        if (videoModel.toLowerCase().contains("veo-3")) {
            params.put("resolution", "720p");
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("instances", List.of(instance));
        body.put("parameters", params);

        enforceFreeTierPacing(config.getMinRequestIntervalMs(), cancelToken);

        HttpRequest startReq = HttpRequest.newBuilder()
                .uri(URI.create(startEndpoint))
                .timeout(Duration.ofSeconds(90))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(JsonCodec.stringify(body), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> startRes = client().send(startReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (startRes.statusCode() < 200 || startRes.statusCode() >= 300) {
            throw new RuntimeException("Veo API HTTP " + startRes.statusCode() + ": " + extractApiError(startRes.body()));
        }

        Map<String, Object> op = JsonCodec.parseObject(startRes.body());
        String opName = JsonCodec.asString(op.get("name"), "");
        if (opName.isBlank()) {
            // Check if immediate video returned
            byte[] immediate = extractVeoVideoBytes(op, apiKey);
            if (immediate != null) {
                return new VideoResult(immediate, "mp4", "VEO_API", videoModel);
            }
            throw new RuntimeException("Veo API không trả về mã tiến trình (operation name).");
        }

        // Poll long-running operation up to 5 minutes
        String pollUrl = opName.startsWith("http")
                ? opName
                : ("https://generativelanguage.googleapis.com/v1beta/" + (opName.startsWith("/") ? opName.substring(1) : opName));
        long deadline = System.currentTimeMillis() + 300_000L;
        while (System.currentTimeMillis() < deadline) {
            if (cancelToken != null && cancelToken.get()) {
                throw new InterruptedException("Đã dừng chờ Veo Video theo yêu cầu Chủ tọa.");
            }
            if (JsonCodec.asBoolean(op.get("done"), false)) {
                Map<String, Object> errObj = JsonCodec.asMap(op.get("error"));
                if (!errObj.isEmpty()) {
                    throw new RuntimeException("Veo render lỗi: " + JsonCodec.asString(errObj.get("message"), JsonCodec.stringify(errObj)));
                }
                byte[] bytes = extractVeoVideoBytes(op, apiKey);
                if (bytes != null && bytes.length > 0) {
                    return new VideoResult(bytes, "mp4", "VEO_API", videoModel);
                }
                throw new RuntimeException("Veo báo hoàn tất nhưng không tìm thấy dữ liệu video đầu ra.");
            }
            sleepQuiet(8000L, cancelToken);
            if (cancelToken != null && cancelToken.get()) {
                throw new InterruptedException("Đã dừng chờ Veo Video theo yêu cầu Chủ tọa.");
            }

            HttpRequest pollReq = HttpRequest.newBuilder()
                    .uri(URI.create(pollUrl))
                    .timeout(Duration.ofSeconds(45))
                    .header("x-goog-api-key", apiKey)
                    .GET()
                    .build();
            HttpResponse<String> pollRes = client().send(pollReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (pollRes.statusCode() < 200 || pollRes.statusCode() >= 300) {
                throw new RuntimeException("Lỗi kiểm tra tiến trình Veo HTTP " + pollRes.statusCode() + ": " + extractApiError(pollRes.body()));
            }
            op = JsonCodec.parseObject(pollRes.body());
        }
        throw new RuntimeException("Hết thời gian chờ Veo tạo video (quá 5 phút).");
    }

    private byte[] extractVeoVideoBytes(Map<String, Object> op, String apiKey) throws Exception {
        Map<String, Object> response = JsonCodec.asMap(op.get("response"));
        if (response.isEmpty()) response = op;

        // Pattern 1: response.generateVideoResponse.generatedSamples[0].video.{uri|bytesBase64Encoded}
        Map<String, Object> gvr = JsonCodec.asMap(response.get("generateVideoResponse"));
        List<Object> samples = JsonCodec.asList(gvr.get("generatedSamples"));
        if (samples.isEmpty()) samples = JsonCodec.asList(response.get("generatedVideos"));
        if (samples.isEmpty()) samples = JsonCodec.asList(response.get("predictions"));

        for (Object item : samples) {
            Map<String, Object> m = JsonCodec.asMap(item);
            Map<String, Object> vid = JsonCodec.asMap(m.get("video"));
            if (vid.isEmpty()) vid = m;

            String b64 = JsonCodec.asString(vid.get("bytesBase64Encoded"),
                    JsonCodec.asString(vid.get("videoBytes"), ""));
            if (!b64.isBlank()) {
                return Base64.getDecoder().decode(b64);
            }
            String uri = JsonCodec.asString(vid.get("uri"),
                    JsonCodec.asString(vid.get("downloadUri"), JsonCodec.asString(vid.get("url"), "")));
            if (uri.startsWith("http")) {
                return downloadGoogleMedia(uri, apiKey);
            }
        }
        return null;
    }

    private byte[] downloadGoogleMedia(String url, String apiKey) throws Exception {
        HttpRequest reqWithKey = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(120))
                .header("x-goog-api-key", apiKey)
                .GET()
                .build();
        HttpResponse<byte[]> res = client().send(reqWithKey, HttpResponse.BodyHandlers.ofByteArray());
        if (res.statusCode() == 401 || res.statusCode() == 403 || res.statusCode() == 400) {
            // Signed CDN URL may reject extra x-goog-api-key header
            HttpRequest plainReq = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(120))
                    .GET()
                    .build();
            res = client().send(plainReq, HttpResponse.BodyHandlers.ofByteArray());
        }
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            throw new RuntimeException("Không thể tải file video từ Veo (HTTP " + res.statusCode() + ").");
        }
        return res.body();
    }

    public Map<String, Object> testConnection(LlmConfig config) {
        Map<String, Object> result = new LinkedHashMap<>();
        String provider = config.getProvider() == null ? "DEMO" : config.getProvider().toUpperCase();
        result.put("provider", provider);
        if ("DEMO".equals(provider)) {
            result.put("ok", true);
            result.put("message", "Chế độ Demo Simulator nội bộ sẵn sàng — hỗ trợ streaming mô phỏng & Storyboard SVG không cần API Key.");
            result.put("latencyMs", 1);
            return result;
        }

        long start = System.currentTimeMillis();
        try {
            LlmResult res = generate(
                    config,
                    null,
                    "Bạn là trợ lý kiểm tra kết nối API. Trả lời cực ngắn bằng tiếng Việt.",
                    "Hãy xác nhận kết nối thành công trong 1 câu ngắn."
            );
            result.put("ok", true);
            result.put("message", "Kết nối thành công! Phản hồi: " + truncate(res.text(), 160));
            result.put("providerLabel", res.providerLabel());
            result.put("latencyMs", System.currentTimeMillis() - start);
            result.put("tokens", res.inputTokens() + res.outputTokens());
        } catch (Exception e) {
            result.put("ok", false);
            result.put("message", "Kết nối thất bại: " + e.getMessage());
            result.put("latencyMs", System.currentTimeMillis() - start);
        }
        return result;
    }

    private LlmResult streamGemini(LlmConfig config, String model, String systemPrompt, String userPrompt,
                                   Consumer<String> onChunk, AtomicBoolean cancelToken, long startMs) throws Exception {
        if (config.getApiKey() == null || config.getApiKey().isBlank()) {
            throw new IllegalArgumentException("Chưa cấu hình Gemini API Key trong mục Cài đặt AI.");
        }
        String encodedModel = URLEncoder.encode(model, StandardCharsets.UTF_8);
        String encodedKey = URLEncoder.encode(config.getApiKey().trim(), StandardCharsets.UTF_8);
        String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/"
                + encodedModel + ":streamGenerateContent?alt=sse&key=" + encodedKey;

        Map<String, Object> body = new LinkedHashMap<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            body.put("system_instruction", Map.of("parts", List.of(Map.of("text", systemPrompt))));
        }
        body.put("contents", List.of(Map.of(
                "role", "user",
                "parts", List.of(Map.of("text", userPrompt))
        )));
        Map<String, Object> genCfg = new LinkedHashMap<>();
        genCfg.put("temperature", config.getTemperature());
        genCfg.put("maxOutputTokens", config.getMaxTokens());
        body.put("generationConfig", genCfg);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(180))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(JsonCodec.stringify(body), StandardCharsets.UTF_8))
                .build();

        HttpResponse<InputStream> response = client().send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String errBody;
            try (InputStream is = response.body()) {
                errBody = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
            String errMsg = "Gemini HTTP " + response.statusCode() + ": " + extractApiError(errBody);
            if (isRetryableStatus(response.statusCode())) {
                throw new RetryableHttpException(response.statusCode(), errMsg);
            }
            throw new RuntimeException(errMsg);
        }

        StringBuilder fullText = new StringBuilder();
        int promptTokens = 0;
        int outputTokens = 0;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (cancelToken != null && cancelToken.get()) {
                    break;
                }
                if (!line.startsWith("data:")) continue;
                String jsonStr = line.substring(5).trim();
                if (jsonStr.isEmpty() || "[DONE]".equals(jsonStr)) continue;
                try {
                    Map<String, Object> chunk = JsonCodec.parseObject(jsonStr);
                    Map<String, Object> usage = JsonCodec.asMap(chunk.get("usageMetadata"));
                    if (!usage.isEmpty()) {
                        int pt = JsonCodec.asInt(usage.get("promptTokenCount"), 0);
                        int ot = JsonCodec.asInt(usage.get("candidatesTokenCount"), 0);
                        if (pt > 0) promptTokens = pt;
                        if (ot > 0) outputTokens = ot;
                    }
                    List<Object> candidates = JsonCodec.asList(chunk.get("candidates"));
                    if (!candidates.isEmpty()) {
                        Map<String, Object> content = JsonCodec.asMap(JsonCodec.asMap(candidates.get(0)).get("content"));
                        List<Object> parts = JsonCodec.asList(content.get("parts"));
                        for (Object partObj : parts) {
                            String delta = JsonCodec.asString(JsonCodec.asMap(partObj).get("text"), "");
                            if (!delta.isEmpty()) {
                                fullText.append(delta);
                                if (onChunk != null) onChunk.accept(delta);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }

        String resultText = fullText.toString().trim();
        if (resultText.isEmpty() && (cancelToken == null || !cancelToken.get())) {
            throw new RuntimeException("Gemini stream trả về nội dung rỗng.");
        }
        if (promptTokens <= 0) promptTokens = estimateTokens(systemPrompt) + estimateTokens(userPrompt);
        if (outputTokens <= 0) outputTokens = estimateTokens(resultText);
        return new LlmResult(resultText, "Gemini (" + model + ")", System.currentTimeMillis() - startMs, promptTokens, outputTokens);
    }

    private LlmResult streamOpenAiCompatible(LlmConfig config, String model, String systemPrompt, String userPrompt,
                                             Consumer<String> onChunk, AtomicBoolean cancelToken, long startMs) throws Exception {
        String baseUrl = normalizeBaseUrl(config.getBaseUrl());
        String endpoint = baseUrl.endsWith("/chat/completions") ? baseUrl : baseUrl + "/chat/completions";

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("temperature", config.getTemperature());
        body.put("max_tokens", config.getMaxTokens());
        body.put("stream", true);
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt == null ? "" : systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));

        HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(180))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(JsonCodec.stringify(body), StandardCharsets.UTF_8));

        if (config.getApiKey() != null && !config.getApiKey().isBlank()) {
            reqBuilder.header("Authorization", "Bearer " + config.getApiKey().trim());
        }

        HttpResponse<InputStream> response = client().send(reqBuilder.build(), HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String errBody;
            try (InputStream is = response.body()) {
                errBody = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
            String errMsg = "API HTTP " + response.statusCode() + ": " + extractApiError(errBody);
            if (isRetryableStatus(response.statusCode())) {
                throw new RetryableHttpException(response.statusCode(), errMsg);
            }
            throw new RuntimeException(errMsg);
        }

        StringBuilder fullText = new StringBuilder();
        int promptTokens = 0;
        int outputTokens = 0;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (cancelToken != null && cancelToken.get()) {
                    break;
                }
                if (!line.startsWith("data:")) continue;
                String jsonStr = line.substring(5).trim();
                if (jsonStr.isEmpty() || "[DONE]".equals(jsonStr)) continue;
                try {
                    Map<String, Object> chunk = JsonCodec.parseObject(jsonStr);
                    Map<String, Object> usage = JsonCodec.asMap(chunk.get("usage"));
                    if (!usage.isEmpty()) {
                        int pt = JsonCodec.asInt(usage.get("prompt_tokens"), 0);
                        int ot = JsonCodec.asInt(usage.get("completion_tokens"), 0);
                        if (pt > 0) promptTokens = pt;
                        if (ot > 0) outputTokens = ot;
                    }
                    List<Object> choices = JsonCodec.asList(chunk.get("choices"));
                    if (!choices.isEmpty()) {
                        Map<String, Object> c0 = JsonCodec.asMap(choices.get(0));
                        Map<String, Object> deltaObj = JsonCodec.asMap(c0.get("delta"));
                        String delta = JsonCodec.asString(deltaObj.get("content"), "");
                        if (delta.isEmpty()) {
                            Map<String, Object> msgObj = JsonCodec.asMap(c0.get("message"));
                            delta = JsonCodec.asString(msgObj.get("content"), "");
                        }
                        if (!delta.isEmpty()) {
                            fullText.append(delta);
                            if (onChunk != null) onChunk.accept(delta);
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }

        String resultText = fullText.toString().trim();
        if (resultText.isEmpty() && (cancelToken == null || !cancelToken.get())) {
            throw new RuntimeException("API stream trả về nội dung rỗng.");
        }
        if (promptTokens <= 0) promptTokens = estimateTokens(systemPrompt) + estimateTokens(userPrompt);
        if (outputTokens <= 0) outputTokens = estimateTokens(resultText);
        return new LlmResult(resultText, "OpenAI API (" + model + ")", System.currentTimeMillis() - startMs, promptTokens, outputTokens);
    }

    private ImageResult generateGeminiImage(LlmConfig config, String promptEn) throws Exception {
        if (config.getApiKey() == null || config.getApiKey().isBlank()) {
            throw new IllegalArgumentException("Chưa cấu hình Google AI Studio API Key để sinh ảnh.");
        }
        String configuredModel = (config.getImageModel() == null || config.getImageModel().isBlank())
                ? "gemini-3.1-flash-image"
                : config.getImageModel().trim();
        String apiKey = config.getApiKey().trim();

        // Try configured model first; if it returns 404 (alias unavailable on this key), gracefully try known fallbacks
        java.util.List<String> candidates = new java.util.ArrayList<>();
        candidates.add(configuredModel);
        if (!configuredModel.equalsIgnoreCase("gemini-2.5-flash-image")) {
            candidates.add("gemini-2.5-flash-image");
        }
        if (!configuredModel.equalsIgnoreCase("imagen-3.0-generate-002")) {
            candidates.add("imagen-3.0-generate-002");
        }

        Exception lastErr = null;
        for (int i = 0; i < candidates.size(); i++) {
            String imgModel = candidates.get(i);
            enforceFreeTierPacing(config.getMinRequestIntervalMs(), null);
            try {
                if (imgModel.toLowerCase().startsWith("imagen")) {
                    return callImagenPredict(imgModel, apiKey, promptEn);
                }
                return callGeminiNativeImage(imgModel, apiKey, promptEn);
            } catch (Exception ex) {
                lastErr = ex;
                String msg = ex.getMessage() == null ? "" : ex.getMessage();
                // Only fall through to next model alias on 404 NOT_FOUND / unsupported model errors
                if (i < candidates.size() - 1 && (msg.contains("HTTP 404") || msg.toLowerCase().contains("not found") || msg.toLowerCase().contains("not supported"))) {
                    continue;
                }
                throw ex;
            }
        }
        throw lastErr != null ? lastErr : new RuntimeException("Không thể sinh ảnh từ Google AI Studio.");
    }

    private ImageResult callImagenPredict(String imgModel, String apiKey, String promptEn) throws Exception {
        String encodedModel = URLEncoder.encode(imgModel, StandardCharsets.UTF_8);
        String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" + encodedModel + ":predict";
        Map<String, Object> body = Map.of(
                "instances", List.of(Map.of("prompt", promptEn)),
                "parameters", Map.of("sampleCount", 1, "aspectRatio", "16:9")
        );
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(JsonCodec.stringify(body), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> res = client().send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            throw new RuntimeException("Gemini Imagen HTTP " + res.statusCode() + ": " + extractApiError(res.body()));
        }
        Map<String, Object> parsed = JsonCodec.parseObject(res.body());
        List<Object> preds = JsonCodec.asList(parsed.get("predictions"));
        if (preds.isEmpty()) throw new RuntimeException("Imagen không trả về ảnh.");
        String b64 = JsonCodec.asString(JsonCodec.asMap(preds.get(0)).get("bytesBase64Encoded"), "");
        if (b64.isBlank()) throw new RuntimeException("Imagen thiếu dữ liệu bytesBase64Encoded.");
        return new ImageResult(Base64.getDecoder().decode(b64), "png", "GEMINI_IMAGE");
    }

    private ImageResult callGeminiNativeImage(String imgModel, String apiKey, String promptEn) throws Exception {
        String encodedModel = URLEncoder.encode(imgModel, StandardCharsets.UTF_8);
        String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" + encodedModel + ":generateContent";

        Map<String, Object> genCfgWithRatio = new LinkedHashMap<>();
        genCfgWithRatio.put("responseModalities", List.of("TEXT", "IMAGE"));
        genCfgWithRatio.put("imageConfig", Map.of("aspectRatio", "16:9"));

        Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", promptEn)))),
                "generationConfig", genCfgWithRatio
        );
        HttpResponse<String> res = sendGeminiImagePost(endpoint, apiKey, body);
        if (res.statusCode() == 400 && res.body() != null && res.body().toLowerCase().contains("imageconfig")) {
            // Retry without imageConfig for older Gemini image preview models
            Map<String, Object> fallbackBody = Map.of(
                    "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", promptEn + " (16:9 widescreen aspect ratio)")))),
                    "generationConfig", Map.of("responseModalities", List.of("TEXT", "IMAGE"))
            );
            res = sendGeminiImagePost(endpoint, apiKey, fallbackBody);
        }
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            throw new RuntimeException("Gemini Image HTTP " + res.statusCode() + ": " + extractApiError(res.body()));
        }
        Map<String, Object> parsed = JsonCodec.parseObject(res.body());
        List<Object> cands = JsonCodec.asList(parsed.get("candidates"));
        if (!cands.isEmpty()) {
            List<Object> parts = JsonCodec.asList(JsonCodec.asMap(JsonCodec.asMap(cands.get(0)).get("content")).get("parts"));
            for (Object part : parts) {
                Map<String, Object> partMap = JsonCodec.asMap(part);
                Map<String, Object> inlineData = JsonCodec.asMap(partMap.get("inlineData"));
                if (inlineData.isEmpty()) inlineData = JsonCodec.asMap(partMap.get("inline_data"));
                String b64 = JsonCodec.asString(inlineData.get("data"), "");
                if (!b64.isBlank()) {
                    String mime = JsonCodec.asString(inlineData.get("mimeType"),
                            JsonCodec.asString(inlineData.get("mime_type"), "image/png"));
                    String ext = mime.contains("jpeg") || mime.contains("jpg") ? "jpg" : "png";
                    return new ImageResult(Base64.getDecoder().decode(b64), ext, "GEMINI_IMAGE");
                }
            }
        }
        throw new RuntimeException("Gemini Image model (" + imgModel + ") không trả về dữ liệu ảnh.");
    }

    private HttpResponse<String> sendGeminiImagePost(String endpoint, String apiKey, Map<String, Object> body) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(JsonCodec.stringify(body), StandardCharsets.UTF_8))
                .build();
        return client().send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private ImageResult generateOpenAiImage(LlmConfig config, String promptEn) throws Exception {
        String baseUrl = normalizeBaseUrl(config.getBaseUrl());
        String endpoint = baseUrl + "/images/generations";
        String imgModel = (config.getImageModel() == null || config.getImageModel().isBlank())
                ? "dall-e-3"
                : config.getImageModel().trim();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", imgModel);
        body.put("prompt", promptEn);
        body.put("n", 1);
        body.put("size", imgModel.contains("gpt-image") ? "1536x1024" : "1792x1024");
        if (!imgModel.contains("gpt-image")) {
            body.put("response_format", "b64_json");
        }

        HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(JsonCodec.stringify(body), StandardCharsets.UTF_8));
        if (config.getApiKey() != null && !config.getApiKey().isBlank()) {
            reqBuilder.header("Authorization", "Bearer " + config.getApiKey().trim());
        }
        HttpResponse<String> res = client().send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            throw new RuntimeException("Image API HTTP " + res.statusCode() + ": " + extractApiError(res.body()));
        }
        Map<String, Object> parsed = JsonCodec.parseObject(res.body());
        List<Object> data = JsonCodec.asList(parsed.get("data"));
        if (data.isEmpty()) throw new RuntimeException("Image API không trả về ảnh.");
        Map<String, Object> first = JsonCodec.asMap(data.get(0));
        String b64 = JsonCodec.asString(first.get("b64_json"), "");
        if (!b64.isBlank()) {
            return new ImageResult(Base64.getDecoder().decode(b64), "png", "OPENAI_IMAGE");
        }
        String url = JsonCodec.asString(first.get("url"), "");
        if (!url.isBlank()) {
            HttpResponse<byte[]> dl = client().send(HttpRequest.newBuilder().uri(URI.create(url)).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            if (dl.statusCode() >= 200 && dl.statusCode() < 300) {
                return new ImageResult(dl.body(), "png", "OPENAI_IMAGE");
            }
        }
        throw new RuntimeException("Image API không trả về b64_json hoặc url.");
    }

    private static boolean isRetryableStatus(int code) {
        return code == 429 || code == 500 || code == 502 || code == 503 || code == 504;
    }

    private static void sleepQuiet(long ms, AtomicBoolean cancelToken) {
        long deadline = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < deadline && (cancelToken == null || !cancelToken.get())) {
            try {
                Thread.sleep(60);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static String normalizeBaseUrl(String raw) {
        String baseUrl = (raw == null || raw.isBlank()) ? "https://api.openai.com/v1" : raw.trim();
        while (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        return baseUrl;
    }

    private static String defaultModelFor(String provider) {
        return "GEMINI".equals(provider) ? "gemini-2.5-flash" : "gpt-4o-mini";
    }

    private static String extractApiError(String rawBody) {
        try {
            Map<String, Object> parsed = JsonCodec.parseObject(rawBody);
            Map<String, Object> err = JsonCodec.asMap(parsed.get("error"));
            String msg = JsonCodec.asString(err.get("message"), "");
            if (!msg.isBlank()) {
                return msg;
            }
        } catch (Exception ignored) {
        }
        return truncate(rawBody == null ? "" : rawBody, 240);
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max) + "...";
    }
}
