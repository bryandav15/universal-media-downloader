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
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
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
    private final AtomicInteger activeDownloads = new AtomicInteger(0);
    private String ffmpegPath = null;
    private String nodePath = null;

    @PostConstruct
    public void init() {
        findFfmpeg();
        findNodeJs();
    }

    private void findNodeJs() {
        try {
            Process process = new ProcessBuilder("where", "node").start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (!trimmed.isEmpty() && new File(trimmed).exists()) {
                        this.nodePath = trimmed;
                        return;
                    }
                }
            }
        } catch (Exception ignored) {}

        List<String> candidates = new ArrayList<>(List.of(
                "D:\\Node\\node.exe",
                "C:\\Program Files\\nodejs\\node.exe",
                "C:\\Program Files (x86)\\nodejs\\node.exe"
        ));
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData != null && !localAppData.isBlank()) {
            candidates.add(Paths.get(localAppData, "Programs", "nodejs", "node.exe").toString());
        }
        for (String candidate : candidates) {
            File file = new File(candidate);
            if (file.exists() && file.isFile()) {
                this.nodePath = file.getAbsolutePath();
                return;
            }
        }
    }

    void appendJsRuntimeArgs(List<String> command, boolean useFallbackClients) {
        command.add("--js-runtimes");
        command.add("deno");
        command.add("--js-runtimes");
        command.add(nodePath != null ? ("node:" + nodePath) : "node");
        command.add("--remote-components");
        command.add("ejs:github");
        if (useFallbackClients) {
            command.add("--extractor-args");
            command.add("youtube:player_client=tv_samsung,tv,android_vr,web");
        }
    }

    boolean isYouTubeUrl(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.contains("youtube.com") || lower.contains("youtu.be") || lower.startsWith("ytsearch");
    }

    private JsonNode runExtractInfoCommand(String url, boolean useFallbackClients) throws Exception {
        List<String> command = new ArrayList<>();
        command.add("python");
        command.add("-m");
        command.add("yt_dlp");
        command.add("-J");
        command.add("--no-warnings");
        command.add("--no-playlist");
        command.add("--ignore-errors");
        if (isYouTubeUrl(url)) {
            appendJsRuntimeArgs(command, useFallbackClients);
        }
        command.add(url);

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

        boolean finished = process.waitFor(90, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new RuntimeException("Tiempo de espera agotado al consultar la información del video.");
        }

        stdOutFuture.join();
        stdErrFuture.join();

        String rawJson = jsonOutput.toString().trim();
        if (process.exitValue() != 0 || rawJson.isEmpty()) {
            String err = errorOutput.toString().trim();
            if (err.isEmpty()) {
                err = "No se pudo extraer información del enlace proporcionado. Verifica que el video no sea privado o esté bloqueado.";
            }
            throw new RuntimeException(err);
        }

        JsonNode root = objectMapper.readTree(rawJson);
        if (root == null || root.isMissingNode()) {
            throw new RuntimeException("No se pudo interpretar la respuesta del video.");
        }
        return root;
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

    public String getFfmpegPath() {
        return ffmpegPath;
    }

    public int getActiveDownloadsCount() {
        return activeDownloads.get();
    }

    public VideoInfoResponse extractVideoInfo(String url) throws Exception {
        if (url == null || url.trim().isEmpty()) {
            throw new IllegalArgumentException("La URL no puede estar vacía.");
        }

        String trimmedUrl = url.trim();
        JsonNode root;
        try {
            root = runExtractInfoCommand(trimmedUrl, false);
        } catch (Exception firstErr) {
            if (isYouTubeUrl(trimmedUrl)) {
                root = runExtractInfoCommand(trimmedUrl, true);
            } else {
                throw firstErr;
            }
        }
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
        Map<String, Integer> videoIndexByKey = new LinkedHashMap<>();
        Map<String, Boolean> videoIsM3u8ByKey = new LinkedHashMap<>();

        JsonNode formatsNode = root.path("formats");
        if (formatsNode.isArray() && !formatsNode.isEmpty()) {
            for (JsonNode f : formatsNode) {
                String formatId = f.path("format_id").asText("");
                String ext = f.path("ext").asText("");
                String vcodec = f.path("vcodec").asText("none");
                String acodec = f.path("acodec").asText("none");
                String protocol = f.path("protocol").asText("");
                boolean isM3u8 = protocol.contains("m3u8");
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
                    Integer existingIdx = videoIndexByKey.get(key);
                    if (existingIdx == null || hasAudio) {
                        if (existingIdx == null) {
                            videoIndexByKey.put(key, videoFormats.size());
                            videoIsM3u8ByKey.put(key, isM3u8);
                        }
                        videoFormats.add(info);
                    } else if (Boolean.TRUE.equals(videoIsM3u8ByKey.get(key)) && !isM3u8) {
                        // Prefer direct HTTPS DASH streams over m3u8 playlists (avoids 403 on long videos)
                        videoFormats.set(existingIdx, info);
                        videoIsM3u8ByKey.put(key, false);
                    }
                } else if (hasAudio && !isM3u8) {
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

    List<String> buildDownloadCommand(DownloadRequest request, String downloadDirectory, boolean useFallbackClients, boolean forceBestFallback) {
        List<String> command = new ArrayList<>();
        command.add("python");
        command.add("-m");
        command.add("yt_dlp");
        command.add("--newline");
        command.add("--no-warnings");
        command.add("--no-playlist");
        command.add("--windows-filenames");
        command.add("--trim-filenames");
        command.add("120");
        command.add("--retries");
        command.add("10");
        command.add("--fragment-retries");
        command.add("10");
        command.add("--extractor-retries");
        command.add("5");
        command.add("--retry-sleep");
        command.add("http:exp=1:10");

        if (isYouTubeUrl(request.getUrl())) {
            appendJsRuntimeArgs(command, useFallbackClients);
        }

        if (ffmpegPath != null) {
            command.add("--ffmpeg-location");
            command.add(ffmpegPath);
        }

        // Output format template with progress prefix
        command.add("--progress-template");
        command.add("DOWNLOAD_PROGRESS:%(progress._percent_str)s|%(progress._speed_str)s|%(progress._eta_str)s|%(progress._total_bytes_estimate_str,progress._total_bytes_str)s|%(progress.filename)s");

        // Format selection
        String formatId = forceBestFallback ? "best" : request.getFormatId();
        boolean isAudio = request.isAudioOnly() || "mp3".equalsIgnoreCase(formatId) || "m4a".equalsIgnoreCase(formatId)
                || "flac".equalsIgnoreCase(formatId) || "wav".equalsIgnoreCase(formatId);
        String audioExt = request.getAudioFormat() != null && !request.getAudioFormat().isBlank()
                ? request.getAudioFormat().toLowerCase(Locale.ROOT)
                : ("m4a".equalsIgnoreCase(formatId) ? "m4a" : ("flac".equalsIgnoreCase(formatId) ? "flac" : ("wav".equalsIgnoreCase(formatId) ? "wav" : "mp3")));

        if (isAudio) {
            command.add("-x");
            command.add("--audio-format");
            command.add(audioExt);
            command.add("--audio-quality");
            command.add("0");
            command.add("-f");
            command.add("bestaudio/best");
            if (request.isEmbedMetadata() && (request.getCoverUrl() == null || request.getCoverUrl().isBlank())) {
                command.add("--write-thumbnail");
            }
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
                command.add(formatId + "+bestaudio/" + formatId + "/best");
            }
            command.add("--merge-output-format");
            command.add("mp4");
        }

        // Output path (prefer clean "Artist - Title" filename for music downloads)
        String outputTemplate = "%(title)s.%(ext)s";
        if (isAudio && hasText(request.getTrackTitle())) {
            String cleanBase = buildSanitizedTrackFilename(request.getArtist(), request.getTrackTitle());
            if (!cleanBase.isEmpty()) {
                outputTemplate = cleanBase + ".%(ext)s";
            }
        }
        Path outPath = Paths.get(downloadDirectory, outputTemplate);
        command.add("-o");
        command.add(outPath.toAbsolutePath().toString());

        // Track final output file without spawning cmd.exe (avoids issues with &, |, etc. in titles)
        command.add("--print");
        command.add("after_move:FINAL_FILE:%(filepath)s");

        // URL
        command.add(request.getUrl());
        return command;
    }

    boolean isRetryableYouTubeDownloadError(String logs) {
        if (logs == null || logs.isBlank()) return false;
        String lower = logs.toLowerCase(Locale.ROOT);
        return lower.contains("403")
                || lower.contains("forbidden")
                || lower.contains("unable to download video data")
                || lower.contains("nsig")
                || lower.contains("sign in to confirm")
                || lower.contains("requested format is not available");
    }

    private record DownloadAttemptResult(int exitCode, String lastDetectedFilePath, String logs) {}

    private DownloadAttemptResult runDownloadAttempt(String taskId, List<String> command, ProgressUpdate update) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.environment().put("PYTHONIOENCODING", "utf-8");
        pb.environment().put("PYTHONUTF8", "1");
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
                    update.setMessage("Descargando: " + (int) update.getPercent() + "% a " + update.getSpeed());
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
        return new DownloadAttemptResult(exitCode, lastDetectedFilePath, fullProcessLogs.toString());
    }

    private void executeDownloadProcess(String taskId, DownloadRequest request, String downloadDirectory) {
        activeDownloads.incrementAndGet();
        ProgressUpdate update = taskUpdates.get(taskId);
        try {
            update.setStatus("DOWNLOADING");
            update.setMessage("Conectando con el servidor del video...");
            emitUpdate(taskId, update);

            // Ensure target directory exists
            systemService.ensureDirectory(Paths.get(downloadDirectory));

            String formatId = request.getFormatId();
            boolean isAudio = request.isAudioOnly() || "mp3".equalsIgnoreCase(formatId) || "m4a".equalsIgnoreCase(formatId)
                    || "flac".equalsIgnoreCase(formatId) || "wav".equalsIgnoreCase(formatId);

            DownloadAttemptResult attempt = runDownloadAttempt(
                    taskId,
                    buildDownloadCommand(request, downloadDirectory, false, false),
                    update
            );

            if (attempt.exitCode() != 0 && isYouTubeUrl(request.getUrl()) && isRetryableYouTubeDownloadError(attempt.logs())) {
                update.setStatus("DOWNLOADING");
                update.setPercent(0.0);
                update.setMessage("Reintentando descarga con cliente alternativo de YouTube...");
                emitUpdate(taskId, update);

                attempt = runDownloadAttempt(
                        taskId,
                        buildDownloadCommand(request, downloadDirectory, true, false),
                        update
                );

                // If a specific format ID failed/was unavailable on fallback clients, retry using best available
                if (attempt.exitCode() != 0 && !isAudio && hasText(formatId)
                        && !"best".equalsIgnoreCase(formatId) && !formatId.matches("\\d+p")
                        && attempt.logs().toLowerCase(Locale.ROOT).contains("requested format is not available")) {
                    update.setStatus("DOWNLOADING");
                    update.setPercent(0.0);
                    update.setMessage("Reintentando con mejor formato compatible disponible...");
                    emitUpdate(taskId, update);

                    attempt = runDownloadAttempt(
                            taskId,
                            buildDownloadCommand(request, downloadDirectory, true, true),
                            update
                    );
                }
            }

            int exitCode = attempt.exitCode();
            String lastDetectedFilePath = attempt.lastDetectedFilePath();

            if (exitCode == 0) {
                File file = null;
                if (lastDetectedFilePath != null) {
                    file = new File(lastDetectedFilePath);
                }

                if (file == null || !file.exists()) {
                    File dir = new File(downloadDirectory);
                    File[] files = dir.listFiles((d, name) -> !name.endsWith(".part") && !name.endsWith(".ytdl") && !name.endsWith(".temp")
                            && !name.endsWith(".webp") && !name.endsWith(".jpg") && !name.endsWith(".png")
                            && !name.endsWith(".f398.mp4") && !name.endsWith(".f251.webm"));
                    if (files != null && files.length > 0) {
                        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
                        file = files[0];
                    }
                }

                if (file != null && file.exists()) {
                    boolean shouldTagAudio = isAudio && (request.isEmbedMetadata()
                            || hasText(request.getTrackTitle())
                            || hasText(request.getArtist())
                            || hasText(request.getAlbum())
                            || hasText(request.getCoverUrl()));
                    if (shouldTagAudio && ffmpegPath != null) {
                        update.setStatus("PROCESSING");
                        update.setMessage("Incrustando carátula y metadatos (artista, álbum, título)...");
                        emitUpdate(taskId, update);
                        embedAudioMetadataAndCover(file, request);
                    }
                    update.setStatus("COMPLETED");
                    update.setPercent(100.0);
                    update.setMessage("Descarga completada con éxito.");
                    update.setFilename(file.getName());
                    update.setFilePath(file.getAbsolutePath());
                    update.setTotalSize(SystemService.formatBytes(file.length()));
                } else {
                    update.setStatus("COMPLETED");
                    update.setPercent(100.0);
                    update.setMessage("Descarga completada con éxito.");
                    update.setFilePath(downloadDirectory);
                }

                recentDownloads.add(0, update);
                emitUpdate(taskId, update);
            } else {
                update.setStatus("ERROR");
                String logSnippet = attempt.logs().trim();
                if (logSnippet.length() > 600) {
                    logSnippet = logSnippet.substring(logSnippet.length() - 600);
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
            activeDownloads.decrementAndGet();
            closeEmitters(taskId);
        }
    }

    public SseEmitter subscribeProgress(String taskId) {
        SseEmitter emitter = new SseEmitter(60 * 60 * 1000L); // 60 minutes timeout for long videos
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

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    String buildSanitizedTrackFilename(String artist, String trackTitle) {
        String raw = hasText(artist) ? (artist.trim() + " - " + trackTitle.trim()) : trackTitle.trim();
        String sanitized = raw.replaceAll("[\\\\/:*?\"<>|]", " ")
                .replaceAll("\\s{2,}", " ")
                .trim();
        if (sanitized.length() > 110) {
            sanitized = sanitized.substring(0, 110).trim();
        }
        return sanitized;
    }

    private void embedAudioMetadataAndCover(File audioFile, DownloadRequest request) {
        if (ffmpegPath == null || audioFile == null || !audioFile.exists()) return;

        String name = audioFile.getName();
        int dot = name.lastIndexOf('.');
        if (dot <= 0) return;
        String baseName = name.substring(0, dot);
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!Set.of("mp3", "m4a", "flac", "wav").contains(ext)) return;

        File rawCover = null;
        File jpgCover = null;
        File sidecarThumb = findSidecarThumbnail(audioFile, baseName);
        File tempOutput = new File(audioFile.getParentFile(), baseName + ".tagged.tmp." + ext);

        try {
            if (hasText(request.getCoverUrl())) {
                rawCover = downloadCoverImage(request.getCoverUrl().trim());
            } else if (sidecarThumb != null && sidecarThumb.exists()) {
                rawCover = sidecarThumb;
            }

            if (rawCover != null && rawCover.exists() && !"wav".equals(ext)) {
                jpgCover = convertCoverToJpg(rawCover);
            }

            List<String> cmd = new ArrayList<>();
            cmd.add(ffmpegPath);
            cmd.add("-y");
            cmd.add("-i");
            cmd.add(audioFile.getAbsolutePath());

            boolean includeCover = jpgCover != null && jpgCover.exists() && !"wav".equals(ext);
            if (includeCover) {
                cmd.add("-i");
                cmd.add(jpgCover.getAbsolutePath());
                cmd.add("-map");
                cmd.add("0:a");
                cmd.add("-map");
                cmd.add("1:v");
                cmd.add("-c:a");
                cmd.add("copy");
                cmd.add("-c:v");
                cmd.add("mjpeg");
                if ("mp3".equals(ext)) {
                    cmd.add("-id3v2_version");
                    cmd.add("3");
                    cmd.add("-write_id3v1");
                    cmd.add("1");
                    cmd.add("-metadata:s:v");
                    cmd.add("title=Album cover");
                    cmd.add("-metadata:s:v");
                    cmd.add("comment=Cover (front)");
                }
                cmd.add("-disposition:v");
                cmd.add("attached_pic");
            } else {
                cmd.add("-c:a");
                cmd.add("copy");
                if ("mp3".equals(ext)) {
                    cmd.add("-id3v2_version");
                    cmd.add("3");
                    cmd.add("-write_id3v1");
                    cmd.add("1");
                }
            }

            if (hasText(request.getTrackTitle())) {
                cmd.add("-metadata");
                cmd.add("title=" + request.getTrackTitle().trim());
            }
            if (hasText(request.getArtist())) {
                cmd.add("-metadata");
                cmd.add("artist=" + request.getArtist().trim());
                cmd.add("-metadata");
                cmd.add("album_artist=" + request.getArtist().trim());
            }
            if (hasText(request.getAlbum())) {
                cmd.add("-metadata");
                cmd.add("album=" + request.getAlbum().trim());
            }
            if (hasText(request.getYear())) {
                cmd.add("-metadata");
                cmd.add("date=" + request.getYear().trim());
            }
            if (hasText(request.getGenre())) {
                cmd.add("-metadata");
                cmd.add("genre=" + request.getGenre().trim());
            }

            cmd.add(tempOutput.getAbsolutePath());

            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            Process proc = pb.start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                while (br.readLine() != null) {
                    // Drain ffmpeg output
                }
            }
            boolean finished = proc.waitFor(45, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                return;
            }
            if (proc.exitValue() == 0 && tempOutput.exists() && tempOutput.length() > 0) {
                Files.move(tempOutput.toPath(), audioFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            System.err.println("Warning: could not embed metadata/cover art: " + e.getMessage());
        } finally {
            if (tempOutput.exists()) tempOutput.delete();
            if (jpgCover != null && jpgCover.exists()) jpgCover.delete();
            if (rawCover != null && rawCover != sidecarThumb && rawCover.exists()) rawCover.delete();
            if (sidecarThumb != null && sidecarThumb.exists()) sidecarThumb.delete();
        }
    }

    private File findSidecarThumbnail(File audioFile, String baseName) {
        File dir = audioFile.getParentFile();
        if (dir == null || !dir.isDirectory()) return null;
        for (String thumbExt : List.of(".webp", ".jpg", ".jpeg", ".png")) {
            File candidate = new File(dir, baseName + thumbExt);
            if (candidate.exists() && candidate.isFile()) {
                return candidate;
            }
        }
        return null;
    }

    private File downloadCoverImage(String coverUrl) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(coverUrl);
            String proto = url.getProtocol().toLowerCase(Locale.ROOT);
            if (!"http".equals(proto) && !"https".equals(proto)) return null;

            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(10_000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (conn.getResponseCode() == 200) {
                Path tmp = Files.createTempFile("vantus-cover-", ".img");
                try (InputStream is = conn.getInputStream()) {
                    Files.copy(is, tmp, StandardCopyOption.REPLACE_EXISTING);
                }
                return tmp.toFile();
            }
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private File convertCoverToJpg(File rawCover) {
        try {
            Path jpgPath = Files.createTempFile("vantus-cover-", ".jpg");
            List<String> cmd = List.of(
                    ffmpegPath, "-y",
                    "-i", rawCover.getAbsolutePath(),
                    "-vf", "scale='min(800,iw)':-1",
                    "-q:v", "2",
                    jpgPath.toAbsolutePath().toString()
            );
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            Process proc = pb.start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                while (br.readLine() != null) {}
            }
            if (proc.waitFor(20, TimeUnit.SECONDS) && proc.exitValue() == 0 && Files.size(jpgPath) > 0) {
                return jpgPath.toFile();
            }
            Files.deleteIfExists(jpgPath);
        } catch (Exception ignored) {}
        return null;
    }
}
