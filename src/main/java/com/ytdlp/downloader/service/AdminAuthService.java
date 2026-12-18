package com.ytdlp.downloader.service;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manages encrypted/hashed Admin Panel credentials (PBKDF2-HMAC-SHA256 + random salt)
 * and short-lived session tokens. Passwords are never stored or returned in plaintext.
 */
@Service
public class AdminAuthService {

    private static final Logger logger = LoggerFactory.getLogger(AdminAuthService.class);
    private static final String ALGORITHM_PREFIX = "pbkdf2_sha256";
    private static final String PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int ITERATIONS = 120_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;
    private static final int MIN_PASSWORD_LENGTH = 6;
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCKOUT_DURATION = Duration.ofSeconds(30);
    private static final Duration TOKEN_TTL = Duration.ofHours(2);

    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, Instant> activeTokens = new ConcurrentHashMap<>();
    private final AtomicInteger failedAttempts = new AtomicInteger(0);
    private volatile Instant lockedUntil = null;

    @Value("${vantus.admin.auth-file:config/admin-auth.properties}")
    private String authFilePath;

    @Value("${vantus.admin.password-hash:}")
    private String configuredHashProperty;

    private volatile String storedPasswordHash;

    @PostConstruct
    public void init() {
        loadPasswordHash();
    }

    private synchronized void loadPasswordHash() {
        if (configuredHashProperty != null && !configuredHashProperty.isBlank()) {
            storedPasswordHash = configuredHashProperty.trim();
            return;
        }

        String envPassword = System.getenv("VANTUS_ADMIN_PASSWORD");
        if (envPassword != null && envPassword.length() >= MIN_PASSWORD_LENGTH) {
            storedPasswordHash = hashPassword(envPassword);
            return;
        }

        Path path = Paths.get(authFilePath);
        if (Files.exists(path) && Files.isRegularFile(path)) {
            Properties props = new Properties();
            try (InputStream is = Files.newInputStream(path)) {
                props.load(is);
                String hash = props.getProperty("admin.password.hash", "").trim();
                if (isValidHashFormat(hash)) {
                    storedPasswordHash = hash;
                }
            } catch (IOException e) {
                logger.warn("Could not read admin auth file {}: {}", path, e.getMessage());
            }
        }
    }

    public boolean isPasswordConfigured() {
        return storedPasswordHash != null && isValidHashFormat(storedPasswordHash);
    }

    public Map<String, Object> getAuthStatus(String token) {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("configured", isPasswordConfigured());
        status.put("authenticated", isTokenValid(token));
        status.put("algorithm", "PBKDF2-HMAC-SHA256");
        status.put("iterations", ITERATIONS);
        status.put("lockedSecondsRemaining", getLockedSecondsRemaining());
        return status;
    }

    /**
     * Initializes the admin password on first setup and returns a session token.
     */
    public synchronized AuthResult setupInitialPassword(String password, String confirmPassword) {
        if (isPasswordConfigured()) {
            return AuthResult.error(409, "La contraseña de administrador ya fue configurada.");
        }
        String validationError = validateNewPassword(password, confirmPassword);
        if (validationError != null) {
            return AuthResult.error(400, validationError);
        }

        String hash = hashPassword(password);
        try {
            persistPasswordHash(hash);
            storedPasswordHash = hash;
            String token = issueToken();
            return AuthResult.success(token, "Contraseña de administrador creada y cifrada correctamente.");
        } catch (IOException e) {
            logger.error("Failed to persist admin password hash", e);
            return AuthResult.error(500, "No se pudo guardar la contraseña cifrada en disco.");
        }
    }

    /**
     * Verifies the plaintext password against the salted PBKDF2 hash and issues a session token.
     */
    public AuthResult login(String password) {
        if (!isPasswordConfigured()) {
            return AuthResult.error(400, "Aún no se ha configurado una contraseña de administrador.");
        }

        long lockedRemaining = getLockedSecondsRemaining();
        if (lockedRemaining > 0) {
            return AuthResult.error(429, "Demasiados intentos fallidos. Espera " + lockedRemaining + " segundos antes de reintentar.");
        }

        if (password == null || password.isEmpty()) {
            return AuthResult.error(400, "Ingresa la contraseña de administrador.");
        }

        if (verifyPassword(password, storedPasswordHash)) {
            failedAttempts.set(0);
            lockedUntil = null;
            String token = issueToken();
            return AuthResult.success(token, "Acceso concedido al panel de administración.");
        }

        int attempts = failedAttempts.incrementAndGet();
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            lockedUntil = Instant.now().plus(LOCKOUT_DURATION);
            failedAttempts.set(0);
            return AuthResult.error(429, "Contraseña incorrecta. Panel bloqueado temporalmente por " + LOCKOUT_DURATION.toSeconds() + " segundos.");
        }

        int remaining = MAX_FAILED_ATTEMPTS - attempts;
        return AuthResult.error(401, "Contraseña incorrecta. Intentos restantes antes de bloqueo temporal: " + remaining + ".");
    }

    /**
     * Changes the admin password after verifying the current password.
     */
    public synchronized AuthResult changePassword(String currentPassword, String newPassword, String confirmPassword, String currentToken) {
        if (!isTokenValid(currentToken)) {
            return AuthResult.error(401, "Sesión expirada o no autorizada.");
        }
        if (!isPasswordConfigured()) {
            return AuthResult.error(400, "No hay contraseña configurada.");
        }
        if (currentPassword == null || !verifyPassword(currentPassword, storedPasswordHash)) {
            return AuthResult.error(401, "La contraseña actual es incorrecta.");
        }
        String validationError = validateNewPassword(newPassword, confirmPassword);
        if (validationError != null) {
            return AuthResult.error(400, validationError);
        }

        String newHash = hashPassword(newPassword);
        try {
            persistPasswordHash(newHash);
            storedPasswordHash = newHash;
            activeTokens.clear();
            String freshToken = issueToken();
            return AuthResult.success(freshToken, "Contraseña actualizada y cifrada con nuevo salt correctamente.");
        } catch (IOException e) {
            logger.error("Failed to update admin password hash", e);
            return AuthResult.error(500, "Error al guardar la nueva contraseña cifrada.");
        }
    }

    public boolean isTokenValid(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        Instant expiresAt = activeTokens.get(token.trim());
        if (expiresAt == null) {
            return false;
        }
        if (Instant.now().isAfter(expiresAt)) {
            activeTokens.remove(token.trim());
            return false;
        }
        // Sliding renewal
        activeTokens.put(token.trim(), Instant.now().plus(TOKEN_TTL));
        return true;
    }

    public void logout(String token) {
        if (token != null && !token.isBlank()) {
            activeTokens.remove(token.trim());
        }
    }

    private long getLockedSecondsRemaining() {
        Instant until = lockedUntil;
        if (until == null) return 0;
        long sec = Duration.between(Instant.now(), until).getSeconds();
        if (sec <= 0) {
            lockedUntil = null;
            return 0;
        }
        return sec;
    }

    private String validateNewPassword(String password, String confirmPassword) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            return "La contraseña debe tener al menos " + MIN_PASSWORD_LENGTH + " caracteres.";
        }
        if (password.length() > 128) {
            return "La contraseña no debe exceder 128 caracteres.";
        }
        if (confirmPassword != null && !password.equals(confirmPassword)) {
            return "Las contraseñas no coinciden.";
        }
        return null;
    }

    private String issueToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        activeTokens.put(token, Instant.now().plus(TOKEN_TTL));
        return token;
    }

    public String hashPassword(String rawPassword) {
        byte[] salt = new byte[SALT_BYTES];
        secureRandom.nextBytes(salt);
        byte[] derived = pbkdf2(rawPassword.toCharArray(), salt, ITERATIONS, KEY_BITS);
        return ALGORITHM_PREFIX + "$" + ITERATIONS + "$"
                + Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(derived);
    }

    public boolean verifyPassword(String rawPassword, String encodedHash) {
        if (rawPassword == null || !isValidHashFormat(encodedHash)) {
            return false;
        }
        String[] parts = encodedHash.split("\\$");
        try {
            int iterations = Integer.parseInt(parts[1]);
            byte[] salt = Base64.getDecoder().decode(parts[2]);
            byte[] expectedHash = Base64.getDecoder().decode(parts[3]);
            byte[] actualHash = pbkdf2(rawPassword.toCharArray(), salt, iterations, expectedHash.length * 8);
            return MessageDigest.isEqual(expectedHash, actualHash);
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isValidHashFormat(String hash) {
        if (hash == null || hash.isBlank()) return false;
        String[] parts = hash.split("\\$");
        return parts.length == 4 && ALGORITHM_PREFIX.equals(parts[0]);
    }

    private byte[] pbkdf2(char[] password, byte[] salt, int iterations, int keyBits) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, keyBits);
            SecretKeyFactory skf = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM);
            return skf.generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("PBKDF2WithHmacSHA256 unavailable", e);
        }
    }

    private void persistPasswordHash(String hash) throws IOException {
        Path path = Paths.get(authFilePath).toAbsolutePath();
        Path parent = path.getParent();
        if (parent != null && !Files.exists(parent)) {
            Files.createDirectories(parent);
        }
        Properties props = new Properties();
        props.setProperty("admin.password.hash", hash);
        props.setProperty("admin.password.algorithm", "PBKDF2-HMAC-SHA256");
        props.setProperty("admin.password.updatedAt", Instant.now().toString());
        try (OutputStream os = Files.newOutputStream(path)) {
            props.store(os, new String("VANTUS UMD Encrypted Admin Credentials (PBKDF2-HMAC-SHA256)".getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1));
        }
    }

    public record AuthResult(boolean ok, int httpStatus, String token, String message) {
        static AuthResult success(String token, String message) {
            return new AuthResult(true, 200, token, message);
        }

        static AuthResult error(int httpStatus, String message) {
            return new AuthResult(false, httpStatus, null, message);
        }
    }
}

