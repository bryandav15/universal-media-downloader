package com.ytdlp.downloader.model;

public class QuickOption {
    private String label;
    private String formatId;
    private String resolution;
    private String ext;
    private String description;
    private boolean audioOnly;
    private String badge;

    public QuickOption() {}

    public QuickOption(String label, String formatId, String resolution, String ext, String description, boolean audioOnly, String badge) {
        this.label = label;
        this.formatId = formatId;
        this.resolution = resolution;
        this.ext = ext;
        this.description = description;
        this.audioOnly = audioOnly;
        this.badge = badge;
    }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public String getFormatId() { return formatId; }
    public void setFormatId(String formatId) { this.formatId = formatId; }

    public String getResolution() { return resolution; }
    public void setResolution(String resolution) { this.resolution = resolution; }

    public String getExt() { return ext; }
    public void setExt(String ext) { this.ext = ext; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public boolean isAudioOnly() { return audioOnly; }
    public void setAudioOnly(boolean audioOnly) { this.audioOnly = audioOnly; }

    public String getBadge() { return badge; }
    public void setBadge(String badge) { this.badge = badge; }
}
