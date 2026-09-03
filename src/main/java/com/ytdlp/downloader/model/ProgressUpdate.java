package com.ytdlp.downloader.model;

public class ProgressUpdate {
    private String taskId;
    private String status; // "QUEUED", "DOWNLOADING", "EXTRACTING", "MERGING", "COMPLETED", "ERROR"
    private double percent;
    private String speed;
    private String eta;
    private String totalSize;
    private String downloadedSize;
    private String filename;
    private String filePath;
    private String message;
    private String error;

    public ProgressUpdate() {}

    public ProgressUpdate(String taskId, String status, String message) {
        this.taskId = taskId;
        this.status = status;
        this.message = message;
    }

    public String getTaskId() { return taskId; }
    public void setTaskId(String taskId) { this.taskId = taskId; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public double getPercent() { return percent; }
    public void setPercent(double percent) { this.percent = percent; }

    public String getSpeed() { return speed; }
    public void setSpeed(String speed) { this.speed = speed; }

    public String getEta() { return eta; }
    public void setEta(String eta) { this.eta = eta; }

    public String getTotalSize() { return totalSize; }
    public void setTotalSize(String totalSize) { this.totalSize = totalSize; }

    public String getDownloadedSize() { return downloadedSize; }
    public void setDownloadedSize(String downloadedSize) { this.downloadedSize = downloadedSize; }

    public String getFilename() { return filename; }
    public void setFilename(String filename) { this.filename = filename; }

    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }

    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
}
