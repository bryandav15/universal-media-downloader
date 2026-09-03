package com.ytdlp.downloader.model;

public class DownloadRequest {
    private String url;
    private String formatId; // e.g. "best", "137+140", "audio-mp3", "1080p", "720p"
    private String downloadDir; // Custom target directory
    private boolean audioOnly;
    private String audioFormat = "mp3"; // mp3, m4a, wav, flac
    private String customFilename;

    public DownloadRequest() {}

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }

    public String getFormatId() { return formatId; }
    public void setFormatId(String formatId) { this.formatId = formatId; }

    public String getDownloadDir() { return downloadDir; }
    public void setDownloadDir(String downloadDir) { this.downloadDir = downloadDir; }

    public boolean isAudioOnly() { return audioOnly; }
    public void setAudioOnly(boolean audioOnly) { this.audioOnly = audioOnly; }

    public String getAudioFormat() { return audioFormat; }
    public void setAudioFormat(String audioFormat) { this.audioFormat = audioFormat; }

    public String getCustomFilename() { return customFilename; }
    public void setCustomFilename(String customFilename) { this.customFilename = customFilename; }
}
