package com.ytdlp.downloader.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ytdlp.downloader.model.MusicSearchResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Searches songs via yt-dlp (YouTube search) and enriches track metadata
 * (artist, album, year, genre, high-res square cover art) from the public iTunes Search API.
 */
@Service
public class MusicSearchService {

    private static final Logger logger = LoggerFactory.getLogger(MusicSearchService.class);
    private static final Pattern TITLE_NOISE = Pattern.compile(
            "\\s*[\\[(](?:official\\s*(?:music\\s*)?video|official\\s*audio|lyric(?:s)?\\s*video|audio|hd|4k|hq|mv|video\\s*oficial|letra|remaster(?:ed)?|live)[^\\])]*[\\])]",
            Pattern.CASE_INSENSITIVE
    );

    private final ObjectMapper objectMapper = new ObjectMapper();

    public Map<String, Object> searchSongs(String query) throws Exception {
        if (query == null || query.trim().isEmpty()) {
            throw new IllegalArgumentException("Ingresa el nombre de una canción o artista para buscar.");
        }
        String cleanQuery = query.trim();

        CompletableFuture<List<YouTubeCandidate>> ytFuture = CompletableFuture.supplyAsync(() -> searchYouTube(cleanQuery));
        CompletableFuture<List<ItunesTrack>> itunesFuture = CompletableFuture.supplyAsync(() -> searchItunes(cleanQuery));

        List<YouTubeCandidate> ytCandidates = ytFuture.get(35, TimeUnit.SECONDS);
        List<ItunesTrack> itunesTracks = Collections.emptyList();
        try {
            itunesTracks = itunesFuture.get(10, TimeUnit.SECONDS);
        } catch (Exception ignored) {}

        List<MusicSearchResult> results = new ArrayList<>();

        if (!ytCandidates.isEmpty()) {
            for (YouTubeCandidate yt : ytCandidates) {
                MusicSearchResult item = new MusicSearchResult();
                item.setId(yt.id);
                item.setYoutubeUrl(yt.url);
                item.setYoutubeTitle(yt.title);
                item.setChannel(yt.channel);
                item.setDuration(yt.duration);
                item.setDurationFormatted(formatDuration(yt.duration));

                ItunesTrack matched = findBestItunesMatch(yt.title, yt.channel, itunesTracks);
                if (matched != null) {
                    item.setTitle(matched.title);
                    item.setArtist(matched.artist);
                    item.setAlbum(matched.album);
                    item.setYear(matched.year);
                    item.setGenre(matched.genre);
                    item.setCoverUrl(!matched.coverUrl.isBlank() ? matched.coverUrl : yt.thumbnail);
                    item.setMetadataMatched(true);
                    item.setSourceLabel("iTunes + YouTube");
                } else {
                    ParsedTitle parsed = parseArtistAndTitle(yt.title, yt.channel);
                    item.setTitle(parsed.title);
                    item.setArtist(parsed.artist);
                    item.setAlbum("Single / YouTube");
                    item.setYear("");
                    item.setGenre("Música");
                    item.setCoverUrl(yt.thumbnail);
                    item.setMetadataMatched(false);
                    item.setSourceLabel("YouTube");
                }
                results.add(item);
            }
        } else if (!itunesTracks.isEmpty()) {
            // Fallback if YouTube search returned nothing but iTunes found tracks
            for (ItunesTrack track : itunesTracks) {
                MusicSearchResult item = new MusicSearchResult();
                item.setId("itunes-" + track.trackId);
                item.setTitle(track.title);
                item.setArtist(track.artist);
                item.setAlbum(track.album);
                item.setYear(track.year);
                item.setGenre(track.genre);
                item.setDuration(track.durationSec);
                item.setDurationFormatted(formatDuration(track.durationSec));
                item.setCoverUrl(track.coverUrl);
                item.setYoutubeUrl("ytsearch1:" + track.artist + " " + track.title + " audio");
                item.setYoutubeTitle(track.artist + " - " + track.title);
                item.setChannel(track.artist);
                item.setMetadataMatched(true);
                item.setSourceLabel("iTunes (Auto-búsqueda)");
                results.add(item);
            }
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("query", cleanQuery);
        response.put("count", results.size());
        response.put("itunesEnriched", !itunesTracks.isEmpty());
        response.put("results", results);
        return response;
    }

    private List<YouTubeCandidate> searchYouTube(String query) {
        List<YouTubeCandidate> list = new ArrayList<>();
        try {
            List<String> command = List.of(
                    "python", "-m", "yt_dlp",
                    "--flat-playlist",
                    "--no-warnings",
                    "-J",
                    "ytsearch10:" + query
            );
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.environment().put("PYTHONIOENCODING", "utf-8");
            pb.environment().put("PYTHONUTF8", "1");
            Process proc = pb.start();

            StringBuilder out = new StringBuilder();
            Thread tOut = new Thread(() -> {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                    char[] buf = new char[8192];
                    int n;
                    while ((n = br.read(buf, 0, buf.length)) != -1) {
                        out.append(buf, 0, n);
                    }
                } catch (Exception ignored) {}
            });
            tOut.start();

            boolean finished = proc.waitFor(28, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                return list;
            }
            tOut.join(2000);

            String raw = out.toString().trim();
            if (raw.isEmpty()) return list;

            JsonNode root = objectMapper.readTree(raw);
            JsonNode entries = root.path("entries");
            if (!entries.isArray()) return list;

            for (JsonNode e : entries) {
                if (e == null || e.isNull()) continue;
                String id = e.path("id").asText("");
                String url = e.path("url").asText("");
                if (url.isBlank() && !id.isBlank()) {
                    url = "https://www.youtube.com/watch?v=" + id;
                } else if (!url.startsWith("http") && !id.isBlank()) {
                    url = "https://www.youtube.com/watch?v=" + id;
                }
                if (url.isBlank()) continue;

                String title = e.path("title").asText("Canción sin título");
                String channel = e.path("uploader").asText(e.path("channel").asText("Artista desconocido"));
                long duration = e.path("duration").asLong(0);

                String thumb = "";
                JsonNode thumbs = e.path("thumbnails");
                if (thumbs.isArray() && !thumbs.isEmpty()) {
                    thumb = thumbs.get(thumbs.size() - 1).path("url").asText("");
                }
                if (thumb.isBlank()) {
                    thumb = e.path("thumbnail").asText("");
                }
                if (thumb.isBlank() && !id.isBlank()) {
                    thumb = "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg";
                }

                list.add(new YouTubeCandidate(id, url, title, channel, duration, thumb));
            }
        } catch (Exception ex) {
            logger.warn("YouTube search failed for query '{}': {}", query, ex.getMessage());
        }
        return list;
    }

    private List<ItunesTrack> searchItunes(String query) {
        List<ItunesTrack> tracks = new ArrayList<>();
        HttpURLConnection conn = null;
        try {
            String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
            String endpoint = "https://itunes.apple.com/search?term=" + encoded + "&media=music&entity=song&limit=10";
            conn = (HttpURLConnection) new URL(endpoint).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(6_000);
            conn.setReadTimeout(6_000);
            conn.setRequestProperty("Accept", "application/json");
            if (conn.getResponseCode() == 200) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) {
                        sb.append(line);
                    }
                    JsonNode root = objectMapper.readTree(sb.toString());
                    JsonNode results = root.path("results");
                    if (results.isArray()) {
                        for (JsonNode r : results) {
                            String trackId = r.path("trackId").asText("");
                            String trackName = r.path("trackName").asText("");
                            String artistName = r.path("artistName").asText("");
                            if (trackName.isBlank() || artistName.isBlank()) continue;

                            String album = r.path("collectionName").asText("");
                            String releaseDate = r.path("releaseDate").asText("");
                            String year = releaseDate.length() >= 4 ? releaseDate.substring(0, 4) : "";
                            String genre = r.path("primaryGenreName").asText("Música");
                            long durationSec = r.path("trackTimeMillis").asLong(0) / 1000L;
                            String artwork = r.path("artworkUrl100").asText("");
                            if (!artwork.isBlank()) {
                                artwork = artwork.replace("100x100bb", "600x600bb");
                            }
                            tracks.add(new ItunesTrack(trackId, trackName, artistName, album, year, genre, durationSec, artwork));
                        }
                    }
                }
            }
        } catch (Exception e) {
            logger.debug("iTunes metadata search unavailable: {}", e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
        return tracks;
    }

    ItunesTrack findBestItunesMatch(String ytTitle, String ytChannel, List<ItunesTrack> candidates) {
        if (candidates == null || candidates.isEmpty()) return null;
        Set<String> ytTokens = tokenize(ytTitle + " " + ytChannel);
        if (ytTokens.isEmpty()) return null;

        ItunesTrack best = null;
        double bestScore = 0.0;

        for (ItunesTrack track : candidates) {
            Set<String> trackTitleTokens = tokenize(track.title);
            Set<String> trackArtistTokens = tokenize(track.artist);
            if (trackTitleTokens.isEmpty()) continue;

            long titleMatches = trackTitleTokens.stream().filter(ytTokens::contains).count();
            long artistMatches = trackArtistTokens.stream().filter(ytTokens::contains).count();

            double titleRatio = (double) titleMatches / trackTitleTokens.size();
            double artistRatio = trackArtistTokens.isEmpty() ? 0.0 : (double) artistMatches / trackArtistTokens.size();
            double score = (titleRatio * 0.65) + (artistRatio * 0.35);

            if (titleRatio >= 0.5 && (artistRatio >= 0.5 || titleRatio >= 0.85) && score > bestScore) {
                bestScore = score;
                best = track;
            }
        }
        return best;
    }

    ParsedTitle parseArtistAndTitle(String rawTitle, String fallbackChannel) {
        String cleaned = TITLE_NOISE.matcher(rawTitle == null ? "" : rawTitle).replaceAll("").trim();
        cleaned = cleaned.replaceAll("\\s{2,}", " ");

        int dashIdx = cleaned.indexOf(" - ");
        if (dashIdx > 0 && dashIdx < cleaned.length() - 3) {
            String artist = cleaned.substring(0, dashIdx).trim();
            String title = cleaned.substring(dashIdx + 3).trim();
            if (!artist.isEmpty() && !title.isEmpty()) {
                return new ParsedTitle(artist, title);
            }
        }

        String channel = (fallbackChannel == null || fallbackChannel.isBlank())
                ? "Artista Desconocido"
                : fallbackChannel.replaceAll("\\s*-\\s*Topic$", "").trim();
        return new ParsedTitle(channel, cleaned.isEmpty() ? rawTitle : cleaned);
    }

    private Set<String> tokenize(String text) {
        if (text == null || text.isBlank()) return Collections.emptySet();
        String norm = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s]", " ");
        Set<String> tokens = new HashSet<>();
        for (String w : norm.split("\\s+")) {
            if (w.length() >= 2 && !Set.of("official", "video", "audio", "lyrics", "hd", "4k", "ft", "feat").contains(w)) {
                tokens.add(w);
            }
        }
        return tokens;
    }

    private String formatDuration(long totalSeconds) {
        if (totalSeconds <= 0) return "--:--";
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format("%02d:%02d", minutes, seconds);
    }

    private record YouTubeCandidate(String id, String url, String title, String channel, long duration, String thumbnail) {}
    record ItunesTrack(String trackId, String title, String artist, String album, String year, String genre, long durationSec, String coverUrl) {}
    record ParsedTitle(String artist, String title) {}
}

