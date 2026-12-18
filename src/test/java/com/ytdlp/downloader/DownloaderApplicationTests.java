package com.ytdlp.downloader;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ytdlp.downloader.service.AdminAuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class DownloaderApplicationTests {

	private static Path tempAuthFile;

	@DynamicPropertySource
	static void overrideProperties(DynamicPropertyRegistry registry) throws Exception {
		Path tempDir = Files.createTempDirectory("vantus-auth-test-");
		tempAuthFile = tempDir.resolve("admin-auth.properties");
		registry.add("vantus.admin.auth-file", () -> tempAuthFile.toAbsolutePath().toString());
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private AdminAuthService adminAuthService;

	private final ObjectMapper objectMapper = new ObjectMapper();

	@Test
	void contextLoads() {
	}

	@Test
	void indexAndThemesAreServedWithGoogleColorsAndNoGradients() throws Exception {
		mockMvc.perform(get("/index.html"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("data-theme=\"google\"")))
				.andExpect(content().string(containsString("google-color-strip")))
				.andExpect(content().string(containsString("mode-btn-music")))
				.andExpect(content().string(containsString("admin-auth-gate")))
				.andExpect(content().string(containsString("css/themes.css")))
				.andExpect(content().string(containsString("css/styles.css")));

		MvcResult cssRes = mockMvc.perform(get("/css/themes.css"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("html[data-theme=\"google\"]")))
				.andExpect(content().string(containsString("#4285f4")))
				.andExpect(content().string(containsString("#ea4335")))
				.andExpect(content().string(containsString("#fbbc05")))
				.andExpect(content().string(containsString("#34a853")))
				.andExpect(content().string(containsString("html[data-theme=\"bw\"]")))
				.andReturn();

		String cssBody = cssRes.getResponse().getContentAsString();
		assertFalse(cssBody.contains("linear-gradient"), "themes.css must not use linear-gradient");
		assertFalse(cssBody.contains("radial-gradient"), "themes.css must not use radial-gradient");
	}

	@Test
	void adminAuthProtectsEndpointsAndStoresEncryptedHash() throws Exception {
		// 1. Protected endpoints reject unauthenticated requests
		mockMvc.perform(get("/api/admin/status"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.unauthorized", is(true)));

		mockMvc.perform(get("/api/admin/extractors"))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(post("/api/admin/auto-update")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"enabled\":false}"))
				.andExpect(status().isUnauthorized());

		// 2. Public health badge works without authentication
		mockMvc.perform(get("/api/admin/auth/badge"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ytDlpInstalled", notNullValue()));

		// 3. Initial setup stores PBKDF2 hash (not plaintext) and returns token
		String initialPass = "VantusSecret2026!";
		MvcResult setupRes = mockMvc.perform(post("/api/admin/auth/setup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"password\":\"" + initialPass + "\",\"confirmPassword\":\"" + initialPass + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok", is(true)))
				.andExpect(jsonPath("$.token", not(emptyOrNullString())))
				.andReturn();

		JsonNode setupJson = objectMapper.readTree(setupRes.getResponse().getContentAsString());
		String token = setupJson.path("token").asText();

		assertTrue(Files.exists(tempAuthFile), "Encrypted auth file should be persisted");
		String persistedContent = Files.readString(tempAuthFile);
		assertTrue(persistedContent.contains("pbkdf2_sha256$120000$"), "Password must be hashed with PBKDF2-SHA256");
		assertFalse(persistedContent.contains(initialPass), "Plaintext password must never be stored");

		// 4. Authenticated access succeeds
		mockMvc.perform(get("/api/admin/status")
						.header("X-Admin-Token", token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ytDlpVersion", notNullValue()))
				.andExpect(jsonPath("$.cronSchedule", notNullValue()))
				.andExpect(jsonPath("$.platforms", isA(java.util.List.class)))
				.andExpect(jsonPath("$.extractorCount", greaterThan(0)));

		mockMvc.perform(get("/api/admin/extractors")
						.header("X-Admin-Token", token)
						.param("q", "youtube"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalExtractors", greaterThan(0)))
				.andExpect(jsonPath("$.totalMatches", greaterThan(0)))
				.andExpect(jsonPath("$.items", hasItem(containsStringIgnoringCase("youtube"))));

		mockMvc.perform(post("/api/admin/auto-update")
						.header("X-Admin-Token", token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"enabled\":false}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.autoUpdateEnabled", is(false)));

		mockMvc.perform(post("/api/admin/auto-update")
						.header("X-Admin-Token", token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"enabled\":true}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.autoUpdateEnabled", is(true)));

		mockMvc.perform(post("/api/admin/test-url")
						.header("X-Admin-Token", token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"url\":\"\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok", is(false)))
				.andExpect(jsonPath("$.error", not(emptyOrNullString())));

		// 5. Wrong password is rejected
		mockMvc.perform(post("/api/admin/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"password\":\"WrongPassword123\"}"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.ok", is(false)));

		// 6. Change password rotates token and works with new password
		String updatedPass = "NewVantusPass99!";
		MvcResult changeRes = mockMvc.perform(post("/api/admin/auth/change-password")
						.header("X-Admin-Token", token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"currentPassword\":\"" + initialPass + "\",\"newPassword\":\"" + updatedPass + "\",\"confirmPassword\":\"" + updatedPass + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok", is(true)))
				.andExpect(jsonPath("$.token", not(emptyOrNullString())))
				.andReturn();

		String newToken = objectMapper.readTree(changeRes.getResponse().getContentAsString()).path("token").asText();

		// Old token invalidated after password change
		mockMvc.perform(get("/api/admin/status")
						.header("X-Admin-Token", token))
				.andExpect(status().isUnauthorized());

		// Login with new password succeeds
		mockMvc.perform(post("/api/admin/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"password\":\"" + updatedPass + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ok", is(true)));

		// Logout invalidates token
		mockMvc.perform(post("/api/admin/auth/logout")
						.header("X-Admin-Token", newToken))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/admin/status")
						.header("X-Admin-Token", newToken))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void musicSearchRejectsBlankQuery() throws Exception {
		mockMvc.perform(get("/api/music/search").param("q", "   "))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error", not(emptyOrNullString())));
	}

	@Test
	void passwordHasherGeneratesUniqueSalts() {
		String h1 = adminAuthService.hashPassword("SamePass123");
		String h2 = adminAuthService.hashPassword("SamePass123");
		assertNotEquals(h1, h2);
		assertTrue(adminAuthService.verifyPassword("SamePass123", h1));
		assertTrue(adminAuthService.verifyPassword("SamePass123", h2));
		assertFalse(adminAuthService.verifyPassword("OtherPass123", h1));
	}
}
