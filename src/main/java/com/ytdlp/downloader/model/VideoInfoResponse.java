package com.ytdlp.downloader.model;

import java.util.ArrayList;
import java.util.List;

public class VideoInfoResponse {
    private String id;
    private String title;
    private String thumbnail;
    private Long duration;
    private String durationFormatted;
    private String uploader;
    private String extractor;
    private String webpageUrl;
    private List<FormatInfo> videoFormats = new ArrayList<>();
    private List<FormatInfo> audioFormats = new ArrayList<>();
    private List<QuickOption> quickOptions = new ArrayList<>();

    public VideoInfoResponse() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getThumbnail() { return thumbnail; }
    public void setThumbnail(String thumbnail) { this.thumbnail = thumbnail; }

    public Long getDuration() { return duration; }
    public void setDuration(Long duration) { this.duration = duration; }

    public String getDurationFormatted() { return durationFormatted; }
    public void setDurationFormatted(String durationFormatted) { this.durationFormatted = durationFormatted; }

    public String getUploader() { return uploader; }
    public void setUploader(String uploader) { this.uploader = uploader; }

    public String getExtractor() { return extractor; }
    public void setExtractor(String extractor) { this.extractor = extractor; }

    public String getWebpageUrl() { return webpageUrl; }
    public void setWebpageUrl(String webpageUrl) { this.webpageUrl = webpageUrl; }

    public List<FormatInfo> getVideoFormats() { return videoFormats; }
    public void setVideoFormats(List<FormatInfo> videoFormats) { this.videoFormats = videoFormats; }

    public List<FormatInfo> getAudioFormats() { return audioFormats; }
    public void setAudioFormats(List<FormatInfo> audioFormats) { this.audioFormats = audioFormats; }

    public List<QuickOption> getQuickOptions() { return quickOptions; }
    public void setQuickOptions(List<QuickOption> quickOptions) { this.quickOptions = quickOptions; }
}
