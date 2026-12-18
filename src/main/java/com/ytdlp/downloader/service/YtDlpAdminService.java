package com.ytdlp.downloader.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * Manages yt-dlp health inspection, supported site extractors, and automatic stable updates.
 */
@Service
public class YtDlpAdminService {

    private static final Logger logger = LoggerFactory.getLogger(YtDlpAdminService.class);
    private static final String PYPI_YT_DLP_URL = "https://pypi.org/pypi/yt-dlp/json";
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern PRERELEASE_PATTERN = Pattern.compile("(?:dev|rc\\d*|alpha|beta|(?<=[0-9.])[ab]\\d+)");
    private static final int MAX_LOG_ENTRIES = 60;

    @Autowired
    private YtDlpService ytDlpService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final AtomicBoolean autoUpdateEnabled = new AtomicBoolean(true);
    private final AtomicBoolean updating = new AtomicBoolean(false);
    private final List<String> updateLogs = new CopyOnWriteArrayList<>();

    private volatile List<String> cachedExtractors = Collections.emptyList();
    private volatile String cachedYtDlpVersion = null;
    private volatile String cachedLatestStableVersion = null;
    private volatile String cachedCurlCffiVersion = null;
    private volatile String cachedPythonVersion = null;
    private volatile String lastCheckTime = "Nunca";
    private volatile String lastUpdateTime = "Nunca";
    private volatile String lastUpdateStatus = "IDLE";
    private volatile String lastUpdateMessage = "Esperando verificación inicial...";

    /**
     * Scheduled check: runs 12 seconds after startup and every 12 hours thereafter.
     */
    @Scheduled(initialDelay = 12_000, fixedDelay = 43_200_000)
    public void scheduledAutoUpdate() {
        if (!autoUpdateEnabled.get()) {
            addLog("Cron omitido: auto-actualización desactivada.");
            return;
        }
        if (ytDlpService.getActiveDownloadsCount() > 0) {
            addLog("Cron pospuesto: hay " + ytDlpService.getActiveDownloadsCount() + " descarga(s) activa(s).");
            return;
        }
        checkAndUpdate(false, "Cron automático");
    }

    /**
     * Returns a minimal non-sensitive health indicator for the header status dot.
     */
    public Map<String, Object> getPublicHealthBadge() {
        if (cachedYtDlpVersion == null) {
            refreshLocalVersions();
        }
        boolean ytDlpOk = cachedYtDlpVersion != null && !cachedYtDlpVersion.isBlank() && !"No instalado".equals(cachedYtDlpVersion);
        boolean curlOk = cachedCurlCffiVersion != null && !cachedCurlCffiVersion.isBlank() && !"No instalado".equals(cachedCurlCffiVersion);
        boolean updateAvailable = ytDlpOk
                && cachedLatestStableVersion != null
                && !cachedLatestStableVersion.equals("Desconocida")
                && isNewerVersion(cachedLatestStableVersion, cachedYtDlpVersion);

        Map<String, Object> badge = new LinkedHashMap<>();
        badge.put("ytDlpInstalled", ytDlpOk);
        badge.put("curlCffiInstalled", curlOk);
        badge.put("updateAvailable", updateAvailable);
        return badge;
    }

    /**
     * Returns full diagnostic snapshot of yt-dlp, dependencies, cron state, and popular platforms.
     */
    public Map<String, Object> getStatusSnapshot(boolean refreshVersions) {
        if (refreshVersions || cachedYtDlpVersion == null) {
            refreshLocalVersions();
        }
        if (refreshVersions || cachedLatestStableVersion == null) {
            fetchLatestStableFromPyPi();
        }
        List<String> extractors = getExtractorsList(false);

        boolean ytDlpOk = cachedYtDlpVersion != null && !cachedYtDlpVersion.isBlank() && !"No instalado".equals(cachedYtDlpVersion);
        boolean curlOk = cachedCurlCffiVersion != null && !cachedCurlCffiVersion.isBlank() && !"No instalado".equals(cachedCurlCffiVersion);
        String ffmpegPath = ytDlpService.getFfmpegPath();
        boolean ffmpegOk = ffmpegPath != null && !ffmpegPath.isBlank();

        boolean updateAvailable = ytDlpOk
                && cachedLatestStableVersion != null
                && !cachedLatestStableVersion.equals("Desconocida")
                && isNewerVersion(cachedLatestStableVersion, cachedYtDlpVersion);

        Map<String, Object> status = new LinkedHashMap<>();
        status.put("ytDlpInstalled", ytDlpOk);
        status.put("ytDlpVersion", cachedYtDlpVersion != null ? cachedYtDlpVersion : "Desconocida");
        status.put("latestStableVersion", cachedLatestStableVersion != null ? cachedLatestStableVersion : "Desconocida");
        status.put("updateAvailable", updateAvailable);
        status.put("curlCffiInstalled", curlOk);
        status.put("curlCffiVersion", cachedCurlCffiVersion != null ? cachedCurlCffiVersion : "No instalado");
        status.put("ffmpegAvailable", ffmpegOk);
        status.put("ffmpegPath", ffmpegOk ? ffmpegPath : "No encontrado");
        status.put("pythonVersion", cachedPythonVersion != null ? cachedPythonVersion : "Desconocida");
        status.put("extractorCount", extractors.size());
        status.put("activeDownloads", ytDlpService.getActiveDownloadsCount());
        status.put("autoUpdateEnabled", autoUpdateEnabled.get());
        status.put("cronSchedule", "Al iniciar (12s) + cada 12 horas");
        status.put("updating", updating.get());
        status.put("lastCheckTime", lastCheckTime);
        status.put("lastUpdateTime", lastUpdateTime);
        status.put("lastUpdateStatus", lastUpdateStatus);
        status.put("lastUpdateMessage", lastUpdateMessage);
        status.put("logs", new ArrayList<>(updateLogs));
        status.put("platforms", buildPlatformChecks(extractors, ytDlpOk, curlOk));
        return status;
    }

    /**
     * Checks PyPI for a newer stable version and upgrades yt-dlp + curl-cffi via pip if needed.
     */
    public Map<String, Object> checkAndUpdate(boolean force, String source) {
        if (!updating.compareAndSet(false, true)) {
            return Map.of(
                    "started", false,
                    "updating", true,
                    "message", "Ya hay una verificación o actualización en curso."
            );
        }

        try {
            lastUpdateStatus = "UPDATING";
            addLog("[" + source + "] Verificando versiones locales y en PyPI...");

            refreshLocalVersions();
            String latestStable = fetchLatestStableFromPyPi();
            lastCheckTime = LocalDateTime.now().format(TIME_FORMAT);

            boolean curlMissing = cachedCurlCffiVersion == null || "No instalado".equals(cachedCurlCffiVersion);
            boolean needsYtDlpUpgrade = latestStable != null
                    && !latestStable.equals("Desconocida")
                    && (cachedYtDlpVersion == null || "No instalado".equals(cachedYtDlpVersion)
                    || isNewerVersion(latestStable, cachedYtDlpVersion));

            if (!force && !needsYtDlpUpgrade && !curlMissing) {
                lastUpdateStatus = "UP_TO_DATE";
                lastUpdateMessage = "yt-dlp está en la versión estable más reciente (" + cachedYtDlpVersion + ") y curl-cffi está activo.";
                addLog(lastUpdateMessage);
                return getStatusSnapshot(false);
            }

            String reason = force ? "actualización forzada" : (curlMissing ? "falta curl-cffi" : "nueva versión estable " + latestStable);
            addLog("Iniciando pip upgrade (" + reason + ")...");

            String ytDlpTarget = (latestStable != null && !latestStable.equals("Desconocida") && isStableVersion(latestStable))
                    ? ("yt-dlp==" + latestStable)
                    : "yt-dlp";

            ProcessResult pipResult = runCommand(
                    List.of("python", "-m", "pip", "install", "--upgrade", "--only-binary=:all:", ytDlpTarget, "curl-cffi"),
                    180
            );
            // Retry without --only-binary if a pure-python wheel/source fallback is needed
            if (pipResult.exitCode != 0) {
                addLog("Reintentando pip install sin restricción --only-binary...");
                pipResult = runCommand(
                        List.of("python", "-m", "pip", "install", "--upgrade", ytDlpTarget, "curl-cffi"),
                        180
                );
            }

            if (pipResult.exitCode == 0) {
                cachedExtractors = Collections.emptyList();
                refreshLocalVersions();
                getExtractorsList(true);
                lastUpdateTime = LocalDateTime.now().format(TIME_FORMAT);
                lastUpdateStatus = "UPDATED";
                lastUpdateMessage = "Motor actualizado correctamente: yt-dlp " + cachedYtDlpVersion + " | curl-cffi " + cachedCurlCffiVersion;
                addLog(lastUpdateMessage);
            } else {
                lastUpdateStatus = "ERROR";
                String errTail = tailLines(pipResult.output, 4);
                lastUpdateMessage = "Error al actualizar con pip: " + (errTail.isBlank() ? ("código " + pipResult.exitCode) : errTail);
                addLog(lastUpdateMessage);
            }
        } catch (Exception e) {
            logger.error("Error during yt-dlp update", e);
            lastUpdateStatus = "ERROR";
            lastUpdateMessage = "Excepción al actualizar: " + e.getMessage();
            addLog(lastUpdateMessage);
        } finally {
            updating.set(false);
        }

        return getStatusSnapshot(false);
    }

    public boolean setAutoUpdateEnabled(boolean enabled) {
        autoUpdateEnabled.set(enabled);
        addLog("Auto-actualización " + (enabled ? "activada" : "desactivada") + " por el administrador.");
        return enabled;
    }

    /**
     * Searches yt-dlp's supported extractors list.
     */
    public Map<String, Object> searchExtractors(String query, boolean refresh, int limit) {
        List<String> all = getExtractorsList(refresh);
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        int maxItems = Math.max(10, Math.min(limit, 500));

        List<String> matched = new ArrayList<>();
        int totalMatches = 0;
        for (String ext : all) {
            if (q.isEmpty() || ext.toLowerCase(Locale.ROOT).contains(q)) {
                totalMatches++;
                if (matched.size() < maxItems) {
                    matched.add(ext);
                }
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalExtractors", all.size());
        result.put("totalMatches", totalMatches);
        result.put("items", matched);
        return result;
    }

    /**
     * Probes a real URL using yt-dlp --simulate --dump-single-json to verify live site availability.
     */
    public Map<String, Object> testSiteUrl(String url) {
        Map<String, Object> res = new LinkedHashMap<>();
        if (url == null || url.isBlank()) {
            res.put("ok", false);
            res.put("error", "Ingresa una URL para probar.");
            return res;
        }
        long start = System.currentTimeMillis();
        try {
            String trimmedUrl = url.trim();
            List<String> cmd = new ArrayList<>(List.of(
                    "python", "-m", "yt_dlp", "--simulate", "--no-warnings", "--no-playlist", "-J"
            ));
            if (ytDlpService.isYouTubeUrl(trimmedUrl)) {
                ytDlpService.appendJsRuntimeArgs(cmd, false);
            }
            cmd.add(trimmedUrl);
            ProcessResult proc = runCommand(cmd, 45);
            long elapsedMs = System.currentTimeMillis() - start;
            res.put("elapsedMs", elapsedMs);
            if (proc.exitCode == 0 && !proc.stdout.isBlank()) {
                JsonNode root = objectMapper.readTree(proc.stdout);
                if (root.has("entries") && root.path("entries").isArray() && !root.path("entries").isEmpty()) {
                    root = root.path("entries").get(0);
                }
                res.put("ok", true);
                res.put("extractor", root.path("extractor_key").asText(root.path("extractor").asText("Desconocido")));
                res.put("title", root.path("title").asText("Sin título"));
                res.put("formatsCount", root.path("formats").isArray() ? root.path("formats").size() : 0);
            } else {
                res.put("ok", false);
                res.put("error", tailLines(proc.stderr.isBlank() ? proc.output : proc.stderr, 5));
            }
        } catch (Exception e) {
            res.put("ok", false);
            res.put("elapsedMs", System.currentTimeMillis() - start);
            res.put("error", e.getMessage());
        }
        return res;
    }

    private synchronized List<String> getExtractorsList(boolean refresh) {
        if (!refresh && !cachedExtractors.isEmpty()) {
            return cachedExtractors;
        }
        ProcessResult result = runCommand(List.of("python", "-m", "yt_dlp", "--list-extractors"), 25);
        if (result.exitCode != 0 || result.stdout.isBlank()) {
            return cachedExtractors;
        }
        List<String> list = new ArrayList<>();
        for (String line : result.stdout.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                list.add(trimmed);
            }
        }
        cachedExtractors = Collections.unmodifiableList(list);
        return cachedExtractors;
    }

    private void refreshLocalVersions() {
        ProcessResult ytRes = runCommand(List.of("python", "-m", "yt_dlp", "--version"), 15);
        cachedYtDlpVersion = (ytRes.exitCode == 0 && !ytRes.stdout.isBlank()) ? ytRes.stdout.trim() : "No instalado";

        ProcessResult curlRes = runCommand(List.of("python", "-c", "import curl_cffi; print(curl_cffi.__version__)"), 15);
        cachedCurlCffiVersion = (curlRes.exitCode == 0 && !curlRes.stdout.isBlank()) ? curlRes.stdout.trim() : "No instalado";

        ProcessResult pyRes = runCommand(List.of("python", "--version"), 10);
        String pyOut = !pyRes.stdout.isBlank() ? pyRes.stdout : pyRes.output;
        cachedPythonVersion = (pyRes.exitCode == 0 && !pyOut.isBlank()) ? pyOut.trim() : "Desconocida";
    }

    private String fetchLatestStableFromPyPi() {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(PYPI_YT_DLP_URL).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(10_000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("Accept", "application/json");
            if (conn.getResponseCode() == 200) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    StringBuilder body = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        body.append(line);
                    }
                    JsonNode root = objectMapper.readTree(body.toString());
                    String latest = root.path("info").path("version").asText("");
                    if (!latest.isBlank() && isStableVersion(latest)) {
                        cachedLatestStableVersion = latest;
                        return latest;
                    }
                    // Fallback: pick newest non-yanked stable release from PyPI releases map
                    JsonNode releases = root.path("releases");
                    if (releases.isObject()) {
                        String bestStable = null;
                        Iterator<String> fieldNames = releases.fieldNames();
                        while (fieldNames.hasNext()) {
                            String ver = fieldNames.next();
                            JsonNode files = releases.path(ver);
                            if (isStableVersion(ver) && files.isArray() && !files.isEmpty()) {
                                boolean allYanked = true;
                                for (JsonNode file : files) {
                                    if (!file.path("yanked").asBoolean(false)) {
                                        allYanked = false;
                                        break;
                                    }
                                }
                                if (!allYanked && (bestStable == null || isNewerVersion(ver, bestStable))) {
                                    bestStable = ver;
                                }
                            }
                        }
                        if (bestStable != null) {
                            cachedLatestStableVersion = bestStable;
                            return bestStable;
                        }
                    }
                }
            }
        } catch (Exception e) {
            addLog("No se pudo consultar PyPI: " + e.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        if (cachedLatestStableVersion == null) {
            cachedLatestStableVersion = "Desconocida";
        }
        return cachedLatestStableVersion;
    }

    private List<Map<String, Object>> buildPlatformChecks(List<String> extractors, boolean ytDlpOk, boolean curlOk) {
        record PlatformSpec(String name, String prefix, boolean needsCurlCffi, String note) {}
        List<PlatformSpec> specs = List.of(
                new PlatformSpec("YouTube", "youtube", false, "Videos, Shorts, Audio"),
                new PlatformSpec("TikTok", "tiktok", true, "Requiere yt-dlp reciente + curl-cffi"),
                new PlatformSpec("Instagram", "instagram", true, "Reels, Posts (algunos requieren sesión)"),
                new PlatformSpec("Twitter / X", "twitter", false, "Videos y espacios"),
                new PlatformSpec("Facebook", "facebook", false, "Videos y Reels públicos"),
                new PlatformSpec("Twitch", "twitch", false, "Clips y VODs"),
                new PlatformSpec("Reddit", "reddit", false, "Videos con audio"),
                new PlatformSpec("Vimeo", "vimeo", false, "Videos públicos"),
                new PlatformSpec("SoundCloud", "soundcloud", false, "Pistas y playlists"),
                new PlatformSpec("Kick", "kick", true, "Clips y streams (Cloudflare)"),
                new PlatformSpec("Dailymotion", "dailymotion", false, "Videos HD"),
                new PlatformSpec("BiliBili", "bilibili", false, "Videos y audio")
        );

        List<Map<String, Object>> list = new ArrayList<>();
        for (PlatformSpec spec : specs) {
            List<String> matched = new ArrayList<>();
            for (String ext : extractors) {
                String lower = ext.toLowerCase(Locale.ROOT);
                if (lower.equals(spec.prefix) || lower.startsWith(spec.prefix + ":")) {
                    matched.add(ext);
                }
            }
            boolean hasExtractor = ytDlpOk && !matched.isEmpty();
            String status;
            if (!hasExtractor) {
                status = "NO_DISPONIBLE";
            } else if (spec.needsCurlCffi && !curlOk) {
                status = "REQUIERE_CURL_CFFI";
            } else {
                status = "DISPONIBLE";
            }

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", spec.name);
            item.put("status", status);
            item.put("extractorsFound", matched.size());
            item.put("sampleExtractors", matched.size() > 4 ? matched.subList(0, 4) : matched);
            item.put("needsCurlCffi", spec.needsCurlCffi);
            item.put("note", spec.note);
            list.add(item);
        }
        return list;
    }

    private boolean isStableVersion(String version) {
        if (version == null || version.isBlank()) return false;
        String lower = version.toLowerCase(Locale.ROOT);
        return !PRERELEASE_PATTERN.matcher(lower).find();
    }

    private boolean isNewerVersion(String candidate, String current) {
        if (candidate == null || current == null) return false;
        String[] cParts = candidate.replaceAll("[^0-9.]", "").split("\\.");
        String[] curParts = current.replaceAll("[^0-9.]", "").split("\\.");
        int maxLen = Math.max(cParts.length, curParts.length);
        for (int i = 0; i < maxLen; i++) {
            long cVal = parseSegment(i < cParts.length ? cParts[i] : "");
            long curVal = parseSegment(i < curParts.length ? curParts[i] : "");
            if (cVal != curVal) {
                return cVal > curVal;
            }
        }
        return false;
    }

    private long parseSegment(String segment) {
        if (segment == null || segment.isEmpty()) return 0L;
        try {
            return Long.parseLong(segment);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private void addLog(String message) {
        String entry = "[" + LocalDateTime.now().format(TIME_FORMAT) + "] " + message;
        updateLogs.add(0, entry);
        while (updateLogs.size() > MAX_LOG_ENTRIES) {
            updateLogs.remove(updateLogs.size() - 1);
        }
        logger.info(message);
    }

    private String tailLines(String text, int maxLines) {
        if (text == null || text.isBlank()) return "";
        String[] lines = text.trim().split("\\R");
        int start = Math.max(0, lines.length - maxLines);
        return String.join(" | ", Arrays.copyOfRange(lines, start, lines.length));
    }

    private ProcessResult runCommand(List<String> command, int timeoutSeconds) {
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.environment().put("PYTHONIOENCODING", "utf-8");
            pb.environment().put("PYTHONUTF8", "1");
            Process proc = pb.start();

            StringBuilder out = new StringBuilder();
            StringBuilder err = new StringBuilder();
            Thread tOut = new Thread(() -> readStream(proc.getInputStream(), out));
            Thread tErr = new Thread(() -> readStream(proc.getErrorStream(), err));
            tOut.start();
            tErr.start();

            boolean finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                return new ProcessResult(-1, out.toString(), "Tiempo de espera agotado (" + timeoutSeconds + "s)");
            }
            tOut.join(2000);
            tErr.join(2000);
            return new ProcessResult(proc.exitValue(), out.toString(), err.toString());
        } catch (Exception e) {
            return new ProcessResult(-1, "", e.getMessage());
        }
    }

    private void readStream(java.io.InputStream is, StringBuilder sb) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append("\n");
            }
        } catch (Exception ignored) {}
    }

    private record ProcessResult(int exitCode, String stdout, String stderr, String output) {
        ProcessResult(int exitCode, String stdout, String stderr) {
            this(exitCode, stdout, stderr, (stdout + "\n" + stderr).trim());
        }
    }
}

