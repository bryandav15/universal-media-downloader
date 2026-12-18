package com.ytdlp.downloader.model;

public class DownloadRequest {
    private String url;
    private String formatId; // e.g. "best", "137+140", "audio-mp3", "1080p", "720p"
    private String downloadDir; // Custom target directory
    private boolean audioOnly;
    private String audioFormat = "mp3"; // mp3, m4a, wav, flac
    private String customFilename;

    // Optional rich music metadata & cover art embedding
    private boolean embedMetadata;
    private String trackTitle;
    private String artist;
    private String album;
    private String year;
    private String genre;
    private String coverUrl;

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

    public boolean isEmbedMetadata() { return embedMetadata; }
    public void setEmbedMetadata(boolean embedMetadata) { this.embedMetadata = embedMetadata; }

    public String getTrackTitle() { return trackTitle; }
    public void setTrackTitle(String trackTitle) { this.trackTitle = trackTitle; }

    public String getArtist() { return artist; }
    public void setArtist(String artist) { this.artist = artist; }

    public String getAlbum() { return album; }
    public void setAlbum(String album) { this.album = album; }

    public String getYear() { return year; }
    public void setYear(String year) { this.year = year; }

    public String getGenre() { return genre; }
    public void setGenre(String genre) { this.genre = genre; }

    public String getCoverUrl() { return coverUrl; }
    public void setCoverUrl(String coverUrl) { this.coverUrl = coverUrl; }
}
