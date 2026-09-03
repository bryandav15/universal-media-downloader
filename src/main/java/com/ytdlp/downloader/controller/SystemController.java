package com.ytdlp.downloader.controller;

import com.ytdlp.downloader.service.SystemService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/system")
@CrossOrigin(origins = "*")
public class SystemController {

    @Autowired
    private SystemService systemService;

    @GetMapping("/paths")
    public ResponseEntity<?> getSystemPaths() {
        Map<String, Object> response = new HashMap<>();
        response.put("directories", systemService.getAvailableDirectories());
        response.put("defaultDir", systemService.getDefaultDownloadDirectory());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/validate-dir")
    public ResponseEntity<?> validateDirectory(@RequestBody Map<String, String> request) {
        String path = request.get("path");
        boolean valid = systemService.validateDirectory(path);
        Map<String, Object> response = new HashMap<>();
        response.put("valid", valid);
        response.put("path", path);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/browse-folder")
    public ResponseEntity<?> browseFolder() {
        String selectedPath = systemService.browseDirectory();
        Map<String, Object> response = new HashMap<>();
        if (selectedPath != null && !selectedPath.isEmpty()) {
            response.put("success", true);
            response.put("path", selectedPath);
        } else {
            response.put("success", false);
            response.put("cancelled", true);
        }
        return ResponseEntity.ok(response);
    }

    @PostMapping("/open-folder")
    public ResponseEntity<?> openFolder(@RequestBody Map<String, String> request) {
        String path = request.get("path");
        boolean opened = systemService.openInExplorer(path);
        Map<String, Object> response = new HashMap<>();
        response.put("success", opened);
        return ResponseEntity.ok(response);
    }
}
