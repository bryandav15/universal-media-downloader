package com.ytdlp.downloader.controller;

import com.ytdlp.downloader.service.AdminAuthService;
import com.ytdlp.downloader.service.YtDlpAdminService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@CrossOrigin(origins = "*")
public class AdminController {

    private static final String ADMIN_TOKEN_HEADER = "X-Admin-Token";

    @Autowired
    private YtDlpAdminService adminService;

    @Autowired
    private AdminAuthService authService;

    @GetMapping("/auth/badge")
    public ResponseEntity<Map<String, Object>> getPublicHealthBadge() {
        return ResponseEntity.ok(adminService.getPublicHealthBadge());
    }

    @GetMapping("/auth/status")
    public ResponseEntity<Map<String, Object>> getAuthStatus(
            @RequestHeader(value = ADMIN_TOKEN_HEADER, required = false) String token) {
        return ResponseEntity.ok(authService.getAuthStatus(token));
    }

    @PostMapping("/auth/setup")
    public ResponseEntity<Map<String, Object>> setupPassword(@RequestBody Map<String, String> body) {
        AdminAuthService.AuthResult result = authService.setupInitialPassword(
                body.get("password"),
                body.get("confirmPassword")
        );
        return toAuthResponse(result);
    }

    @PostMapping("/auth/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody Map<String, String> body) {
        AdminAuthService.AuthResult result = authService.login(body.get("password"));
        return toAuthResponse(result);
    }

    @PostMapping("/auth/logout")
    public ResponseEntity<Map<String, Object>> logout(
            @RequestHeader(value = ADMIN_TOKEN_HEADER, required = false) String token) {
        authService.logout(token);
        return ResponseEntity.ok(Map.of("ok", true, "message", "Sesión cerrada correctamente."));
    }

    @PostMapping("/auth/change-password")
    public ResponseEntity<Map<String, Object>> changePassword(
            @RequestHeader(value = ADMIN_TOKEN_HEADER, required = false) String token,
            @RequestBody Map<String, String> body) {
        AdminAuthService.AuthResult result = authService.changePassword(
                body.get("currentPassword"),
                body.get("newPassword"),
                body.get("confirmPassword"),
                token
        );
        return toAuthResponse(result);
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getStatus(
            @RequestHeader(value = ADMIN_TOKEN_HEADER, required = false) String token,
            @RequestParam(defaultValue = "false") boolean refresh) {
        if (!authService.isTokenValid(token)) {
            return unauthorizedResponse();
        }
        return ResponseEntity.ok(adminService.getStatusSnapshot(refresh));
    }

    @PostMapping("/update")
    public ResponseEntity<Map<String, Object>> triggerUpdate(
            @RequestHeader(value = ADMIN_TOKEN_HEADER, required = false) String token,
            @RequestParam(defaultValue = "false") boolean force) {
        if (!authService.isTokenValid(token)) {
            return unauthorizedResponse();
        }
        return ResponseEntity.ok(adminService.checkAndUpdate(force, "Panel Admin"));
    }

    @PostMapping("/auto-update")
    public ResponseEntity<Map<String, Object>> toggleAutoUpdate(
            @RequestHeader(value = ADMIN_TOKEN_HEADER, required = false) String token,
            @RequestBody Map<String, Boolean> body) {
        if (!authService.isTokenValid(token)) {
            return unauthorizedResponse();
        }
        boolean enabled = Boolean.TRUE.equals(body.get("enabled"));
        adminService.setAutoUpdateEnabled(enabled);
        return ResponseEntity.ok(Map.of("autoUpdateEnabled", enabled));
    }

    @GetMapping("/extractors")
    public ResponseEntity<Map<String, Object>> listExtractors(
            @RequestHeader(value = ADMIN_TOKEN_HEADER, required = false) String token,
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "false") boolean refresh,
            @RequestParam(defaultValue = "120") int limit) {
        if (!authService.isTokenValid(token)) {
            return unauthorizedResponse();
        }
        return ResponseEntity.ok(adminService.searchExtractors(q, refresh, limit));
    }

    @PostMapping("/test-url")
    public ResponseEntity<Map<String, Object>> testUrl(
            @RequestHeader(value = ADMIN_TOKEN_HEADER, required = false) String token,
            @RequestBody Map<String, String> body) {
        if (!authService.isTokenValid(token)) {
            return unauthorizedResponse();
        }
        return ResponseEntity.ok(adminService.testSiteUrl(body.get("url")));
    }

    private ResponseEntity<Map<String, Object>> unauthorizedResponse() {
        return ResponseEntity.status(401).body(Map.of(
                "error", "Acceso no autorizado. Inicia sesión en el panel de administración.",
                "unauthorized", true
        ));
    }

    private ResponseEntity<Map<String, Object>> toAuthResponse(AdminAuthService.AuthResult result) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", result.ok());
        body.put("message", result.message());
        if (result.token() != null) {
            body.put("token", result.token());
        }
        if (!result.ok()) {
            body.put("error", result.message());
        }
        return ResponseEntity.status(result.httpStatus()).body(body);
    }
}
