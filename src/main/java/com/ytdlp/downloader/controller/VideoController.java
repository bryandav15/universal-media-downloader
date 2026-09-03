package com.ytdlp.downloader.controller;

import com.ytdlp.downloader.model.DownloadRequest;
import com.ytdlp.downloader.model.ProgressUpdate;
import com.ytdlp.downloader.model.VideoInfoResponse;
import com.ytdlp.downloader.service.YtDlpService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Collections;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/video")
@CrossOrigin(origins = "*")
public class VideoController {

    private static final Logger logger = LoggerFactory.getLogger(VideoController.class);

    @Autowired
    private YtDlpService ytDlpService;

    @PostMapping("/info")
    public ResponseEntity<?> getVideoInfo(@RequestBody Map<String, String> request) {
        String url = request.get("url");
        if (url == null || url.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Collections.singletonMap("error", "Por favor ingresa una URL válida."));
        }
        try {
            logger.info("Extracting video info for: {}", url);
            VideoInfoResponse info = ytDlpService.extractVideoInfo(url.trim());
            return ResponseEntity.ok(info);
        } catch (Exception e) {
            logger.error("Error extracting video info for URL: " + url, e);
            String msg = e.getMessage();
            if (msg == null || msg.trim().isEmpty()) msg = "Error al procesar el enlace.";
            return ResponseEntity.badRequest().body(Collections.singletonMap("error", msg));
        }
    }

    @PostMapping("/download")
    public ResponseEntity<?> startDownload(@RequestBody DownloadRequest request) {
        if (request.getUrl() == null || request.getUrl().trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Collections.singletonMap("error", "La URL es obligatoria."));
        }
        try {
            ProgressUpdate update = ytDlpService.startDownload(request);
            return ResponseEntity.ok(update);
        } catch (Exception e) {
            return ResponseEntity.status(500).body(Collections.singletonMap("error", e.getMessage()));
        }
    }

    @GetMapping(value = "/progress/{taskId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter subscribeProgress(@PathVariable String taskId) {
        return ytDlpService.subscribeProgress(taskId);
    }

    @GetMapping("/progress-poll/{taskId}")
    public ResponseEntity<?> getProgressPoll(@PathVariable String taskId) {
        ProgressUpdate update = ytDlpService.getProgress(taskId);
        if (update == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(update);
    }

    @GetMapping("/file/{taskId}")
    public ResponseEntity<org.springframework.core.io.Resource> getDownloadedFile(@PathVariable String taskId) {
        ProgressUpdate update = ytDlpService.getProgress(taskId);
        if (update == null || update.getFilePath() == null) {
            return ResponseEntity.notFound().build();
        }
        java.io.File file = new java.io.File(update.getFilePath());
        if (!file.exists() || !file.isFile()) {
            return ResponseEntity.notFound().build();
        }

        org.springframework.core.io.FileSystemResource resource = new org.springframework.core.io.FileSystemResource(file);
        String filename = file.getName();

        org.springframework.http.ContentDisposition disposition = org.springframework.http.ContentDisposition.attachment()
                .filename(filename, java.nio.charset.StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(org.springframework.http.HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_OCTET_STREAM_VALUE)
                .contentLength(file.length())
                .body(resource);
    }

    @PostMapping("/open-in-folder")
    public ResponseEntity<?> openInFolder(@RequestBody Map<String, String> request) {
        String taskId = request.get("taskId");
        String path = request.get("path");

        if (taskId != null && !taskId.isEmpty()) {
            ProgressUpdate update = ytDlpService.getProgress(taskId);
            if (update != null && update.getFilePath() != null) {
                path = update.getFilePath();
            }
        }

        if (path == null || path.isEmpty()) {
            return ResponseEntity.badRequest().body(Collections.singletonMap("error", "Ruta no especificada."));
        }

        java.io.File file = new java.io.File(path);
        if (!file.exists()) {
            return ResponseEntity.badRequest().body(Collections.singletonMap("error", "El archivo o carpeta no existe: " + path));
        }

        try {
            if (file.isFile()) {
                new ProcessBuilder("explorer.exe", "/select,", file.getAbsolutePath()).start();
            } else {
                new ProcessBuilder("explorer.exe", file.getAbsolutePath()).start();
            }
            return ResponseEntity.ok(Collections.singletonMap("success", true));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(Collections.singletonMap("error", e.getMessage()));
        }
    }

    @PostMapping("/play-file")
    public ResponseEntity<?> playFile(@RequestBody Map<String, String> request) {
        String taskId = request.get("taskId");
        String path = request.get("path");

        if (taskId != null && !taskId.isEmpty()) {
            ProgressUpdate update = ytDlpService.getProgress(taskId);
            if (update != null && update.getFilePath() != null) {
                path = update.getFilePath();
            }
        }

        if (path == null || path.isEmpty()) {
            return ResponseEntity.badRequest().body(Collections.singletonMap("error", "Ruta no especificada."));
        }

        java.io.File file = new java.io.File(path);
        if (!file.exists()) {
            return ResponseEntity.badRequest().body(Collections.singletonMap("error", "El archivo no existe."));
        }

        try {
            new ProcessBuilder("cmd.exe", "/c", "start", "\"\"", file.getAbsolutePath()).start();
            return ResponseEntity.ok(Collections.singletonMap("success", true));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(Collections.singletonMap("error", e.getMessage()));
        }
    }

    @GetMapping("/recent")
    public ResponseEntity<List<ProgressUpdate>> getRecentDownloads() {
        return ResponseEntity.ok(ytDlpService.getRecentDownloads());
    }
}
