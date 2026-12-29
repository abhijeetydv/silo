package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class AuthM4SecurityTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private MockMvc mockMvc;
    private RoleEntity adminRole;
    private RoleEntity backendRole;
    private User adminOne;
    private User adminTwo;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        conversationRepository.deleteAll();
        documentRepository.deleteAll();
        userRepository.deleteAll();

        adminRole = roleRepository.findByNameIgnoreCase("ADMIN").orElseThrow();
        backendRole = roleRepository.findByNameIgnoreCase("BACKEND").orElseThrow();

        adminOne = userRepository.saveAndFlush(User.builder()
                .name("Admin One")
                .email("admin1@silo.dev")
                .password(passwordEncoder.encode("AdminPass#123"))
                .role(adminRole)
                .active(true)
                .mustChangePassword(false)
                .tokenVersion(0)
                .build());

        adminTwo = userRepository.saveAndFlush(User.builder()
                .name("Admin Two")
                .email("admin2@silo.dev")
                .password(passwordEncoder.encode("AdminPass#456"))
                .role(adminRole)
                .active(true)
                .mustChangePassword(false)
                .tokenVersion(0)
                .build());
    }

    @Test
    void temporaryPasswordLifecycleEnforcesRestrictedSessionAndInvalidatesOldTokens() throws Exception {
        String adminJwt = jwtService.generateToken(adminOne.getEmail(), "ADMIN", adminOne.getTokenVersion());

        // 1. Admin creates user without supplying password; temp password returned once
        String createBody = mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Dev User\",\"email\":\"dev@silo.dev\",\"role\":\"BACKEND\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.mustChangePassword").value(true))
                .andExpect(jsonPath("$.user.tempPasswordExpiresAt").isNotEmpty())
                .andExpect(jsonPath("$.temporaryPassword").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        String tempPassword = JsonPath.read(createBody, "$.temporaryPassword");
        Long devId = ((Number) JsonPath.read(createBody, "$.user.id")).longValue();

        // 2. Listing/detail endpoints must never expose temporaryPassword
        mockMvc.perform(get("/api/admin/users")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(tempPassword))))
                .andExpect(content().string(not(containsString("temporaryPassword"))));

        mockMvc.perform(get("/api/admin/users/" + devId)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(tempPassword))))
                .andExpect(content().string(not(containsString("temporaryPassword"))));

        // 3. Login with temp password before expiry returns restricted JWT and mustChangePassword=true
        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"dev@silo.dev\",\"password\":\"" + tempPassword + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        String restrictedJwt = JsonPath.read(loginBody, "$.token");

        // 4. Restricted JWT is blocked on all protected endpoints and path variations
        mockMvc.perform(get("/api/docs").header("Authorization", "Bearer " + restrictedJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/conversations").header("Authorization", "Bearer " + restrictedJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/chat")
                        .header("Authorization", "Bearer " + restrictedJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"hello\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + restrictedJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/auth/change-password").header("Authorization", "Bearer " + restrictedJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/auth/change-password/").header("Authorization", "Bearer " + restrictedJwt))
                .andExpect(status().isForbidden());

        // Even an unrestricted-looking forged claim token is rejected because persisted User state is authoritative
        String forgedUnrestrictedJwt = jwtService.generateToken("dev@silo.dev", "BACKEND", 0, false);
        mockMvc.perform(get("/api/docs").header("Authorization", "Bearer " + forgedUnrestrictedJwt))
                .andExpect(status().isUnauthorized());

        // 5. Change password rejects reuse of temp password and policy violations
        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + restrictedJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + tempPassword + "\",\"newPassword\":\"" + tempPassword + "\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + restrictedJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + tempPassword + "\",\"newPassword\":\"weakpass\"}"))
                .andExpect(status().isBadRequest());

        // 6. Valid password change returns fresh unrestricted JWT and invalidates restricted JWT
        String changeBody = mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + restrictedJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + tempPassword + "\",\"newPassword\":\"NewStrong#2026\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        String normalJwt = JsonPath.read(changeBody, "$.token");
        assertNotEquals(restrictedJwt, normalJwt);

        User updated = userRepository.findById(devId).orElseThrow();
        assertFalse(updated.isMustChangePassword());
        assertNull(updated.getTempPasswordExpiresAt());
        assertEquals(1, updated.getTokenVersion());

        // Old restricted JWT is now rejected (401)
        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + restrictedJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"NewStrong#2026\",\"newPassword\":\"Another#2026\"}"))
                .andExpect(status().isUnauthorized());

        // New unrestricted JWT works on normal endpoints
        mockMvc.perform(get("/api/docs").header("Authorization", "Bearer " + normalJwt))
                .andExpect(status().isOk());
    }

    @Test
    void expiredTempPasswordAndInactiveAccountsAreRejected() throws Exception {
        User expiredUser = userRepository.saveAndFlush(User.builder()
                .name("Expired User")
                .email("expired@silo.dev")
                .password(passwordEncoder.encode("TempPass#123456"))
                .role(backendRole)
                .active(true)
                .mustChangePassword(true)
                .tempPasswordExpiresAt(Instant.now().minus(1, ChronoUnit.MINUTES))
                .tokenVersion(0)
                .build());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"expired@silo.dev\",\"password\":\"TempPass#123456\"}"))
                .andExpect(status().isForbidden());

        // Existing restricted JWT issued before expiry cannot change password after expiry
        String restrictedJwt = jwtService.generateToken(expiredUser.getEmail(), "BACKEND", 0, true);
        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + restrictedJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"TempPass#123456\",\"newPassword\":\"NewStrong#2026\"}"))
                .andExpect(status().isForbidden());

        // Inactive user with valid non-expired temp password is still rejected
        userRepository.saveAndFlush(User.builder()
                .name("Inactive Temp")
                .email("inactive@silo.dev")
                .password(passwordEncoder.encode("TempPass#123456"))
                .role(backendRole)
                .active(false)
                .mustChangePassword(true)
                .tempPasswordExpiresAt(Instant.now().plus(24, ChronoUnit.HOURS))
                .tokenVersion(0)
                .build());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"inactive@silo.dev\",\"password\":\"TempPass#123456\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminResetPasswordPermitsOtherAdminAndInactiveUsersBlocksSelfAndInvalidatesSessions() throws Exception {
        String adminOneJwt = jwtService.generateToken(adminOne.getEmail(), "ADMIN", adminOne.getTokenVersion());
        String adminTwoOldJwt = jwtService.generateToken(adminTwo.getEmail(), "ADMIN", adminTwo.getTokenVersion());

        // Self-reset blocked (400)
        mockMvc.perform(post("/api/admin/users/" + adminOne.getId() + "/reset-password")
                        .header("Authorization", "Bearer " + adminOneJwt))
                .andExpect(status().isBadRequest());

        // Resetting another ADMIN succeeds and invalidates their old session
        String resetAdminTwo = mockMvc.perform(post("/api/admin/users/" + adminTwo.getId() + "/reset-password")
                        .header("Authorization", "Bearer " + adminOneJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.mustChangePassword").value(true))
                .andExpect(jsonPath("$.temporaryPassword").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        assertTrue(((String) JsonPath.read(resetAdminTwo, "$.temporaryPassword")).length() >= 16);

        mockMvc.perform(get("/api/admin/users")
                        .header("Authorization", "Bearer " + adminTwoOldJwt))
                .andExpect(status().isUnauthorized());

        // Resetting an inactive user succeeds without reactivating them
        User inactive = userRepository.saveAndFlush(User.builder()
                .name("Inactive User")
                .email("deactivated@silo.dev")
                .password(passwordEncoder.encode("OldPass#1234"))
                .role(backendRole)
                .active(false)
                .mustChangePassword(false)
                .tokenVersion(2)
                .build());

        mockMvc.perform(post("/api/admin/users/" + inactive.getId() + "/reset-password")
                        .header("Authorization", "Bearer " + adminOneJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.active").value(false))
                .andExpect(jsonPath("$.user.mustChangePassword").value(true))
                .andExpect(jsonPath("$.temporaryPassword").isNotEmpty());

        User reloaded = userRepository.findById(inactive.getId()).orElseThrow();
        assertFalse(reloaded.isActive());
        assertTrue(reloaded.isMustChangePassword());
        assertEquals(3, reloaded.getTokenVersion());
    }
}
