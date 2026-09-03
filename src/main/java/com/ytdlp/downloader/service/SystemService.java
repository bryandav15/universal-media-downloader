package com.ytdlp.downloader.service;

import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class SystemService {

    public Map<String, String> getAvailableDirectories() {
        Map<String, String> dirs = new LinkedHashMap<>();
        String userHome = System.getProperty("user.home");

        // Standard Windows folders
        Path downloads = Paths.get(userHome, "Downloads");
        Path videos = Paths.get(userHome, "Videos");
        Path desktop = Paths.get(userHome, "Desktop");
        Path music = Paths.get(userHome, "Music");
        Path appDownloads = Paths.get(System.getProperty("user.dir"), "downloads");

        dirs.put("Descargas (Downloads)", downloads.toAbsolutePath().toString());
        dirs.put("Videos", videos.toAbsolutePath().toString());
        dirs.put("Escritorio (Desktop)", desktop.toAbsolutePath().toString());
        dirs.put("Música (Music)", music.toAbsolutePath().toString());
        dirs.put("Carpeta de la App (Local)", appDownloads.toAbsolutePath().toString());

        return dirs;
    }

    public String getDefaultDownloadDirectory() {
        String userHome = System.getProperty("user.home");
        Path downloads = Paths.get(userHome, "Downloads");
        if (Files.exists(downloads) && Files.isDirectory(downloads)) {
            return downloads.toAbsolutePath().toString();
        }
        Path appDownloads = Paths.get(System.getProperty("user.dir"), "downloads");
        ensureDirectory(appDownloads);
        return appDownloads.toAbsolutePath().toString();
    }

    public boolean validateDirectory(String pathStr) {
        if (pathStr == null || pathStr.trim().isEmpty()) {
            return false;
        }
        try {
            Path path = Paths.get(pathStr.trim());
            if (!Files.exists(path)) {
                Files.createDirectories(path);
            }
            return Files.isDirectory(path) && Files.isWritable(path);
        } catch (Exception e) {
            return false;
        }
    }

    public void ensureDirectory(Path path) {
        try {
            if (!Files.exists(path)) {
                Files.createDirectories(path);
            }
        } catch (IOException ignored) {}
    }

    public boolean openInExplorer(String pathStr) {
        if (pathStr == null || pathStr.trim().isEmpty()) return false;
        try {
            File target = new File(pathStr);
            if (!target.exists()) return false;

            if (target.isFile()) {
                new ProcessBuilder("explorer.exe", "/select,", target.getAbsolutePath()).start();
            } else {
                new ProcessBuilder("explorer.exe", target.getAbsolutePath()).start();
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public String browseDirectory() {
        try {
            File scriptFile = new File("browse.py");
            ProcessBuilder pb;
            if (scriptFile.exists()) {
                pb = new ProcessBuilder("python", scriptFile.getAbsolutePath());
            } else {
                pb = new ProcessBuilder("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", "browse.ps1");
            }
            pb.redirectErrorStream(true);
            Process process = pb.start();

            try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(process.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                String line = reader.readLine();
                if (line != null && !line.trim().isEmpty()) {
                    File f = new File(line.trim());
                    if (f.exists() && f.isDirectory()) {
                        return f.getAbsolutePath();
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int z = (63 - Long.numberOfLeadingZeros(bytes)) / 10;
        return String.format("%.1f %sB", (double) bytes / (1L << (z * 10)), " KMGTPE".charAt(z));
    }
}
