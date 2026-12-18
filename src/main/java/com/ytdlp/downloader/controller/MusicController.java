package com.ytdlp.downloader.controller;

import com.ytdlp.downloader.service.MusicSearchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.Map;

@RestController
@RequestMapping("/api/music")
@CrossOrigin(origins = "*")
public class MusicController {

    @Autowired
    private MusicSearchService musicSearchService;

    @GetMapping("/search")
    public ResponseEntity<?> searchSongs(@RequestParam(defaultValue = "") String q) {
        if (q == null || q.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(Collections.singletonMap("error", "Ingresa el nombre de una canción o artista."));
        }
        try {
            return ResponseEntity.ok(musicSearchService.searchSongs(q.trim()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Collections.singletonMap("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(Collections.singletonMap("error", "Error al buscar canciones: " + e.getMessage()));
        }
    }

    @PostMapping("/search")
    public ResponseEntity<?> searchSongsPost(@RequestBody Map<String, String> body) {
        String q = body != null ? body.get("query") : "";
        return searchSongs(q);
    }
}

