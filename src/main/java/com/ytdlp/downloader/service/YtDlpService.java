package com.ytdlp.downloader.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ytdlp.downloader.model.DownloadRequest;
import com.ytdlp.downloader.model.FormatInfo;
import com.ytdlp.downloader.model.ProgressUpdate;
import com.ytdlp.downloader.model.QuickOption;
import com.ytdlp.downloader.model.VideoInfoResponse;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class YtDlpService {

    @Autowired
    private SystemService systemService;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, ProgressUpdate> taskUpdates = new ConcurrentHashMap<>();
    private final Map<String, List<SseEmitter>> emitters = new ConcurrentHashMap<>();
    private final List<ProgressUpdate> recentDownloads = new CopyOnWriteArrayList<>();
    private String ffmpegPath = null;

    @PostConstruct
    public void init() {
        findFfmpeg();
    }

    private void findFfmpeg() {
        try {
            Process process = new ProcessBuilder("python", "-c", "import imageio_ffmpeg; print(imageio_ffmpeg.get_ffmpeg_exe())").start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line = reader.readLine();
                if (line != null && !line.trim().isEmpty() && new File(line.trim()).exists()) {
                    this.ffmpegPath = line.trim();
                }
            }
        } catch (Exception e) {
            System.err.println("Could not resolve ffmpeg from imageio_ffmpeg: " + e.getMessage());
        }
    }

    public VideoInfoResponse extractVideoInfo(String url) throws Exception {
        if (url == null || url.trim().isEmpty()) {
            throw new IllegalArgumentException("La URL no puede estar vacía.");
        }

        List<String> command = new ArrayList<>();
        command.add("python");
        command.add("-m");
        command.add("yt_dlp");
        command.add("-J");
        command.add("--no-warnings");
        command.add("--no-playlist");
        command.add("--ignore-errors");
        command.add(url.trim());

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.environment().put("PYTHONIOENCODING", "utf-8");
        pb.environment().put("PYTHONUTF8", "1");
        pb.redirectErrorStream(false);
        Process process = pb.start();

        StringBuilder jsonOutput = new StringBuilder();
        StringBuilder errorOutput = new StringBuilder();

        CompletableFuture<Void> stdOutFuture = CompletableFuture.runAsync(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                char[] buffer = new char[8192];
                int charsRead;
                while ((charsRead = reader.read(buffer, 0, buffer.length)) != -1) {
                    jsonOutput.append(buffer, 0, charsRead);
                }
            } catch (Exception ignored) {}
        });

        CompletableFuture<Void> stdErrFuture = CompletableFuture.runAsync(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    errorOutput.append(line).append("\n");
                }
            } catch (Exception ignored) {}
        });

        boolean finished = process.waitFor(60, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new RuntimeException("Tiempo de espera agotado al consultar la información del video.");
        }

        stdOutFuture.join();
        stdErrFuture.join();

        String rawJson = jsonOutput.toString().trim();
        if (process.exitValue() != 0 || rawJson.isEmpty()) {
            String err = errorOutput.toString().trim();
            if (err.isEmpty()) err = "No se pudo extraer información del enlace proporcionado. Verifica que el video no sea privado o esté bloqueado.";
            throw new RuntimeException(err);
        }

        JsonNode root = objectMapper.readTree(rawJson);
        // Handle playlists or multi-item entries
        if (root.has("entries") && root.path("entries").isArray() && !root.path("entries").isEmpty()) {
            root = root.path("entries").get(0);
        }

        VideoInfoResponse response = new VideoInfoResponse();
        response.setId(root.path("id").asText(""));
        response.setTitle(root.path("title").asText("Video sin título"));
        response.setThumbnail(root.path("thumbnail").asText(""));
        response.setUploader(root.path("uploader").asText(root.path("channel").asText(root.path("extractor").asText("Desconocido"))));
        response.setExtractor(root.path("extractor_key").asText(root.path("extractor").asText("Web")));
        response.setWebpageUrl(root.path("webpage_url").asText(url));

        long duration = root.path("duration").asLong(0);
        response.setDuration(duration);
        response.setDurationFormatted(formatDuration(duration));

        List<FormatInfo> videoFormats = new ArrayList<>();
        List<FormatInfo> audioFormats = new ArrayList<>();
        Set<String> seenResolutions = new HashSet<>();

        JsonNode formatsNode = root.path("formats");
        if (formatsNode.isArray() && !formatsNode.isEmpty()) {
            for (JsonNode f : formatsNode) {
                String formatId = f.path("format_id").asText("");
                String ext = f.path("ext").asText("");
                String vcodec = f.path("vcodec").asText("none");
                String acodec = f.path("acodec").asText("none");
                int width = f.path("width").asInt(0);
                int height = f.path("height").asInt(0);
                double fps = f.path("fps").asDouble(0);
                long filesize = f.path("filesize").asLong(f.path("filesize_approx").asLong(0));
                String formatNote = f.path("format_note").asText("");
                double tbr = f.path("tbr").asDouble(0);

                boolean hasVideo = !vcodec.equals("none") && (height > 0 || width > 0);
                boolean hasAudio = !acodec.equals("none");

                FormatInfo info = new FormatInfo();
                info.setFormatId(formatId);
                info.setExt(ext.isEmpty() ? "mp4" : ext);
                info.setWidth(width);
                info.setHeight(height);
                info.setFps(fps);
                info.setVcodec(vcodec);
                info.setAcodec(acodec);
                info.setFilesize(filesize);
                info.setFilesizeFormatted(filesize > 0 ? SystemService.formatBytes(filesize) : "Variable");
                info.setTbr(tbr);
                info.setFormatNote(formatNote);

                if (hasVideo) {
                    String res = height > 0 ? (height + "p" + (fps > 30 ? ((int)fps) : "")) : "Video";
                    info.setResolution(res);
                    info.setType(hasAudio ? "video_audio" : "video_only");
                    
                    String key = res + "_" + ext;
                    if (!seenResolutions.contains(key) || hasAudio) {
                        videoFormats.add(info);
                        seenResolutions.add(key);
                    }
                } else if (hasAudio) {
                    info.setResolution("Audio " + (tbr > 0 ? ((int)tbr + "kbps") : ""));
                    info.setType("audio_only");
                    audioFormats.add(info);
                }
            }
        }

        if (videoFormats.isEmpty()) {
            FormatInfo defaultFormat = new FormatInfo();
            defaultFormat.setFormatId("best");
            defaultFormat.setExt("mp4");
            defaultFormat.setResolution("Mejor Disponible");
            defaultFormat.setType("video_audio");
            defaultFormat.setFilesizeFormatted("Auto");
            videoFormats.add(defaultFormat);
        }

        // Sort video formats from highest to lowest resolution
        videoFormats.sort((a, b) -> Integer.compare(b.getHeight() != null ? b.getHeight() : 0, a.getHeight() != null ? a.getHeight() : 0));
        // Sort audio formats from highest to lowest bitrate
        audioFormats.sort((a, b) -> Double.compare(b.getTbr() != null ? b.getTbr() : 0, a.getTbr() != null ? a.getTbr() : 0));

        response.setVideoFormats(videoFormats);
        response.setAudioFormats(audioFormats);

        // Build intuitive quick options
        List<QuickOption> quickOptions = new ArrayList<>();
        quickOptions.add(new QuickOption("Mejor Calidad Posible", "best", "Máxima disponible (4K/1080p/etc)", "mp4", "Video con audio a la más alta resolución", false, "Recomendado"));

        boolean has1080 = videoFormats.stream().anyMatch(f -> f.getHeight() != null && f.getHeight() >= 1080);
        if (has1080) {
            quickOptions.add(new QuickOption("Full HD (1080p)", "1080p", "1920x1080", "mp4", "Calidad óptima para PC y TV", false, "1080p"));
        }

        boolean has720 = videoFormats.stream().anyMatch(f -> f.getHeight() != null && f.getHeight() >= 720);
        if (has720) {
            quickOptions.add(new QuickOption("HD (720p)", "720p", "1280x720", "mp4", "Excelente equilibrio entre tamaño y calidad", false, "720p"));
        }

        quickOptions.add(new QuickOption("Estándar (480p)", "480p", "854x480", "mp4", "Ligero y rápido para compartir", false, "480p"));
        quickOptions.add(new QuickOption("Solo Audio (MP3)", "mp3", "Audio 320/256 kbps", "mp3", "Pista de audio convertida a MP3", true, "Audio"));
        quickOptions.add(new QuickOption("Solo Audio Original (M4A)", "m4a", "Audio nativo", "m4a", "Audio original sin recompresión", true, "Audio"));

        response.setQuickOptions(quickOptions);
        return response;
    }

    public ProgressUpdate startDownload(DownloadRequest request) {
        String taskId = UUID.randomUUID().toString();
        ProgressUpdate initial = new ProgressUpdate(taskId, "QUEUED", "Iniciando proceso de descarga...");
        initial.setPercent(0.0);
        taskUpdates.put(taskId, initial);

        String targetDir = request.getDownloadDir();
        if (targetDir == null || targetDir.trim().isEmpty() || !systemService.validateDirectory(targetDir)) {
            targetDir = Paths.get(System.getProperty("user.dir"), "downloads").toAbsolutePath().toString();
        }

        final String downloadDirectory = targetDir;

        CompletableFuture.runAsync(() -> {
            executeDownloadProcess(taskId, request, downloadDirectory);
        });

        return initial;
    }

    private void executeDownloadProcess(String taskId, DownloadRequest request, String downloadDirectory) {
        ProgressUpdate update = taskUpdates.get(taskId);
        try {
            update.setStatus("DOWNLOADING");
            update.setMessage("Conectando con el servidor del video...");
            emitUpdate(taskId, update);

            List<String> command = new ArrayList<>();
            command.add("python");
            command.add("-m");
            command.add("yt_dlp");
            command.add("--newline");
            command.add("--no-warnings");
            command.add("--no-playlist");
            command.add("--windows-filenames");

            if (ffmpegPath != null) {
                command.add("--ffmpeg-location");
                command.add(ffmpegPath);
            }

            // Output format template with progress prefix
            command.add("--progress-template");
            command.add("DOWNLOAD_PROGRESS:%(progress._percent_str)s|%(progress._speed_str)s|%(progress._eta_str)s|%(progress._total_bytes_estimate_str,progress._total_bytes_str)s|%(progress.filename)s");

            // Format selection
            String formatId = request.getFormatId();
            if (request.isAudioOnly() || "mp3".equalsIgnoreCase(formatId) || "m4a".equalsIgnoreCase(formatId)) {
                String audioExt = request.getAudioFormat() != null ? request.getAudioFormat().toLowerCase() : ( "mp3".equalsIgnoreCase(formatId) ? "mp3" : "m4a" );
                command.add("-x");
                command.add("--audio-format");
                command.add(audioExt);
                command.add("--audio-quality");
                command.add("0");
                command.add("-f");
                command.add("bestaudio/best");
            } else if ("best".equalsIgnoreCase(formatId) || formatId == null || formatId.isEmpty()) {
                command.add("-f");
                command.add("bestvideo+bestaudio/best");
                command.add("--merge-output-format");
                command.add("mp4");
            } else if (formatId.matches("\\d+p")) {
                int height = Integer.parseInt(formatId.replace("p", ""));
                command.add("-f");
                command.add("bestvideo[height<=" + height + "]+bestaudio/best[height<=" + height + "]/best");
                command.add("--merge-output-format");
                command.add("mp4");
            } else {
                // Specific format ID or combination
                if (formatId.contains("+")) {
                    command.add("-f");
                    command.add(formatId);
                } else {
                    command.add("-f");
                    command.add(formatId + "+bestaudio/best");
                }
                command.add("--merge-output-format");
                command.add("mp4");
            }

            // Ensure target directory exists
            systemService.ensureDirectory(Paths.get(downloadDirectory));

            // Output path
            Path outPath = Paths.get(downloadDirectory, "%(title)s.%(ext)s");
            command.add("-o");
            command.add(outPath.toAbsolutePath().toString());

            // Track final output file
            command.add("--exec");
            command.add("echo FINAL_FILE:{}");

            // URL
            command.add(request.getUrl());

            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(true);
            Process process = pb.start();

            Pattern progressPattern = Pattern.compile("DOWNLOAD_PROGRESS:\\s*([0-9.]+)%?\\|([^|]*)\\|([^|]*)\\|([^|]*)\\|(.*)");
            Pattern finalFilePattern = Pattern.compile("FINAL_FILE:\"?([^\"\\r\\n]+)\"?");
            Pattern mergePattern = Pattern.compile("\\[Merger\\]\\s+Merging formats into \"([^\"]+)\"");
            Pattern destinationPattern = Pattern.compile("\\[(?:download|ExtractAudio)\\]\\s+Destination:\\s+(.+)");

            String lastDetectedFilePath = null;
            StringBuilder fullProcessLogs = new StringBuilder();

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String cleanLine = line.replaceAll("\u001B\\[[;\\d]*m", "").trim();
                    fullProcessLogs.append(cleanLine).append("\n");

                    Matcher finalMatcher = finalFilePattern.matcher(cleanLine);
                    if (finalMatcher.find()) {
                        lastDetectedFilePath = finalMatcher.group(1).trim();
                        continue;
                    }

                    Matcher progMatcher = progressPattern.matcher(cleanLine);
                    if (progMatcher.find()) {
                        String percentStr = progMatcher.group(1).trim();
                        String speedStr = progMatcher.group(2).trim();
                        String etaStr = progMatcher.group(3).trim();
                        String totalSizeStr = progMatcher.group(4).trim();
                        String filename = progMatcher.group(5).trim();

                        try {
                            double pct = Double.parseDouble(percentStr);
                            update.setPercent(pct);
                        } catch (Exception ignored) {}

                        update.setSpeed(speedStr.isEmpty() ? "Calculando..." : speedStr);
                        update.setEta(etaStr.isEmpty() ? "--" : etaStr);
                        update.setTotalSize(totalSizeStr.isEmpty() ? "--" : totalSizeStr);
                        if (!filename.isEmpty()) {
                            update.setFilename(new File(filename).getName());
                            if (lastDetectedFilePath == null) {
                                lastDetectedFilePath = filename;
                            }
                        }
                        update.setStatus("DOWNLOADING");
                        update.setMessage("Descargando: " + (int)update.getPercent() + "% a " + update.getSpeed());
                        emitUpdate(taskId, update);
                        continue;
                    }

                    Matcher mergeMatcher = mergePattern.matcher(cleanLine);
                    if (mergeMatcher.find()) {
                        lastDetectedFilePath = mergeMatcher.group(1).trim();
                        update.setStatus("PROCESSING");
                        update.setMessage("Uniendo video y audio con FFmpeg...");
                        emitUpdate(taskId, update);
                        continue;
                    }

                    Matcher destMatcher = destinationPattern.matcher(cleanLine);
                    if (destMatcher.find()) {
                        lastDetectedFilePath = destMatcher.group(1).trim();
                        update.setFilename(new File(lastDetectedFilePath).getName());
                    }

                    if (cleanLine.contains("[ExtractAudio]")) {
                        update.setStatus("PROCESSING");
                        update.setMessage("Extrayendo y convirtiendo pista de audio...");
                        emitUpdate(taskId, update);
                    }
                }
            }

            int exitCode = process.waitFor();
            if (exitCode == 0) {
                update.setStatus("COMPLETED");
                update.setPercent(100.0);
                update.setMessage("Descarga completada con éxito.");

                File file = null;
                if (lastDetectedFilePath != null) {
                    file = new File(lastDetectedFilePath);
                }

                if (file == null || !file.exists()) {
                    File dir = new File(downloadDirectory);
                    File[] files = dir.listFiles((d, name) -> !name.endsWith(".part") && !name.endsWith(".ytdl") && !name.endsWith(".temp") && !name.endsWith(".f398.mp4") && !name.endsWith(".f251.webm"));
                    if (files != null && files.length > 0) {
                        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
                        file = files[0];
                    }
                }

                if (file != null && file.exists()) {
                    update.setFilename(file.getName());
                    update.setFilePath(file.getAbsolutePath());
                    update.setTotalSize(SystemService.formatBytes(file.length()));
                } else {
                    update.setFilePath(downloadDirectory);
                }

                recentDownloads.add(0, update);
                emitUpdate(taskId, update);
            } else {
                update.setStatus("ERROR");
                String logSnippet = fullProcessLogs.toString().trim();
                if (logSnippet.length() > 300) {
                    logSnippet = logSnippet.substring(logSnippet.length() - 300);
                }
                update.setError(logSnippet.isEmpty() ? ("Código de error " + exitCode) : logSnippet);
                update.setMessage("Error durante la descarga.");
                emitUpdate(taskId, update);
            }
        } catch (Exception e) {
            update.setStatus("ERROR");
            update.setError(e.getMessage());
            update.setMessage("Error: " + e.getMessage());
            emitUpdate(taskId, update);
        } finally {
            closeEmitters(taskId);
        }
    }

    public SseEmitter subscribeProgress(String taskId) {
        SseEmitter emitter = new SseEmitter(10 * 60 * 1000L); // 10 minutes timeout
        emitters.computeIfAbsent(taskId, k -> new CopyOnWriteArrayList<>()).add(emitter);

        emitter.onCompletion(() -> removeEmitter(taskId, emitter));
        emitter.onTimeout(() -> removeEmitter(taskId, emitter));
        emitter.onError((e) -> removeEmitter(taskId, emitter));

        ProgressUpdate current = taskUpdates.get(taskId);
        if (current != null) {
            try {
                emitter.send(SseEmitter.event().name("progress").data(current));
            } catch (Exception ignored) {}
        }
        return emitter;
    }

    private void emitUpdate(String taskId, ProgressUpdate update) {
        List<SseEmitter> list = emitters.get(taskId);
        if (list != null) {
            for (SseEmitter emitter : list) {
                try {
                    emitter.send(SseEmitter.event().name("progress").data(update));
                } catch (Exception e) {
                    removeEmitter(taskId, emitter);
                }
            }
        }
    }

    private void removeEmitter(String taskId, SseEmitter emitter) {
        List<SseEmitter> list = emitters.get(taskId);
        if (list != null) {
            list.remove(emitter);
        }
    }

    private void closeEmitters(String taskId) {
        List<SseEmitter> list = emitters.remove(taskId);
        if (list != null) {
            for (SseEmitter emitter : list) {
                try {
                    emitter.complete();
                } catch (Exception ignored) {}
            }
        }
    }

    public ProgressUpdate getProgress(String taskId) {
        return taskUpdates.get(taskId);
    }

    public List<ProgressUpdate> getRecentDownloads() {
        return recentDownloads;
    }

    private String formatDuration(long totalSeconds) {
        if (totalSeconds <= 0) return "--:--";
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        } else {
            return String.format("%02d:%02d", minutes, seconds);
        }
    }
}
