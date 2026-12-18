package com.ytdlp.downloader.service;

import com.ytdlp.downloader.model.DownloadRequest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class YtDlpServiceTest {

    @Test
    void youtubeDownloadCommandIncludesJsRuntimeEjsAndRetryFlags() {
        YtDlpService service = new YtDlpService();
        service.init();

        DownloadRequest req = new DownloadRequest();
        req.setUrl("https://www.youtube.com/watch?v=VQiyRBGCt3w");
        req.setFormatId("best");

        List<String> cmd = service.buildDownloadCommand(req, "downloads", false, false);

        assertTrue(cmd.contains("--js-runtimes"), "Should configure yt-dlp JS runtimes");
        assertTrue(cmd.contains("--remote-components"), "Should enable remote EJS solver");
        assertTrue(cmd.contains("ejs:github"), "Should pass ejs:github remote component");
        assertTrue(cmd.contains("--retries"), "Should include retry count for long videos");
        assertTrue(cmd.contains("--fragment-retries"), "Should include fragment retries");
        assertFalse(cmd.contains("--extractor-args"), "Primary attempt should use default yt-dlp clients");

        List<String> fallbackCmd = service.buildDownloadCommand(req, "downloads", true, false);
        int extIdx = fallbackCmd.indexOf("--extractor-args");
        assertTrue(extIdx >= 0, "Fallback attempt should set youtube:player_client");
        assertTrue(fallbackCmd.get(extIdx + 1).contains("tv_samsung"), "Fallback should include tv_samsung");
    }

    @Test
    void nonYoutubeUrlDoesNotForceYoutubeClientArgs() {
        YtDlpService service = new YtDlpService();
        DownloadRequest req = new DownloadRequest();
        req.setUrl("https://vimeo.com/123456");
        req.setFormatId("best");

        List<String> cmd = service.buildDownloadCommand(req, "downloads", true, false);
        assertFalse(cmd.contains("--js-runtimes"));
        assertFalse(cmd.contains("--extractor-args"));
    }

    @Test
    void retryableErrorDetectsHttp403AndForbidden() {
        YtDlpService service = new YtDlpService();
        assertTrue(service.isRetryableYouTubeDownloadError("ERROR: unable to download video data: HTTP Error 403: Forbidden"));
        assertTrue(service.isRetryableYouTubeDownloadError("HTTP Error 403: Forbidden"));
        assertTrue(service.isRetryableYouTubeDownloadError("ERROR: Requested format is not available"));
        assertFalse(service.isRetryableYouTubeDownloadError("ERROR: Private video"));
    }
}

