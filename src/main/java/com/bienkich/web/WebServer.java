package com.bienkich.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Embedded Java 17 HTTP Web Server serving static studio assets (classpath + dev folder fallback)
 * and dispatching /api/** requests to ApiController with a thread pool safe for long-lived SSE.
 */
public class WebServer {

    private final int port;
    private final ApiController apiController;
    private final Path devStaticRoot;
    private HttpServer server;
    private ExecutorService httpExecutor;

    public WebServer(int port, ApiController apiController, Path devStaticRoot) {
        this.port = port;
        this.apiController = apiController;
        this.devStaticRoot = devStaticRoot;
    }

    public int start() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 64);
        this.httpExecutor = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "http-worker");
            t.setDaemon(true);
            return t;
        });
        this.server.setExecutor(httpExecutor);

        this.server.createContext("/api", apiController::handle);
        this.server.createContext("/", this::handleStatic);
        this.server.start();
        return this.server.getAddress().getPort();
    }

    public void stop() {
        if (server != null) {
            server.stop(1);
        }
        if (httpExecutor != null) {
            httpExecutor.shutdownNow();
        }
    }

    private void handleStatic(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            sendText(exchange, 405, "Method Not Allowed");
            return;
        }

        String rawPath = exchange.getRequestURI().getPath();
        if (rawPath == null || rawPath.isEmpty() || "/".equals(rawPath)) {
            rawPath = "/index.html";
        }
        if (rawPath.contains("..") || rawPath.contains("\\")) {
            sendText(exchange, 400, "Invalid path");
            return;
        }

        String relPath = rawPath.startsWith("/") ? rawPath.substring(1) : rawPath;
        byte[] content = loadStaticBytes(relPath);
        if (content == null) {
            // SPA fallback for clean browser refresh
            content = loadStaticBytes("index.html");
            if (content == null) {
                sendText(exchange, 404, "Not Found: " + rawPath);
                return;
            }
            relPath = "index.html";
        }

        exchange.getResponseHeaders().set("Content-Type", contentTypeFor(relPath));
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        if ("HEAD".equals(method)) {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
            return;
        }
        exchange.sendResponseHeaders(200, content.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(content);
        }
    }

    private byte[] loadStaticBytes(String relPath) throws IOException {
        // 1. Prefer filesystem dev directory if available so edits reflect instantly
        if (devStaticRoot != null && Files.isDirectory(devStaticRoot)) {
            Path resolved = devStaticRoot.resolve(relPath).normalize();
            if (resolved.startsWith(devStaticRoot.normalize()) && Files.isRegularFile(resolved)) {
                return Files.readAllBytes(resolved);
            }
        }
        // 2. Fallback to classpath /static/<relPath>
        try (InputStream is = WebServer.class.getResourceAsStream("/static/" + relPath)) {
            if (is != null) {
                return is.readAllBytes();
            }
        }
        return null;
    }

    private static void sendText(HttpExchange exchange, int status, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String contentTypeFor(String path) {
        String lower = path.toLowerCase();
        if (lower.endsWith(".html")) return "text/html; charset=utf-8";
        if (lower.endsWith(".css")) return "text/css; charset=utf-8";
        if (lower.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (lower.endsWith(".json")) return "application/json; charset=utf-8";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".ico")) return "image/x-icon";
        return "application/octet-stream";
    }
}
