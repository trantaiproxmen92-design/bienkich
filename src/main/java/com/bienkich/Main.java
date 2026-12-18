package com.bienkich;

import com.bienkich.repository.StorageRepository;
import com.bienkich.service.AiStudioBridgeService;
import com.bienkich.service.DemoSimulatorService;
import com.bienkich.service.LlmClientService;
import com.bienkich.service.MeetingOrchestrator;
import com.bienkich.service.OneClickProductionService;
import com.bienkich.service.SseEventBus;
import com.bienkich.service.StoryboardService;
import com.bienkich.service.VideoStudioService;
import com.bienkich.web.ApiController;
import com.bienkich.web.WebServer;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Application entrypoint for AI Film Studio Meeting Room v3
 * (Google AI Studio Web Bridge + Google Flow & Muse Video Studio + FFmpeg Final Cut).
 */
public class Main {

    public static void main(String[] args) throws Exception {
        int port = resolvePort(args);
        Path baseDir = Paths.get("").toAbsolutePath();
        Path dataDir = baseDir.resolve("data");
        Path devStaticRoot = baseDir.resolve("src").resolve("main").resolve("resources").resolve("static");

        StorageRepository storage = new StorageRepository(dataDir);
        LlmClientService llmClient = new LlmClientService();
        DemoSimulatorService demoSimulator = new DemoSimulatorService();
        StoryboardService storyboardService = new StoryboardService(storage, llmClient);
        SseEventBus eventBus = new SseEventBus();
        AiStudioBridgeService aiStudioBridge = new AiStudioBridgeService(storage, storyboardService, eventBus);
        VideoStudioService videoStudio = new VideoStudioService(storage, llmClient, eventBus);
        MeetingOrchestrator orchestrator = new MeetingOrchestrator(storage, llmClient, demoSimulator, storyboardService, eventBus);
        OneClickProductionService oneClickService = new OneClickProductionService(storage, orchestrator, storyboardService, videoStudio, eventBus);
        ApiController apiController = new ApiController(storage, llmClient, storyboardService, aiStudioBridge, videoStudio, orchestrator, oneClickService, eventBus);
        WebServer webServer = new WebServer(port, apiController, devStaticRoot);

        int boundPort = webServer.start();
        String ffmpeg = videoStudio.detectFfmpegExecutable();
        System.out.println("=================================================================");
        System.out.println("  AI FILM STUDIO MEETING ROOM v5 (ONE-CLICK SILENT + VEO + FLOW)");
        System.out.println("  URL      : http://localhost:" + boundPort);
        System.out.println("  Data Dir : " + dataDir);
        System.out.println("  FFmpeg   : " + (ffmpeg != null ? ffmpeg : "Not detected"));
        System.out.println("=================================================================");

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\nShutting down AI Film Studio Meeting Room v5...");
            oneClickService.shutdown();
            orchestrator.shutdown();
            videoStudio.shutdown();
            eventBus.shutdown();
            webServer.stop();
        }));
    }

    private static int resolvePort(String[] args) {
        if (args != null && args.length > 0) {
            try { return Integer.parseInt(args[0].trim()); } catch (NumberFormatException ignored) {}
        }
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.isBlank()) {
            try { return Integer.parseInt(envPort.trim()); } catch (NumberFormatException ignored) {}
        }
        return 8080;
    }
}
