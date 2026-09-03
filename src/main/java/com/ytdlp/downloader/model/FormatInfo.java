package com.ytdlp.downloader.model;

public class FormatInfo {
    private String formatId;
    private String ext;
    private String resolution;
    private Integer width;
    private Integer height;
    private Double fps;
    private String vcodec;
    private String acodec;
    private Long filesize;
    private String filesizeFormatted;
    private Double tbr;
    private String formatNote;
    private String type; // "video_audio", "video_only", "audio_only"
    private boolean isBest;

    public FormatInfo() {}

    public String getFormatId() { return formatId; }
    public void setFormatId(String formatId) { this.formatId = formatId; }

    public String getExt() { return ext; }
    public void setExt(String ext) { this.ext = ext; }

    public String getResolution() { return resolution; }
    public void setResolution(String resolution) { this.resolution = resolution; }

    public Integer getWidth() { return width; }
    public void setWidth(Integer width) { this.width = width; }

    public Integer getHeight() { return height; }
    public void setHeight(Integer height) { this.height = height; }

    public Double getFps() { return fps; }
    public void setFps(Double fps) { this.fps = fps; }

    public String getVcodec() { return vcodec; }
    public void setVcodec(String vcodec) { this.vcodec = vcodec; }

    public String getAcodec() { return acodec; }
    public void setAcodec(String acodec) { this.acodec = acodec; }

    public Long getFilesize() { return filesize; }
    public void setFilesize(Long filesize) { this.filesize = filesize; }

    public String getFilesizeFormatted() { return filesizeFormatted; }
    public void setFilesizeFormatted(String filesizeFormatted) { this.filesizeFormatted = filesizeFormatted; }

    public Double getTbr() { return tbr; }
    public void setTbr(Double tbr) { this.tbr = tbr; }

    public String getFormatNote() { return formatNote; }
    public void setFormatNote(String formatNote) { this.formatNote = formatNote; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public boolean isBest() { return isBest; }
    public void setBest(boolean best) { isBest = best; }
}
