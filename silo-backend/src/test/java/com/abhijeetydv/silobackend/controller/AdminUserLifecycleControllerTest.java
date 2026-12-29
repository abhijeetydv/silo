package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtAuthFilter;
import com.abhijeetydv.silobackend.security.JwtService;
import com.abhijeetydv.silobackend.security.SecurityConfig;
import com.abhijeetydv.silobackend.service.AdminUserService;
import com.abhijeetydv.silobackend.service.DocumentService;
import com.abhijeetydv.silobackend.service.RoleHierarchyService;
import com.abhijeetydv.silobackend.service.TemporaryPasswordGenerator;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({AdminUserController.class, DocumentController.class})
@Import({SecurityConfig.class, JwtAuthFilter.class, JwtService.class, AdminUserService.class, TemporaryPasswordGenerator.class})
@TestPropertySource(properties = {
        "app.jwt.secret=test-only-hs256-secret-key-at-least-32-bytes-long",
        "app.jwt.expiration-ms=86400000"
})
class AdminUserLifecycleControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private DocumentRepository documentRepository;

    @MockitoBean
    private ConversationRepository conversationRepository;

    @MockitoBean
    private DocumentService documentService;

    @MockitoBean
    private RoleHierarchyService roleHierarchyService;

    private final Map<Long, User> usersById = new ConcurrentHashMap<>();
    private final AtomicLong idSequence = new AtomicLong(10L);
    private RoleEntity internRole;
    private RoleEntity backendRole;
    private RoleEntity adminRole;

    @BeforeEach
    void setUp() {
        usersById.clear();
        idSequence.set(10L);

        internRole = RoleEntity.builder().id(1L).name("INTERN").displayName("Intern").active(true).isAdmin(false).build();
        backendRole = RoleEntity.builder().id(2L).name("BACKEND").displayName("Backend").active(true).isAdmin(false).build();
        adminRole = RoleEntity.builder().id(3L).name("ADMIN").displayName("Administrator").active(true).isAdmin(true).build();

        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        usersById.put(1L, User.builder()
                .id(1L).name("Admin One").email("admin@silo.dev").password("bcrypt-secret")
                .role(adminRole).active(true).tokenVersion(0).createdAt(now).updatedAt(now).build());
        usersById.put(2L, User.builder()
                .id(2L).name("Admin Two").email("admin2@silo.dev").password("bcrypt-secret")
                .role(adminRole).active(true).tokenVersion(0).createdAt(now).updatedAt(now).build());
        usersById.put(3L, User.builder()
                .id(3L).name("Intern User").email("user@silo.dev").password("bcrypt-secret")
                .role(internRole).active(true).tokenVersion(0).createdAt(now).updatedAt(now).build());

        when(roleHierarchyService.requireActiveRole(anyString())).thenAnswer(inv -> {
            String name = inv.<String>getArgument(0).trim().toUpperCase(Locale.ROOT);
            return switch (name) {
                case "INTERN" -> internRole;
                case "BACKEND" -> backendRole;
                case "ADMIN" -> adminRole;
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown role: " + name);
            };
        });

        when(userRepository.findAllByOrderByIdAsc()).thenAnswer(inv -> usersById.values().stream()
                .sorted(Comparator.comparing(User::getId))
                .toList());
        when(userRepository.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(usersById.get(inv.<Long>getArgument(0))));
        when(userRepository.findByIdForUpdate(anyLong())).thenAnswer(inv -> Optional.ofNullable(usersById.get(inv.<Long>getArgument(0))));
        when(userRepository.findByEmail(anyString())).thenAnswer(inv -> {
            String email = inv.getArgument(0);
            return usersById.values().stream()
                    .filter(u -> u.getEmail().equalsIgnoreCase(email))
                    .findFirst();
        });
        when(userRepository.existsByEmail(anyString())).thenAnswer(inv -> {
            String email = inv.getArgument(0);
            return usersById.values().stream().anyMatch(u -> u.getEmail().equalsIgnoreCase(email));
        });
        when(userRepository.countByRoleIsAdminTrueAndActiveTrue()).thenAnswer(inv -> usersById.values().stream()
                .filter(u -> u.getRole().isAdmin() && u.isActive())
                .count());
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            if (u.getId() == null) {
                u.setId(idSequence.incrementAndGet());
            }
            if (u.getCreatedAt() == null) {
                u.setCreatedAt(Instant.now());
            }
            u.setUpdatedAt(Instant.now());
            usersById.put(u.getId(), u);
            return u;
        });
        doAnswer(inv -> {
            User u = inv.getArgument(0);
            usersById.remove(u.getId());
            return null;
        }).when(userRepository).delete(any(User.class));
    }

    @Test
    void createUserNormalizesEmailHashesPasswordAndRejectsDuplicatesAndNonAdmins() throws Exception {
        String adminJwt = jwtService.generateToken("admin@silo.dev", "ADMIN", 0);
        String internJwt = jwtService.generateToken("user@silo.dev", "INTERN", 0);

        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + internJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"New User\",\"email\":\"new@silo.dev\",\"role\":\"BACKEND\"}"))
                .andExpect(status().isForbidden());

        String createResponse = mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  New User  \",\"email\":\"NEW.User@Silo.dev\",\"role\":\"BACKEND\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.id").value(11))
                .andExpect(jsonPath("$.user.name").value("New User"))
                .andExpect(jsonPath("$.user.email").value("new.user@silo.dev"))
                .andExpect(jsonPath("$.user.role").value("BACKEND"))
                .andExpect(jsonPath("$.user.isAdmin").value(false))
                .andExpect(jsonPath("$.user.active").value(true))
                .andExpect(jsonPath("$.user.mustChangePassword").value(true))
                .andExpect(jsonPath("$.user.tempPasswordExpiresAt").isNotEmpty())
                .andExpect(jsonPath("$.temporaryPassword").isNotEmpty())
                .andExpect(content().string(not(containsString("tokenVersion"))))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String tempPass = JsonPath.read(createResponse, "$.temporaryPassword");
        assertEquals(16, tempPass.length());
        User created = usersById.get(11L);
        assertTrue(passwordEncoder.matches(tempPass, created.getPassword()));
        assertTrue(created.isMustChangePassword());
        assertEquals(0, created.getTokenVersion());
        assertTrue(created.isActive());

        // Duplicate email -> 409
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Dup\",\"email\":\"new.user@silo.dev\",\"role\":\"INTERN\"}"))
                .andExpect(status().isConflict());

        // Invalid role -> 400
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Bad Role\",\"email\":\"badrole@silo.dev\",\"role\":\"UNKNOWN\"}"))
                .andExpect(status().isBadRequest());

        // Validation failure (blank name) -> 400
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"   \",\"email\":\"blank@silo.dev\",\"role\":\"INTERN\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createUserHandlesDataIntegrityViolationRaceAsConflict() throws Exception {
        String adminJwt = jwtService.generateToken("admin@silo.dev", "ADMIN", 0);
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Race User\",\"email\":\"race@silo.dev\",\"role\":\"INTERN\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void inspectsSingleUserAndRejectsMissingOrNonAdmin() throws Exception {
        String adminJwt = jwtService.generateToken("admin@silo.dev", "ADMIN", 0);
        String internJwt = jwtService.generateToken("user@silo.dev", "INTERN", 0);

        mockMvc.perform(get("/api/admin/users/3")
                        .header("Authorization", "Bearer " + internJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/users/3")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(3))
                .andExpect(jsonPath("$.email").value("user@silo.dev"))
                .andExpect(jsonPath("$.role").value("INTERN"))
                .andExpect(jsonPath("$.isAdmin").value(false))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(content().string(not(containsString("password"))))
                .andExpect(content().string(not(containsString("tokenVersion"))))
                .andExpect(content().string(not(containsString("bcrypt-secret"))));

        mockMvc.perform(get("/api/admin/users/999")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isNotFound());
    }

    @Test
    void deactivationInvalidatesJwtAndReactivationDoesNotReviveOldToken() throws Exception {
        String adminJwt = jwtService.generateToken("admin@silo.dev", "ADMIN", 0);
        String userOldJwt = jwtService.generateToken("user@silo.dev", "INTERN", 0);

        // Old token works initially
        mockMvc.perform(get("/api/docs")
                        .header("Authorization", "Bearer " + userOldJwt))
                .andExpect(status().isOk());

        // Deactivate user -> active=false, tokenVersion becomes 1
        mockMvc.perform(patch("/api/admin/users/3/status")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(content().string(not(containsString("password"))))
                .andExpect(content().string(not(containsString("tokenVersion"))));

        assertFalse(usersById.get(3L).isActive());
        assertEquals(1, usersById.get(3L).getTokenVersion());

        // Idempotent deactivation does not bump tokenVersion again
        mockMvc.perform(patch("/api/admin/users/3/status")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        assertEquals(1, usersById.get(3L).getTokenVersion());

        // Old JWT immediately rejected -> 401
        mockMvc.perform(get("/api/docs")
                        .header("Authorization", "Bearer " + userOldJwt))
                .andExpect(status().isUnauthorized());

        // Reactivate user -> active=true, tokenVersion stays 1 (no revival)
        mockMvc.perform(patch("/api/admin/users/3/status")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        assertTrue(usersById.get(3L).isActive());
        assertEquals(1, usersById.get(3L).getTokenVersion());

        // Old JWT remains rejected after reactivation -> 401
        mockMvc.perform(get("/api/docs")
                        .header("Authorization", "Bearer " + userOldJwt))
                .andExpect(status().isUnauthorized());

        // Fresh JWT with tokenVersion=1 succeeds -> 200
        String userFreshJwt = jwtService.generateToken("user@silo.dev", "INTERN", 1);
        mockMvc.perform(get("/api/docs")
                        .header("Authorization", "Bearer " + userFreshJwt))
                .andExpect(status().isOk());
    }

    @Test
    void enforcesSelfProtectionAndLastAdminProtectionAndDeletesUserCleanly() throws Exception {
        String adminJwt = jwtService.generateToken("admin@silo.dev", "ADMIN", 0);
        String internJwt = jwtService.generateToken("user@silo.dev", "INTERN", 0);

        // Non-admin forbidden for status and delete
        mockMvc.perform(patch("/api/admin/users/3/status")
                        .header("Authorization", "Bearer " + internJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/admin/users/3")
                        .header("Authorization", "Bearer " + internJwt))
                .andExpect(status().isForbidden());

        // Self-deactivation rejected -> 400
        mockMvc.perform(patch("/api/admin/users/1/status")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isBadRequest());

        // Self-deletion rejected -> 400
        mockMvc.perform(delete("/api/admin/users/1")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isBadRequest());

        // Missing user -> 404
        mockMvc.perform(patch("/api/admin/users/999/status")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/admin/users/999")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isNotFound());

        // Deactivate second admin (user 2) while admin 1 is active -> 200
        mockMvc.perform(patch("/api/admin/users/2/status")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        // Now admin 1 is the last active admin; if another admin (e.g., admin 2 if active) tried to deactivate/delete
        // Verify last-admin protection directly when only 1 active admin remains
        usersById.get(2L).setActive(true);
        String admin2Jwt = jwtService.generateToken("admin2@silo.dev", "ADMIN", usersById.get(2L).getTokenVersion());

        // Delete admin 2 (while admin 1 is active) -> 204
        mockMvc.perform(delete("/api/admin/users/2")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isNoContent());
        verify(documentRepository).clearUploadedBy(2L);
        verify(conversationRepository).clearUser(2L);
        verify(userRepository).flush();

        // Now admin 1 is the ONLY active admin; another admin token cannot deactivate or delete admin 1 -> 409
        // Simulate a request from another admin caller email against the sole remaining active admin
        usersById.put(4L, User.builder()
                .id(4L).name("Inactive Admin").email("inactive-admin@silo.dev").password("bcrypt-secret")
                .role(adminRole).active(false).tokenVersion(0).build());
        // With only 1 active admin (id=1), deactivating id=1 by caller admin2@silo.dev -> 409
        usersById.put(2L, User.builder()
                .id(2L).name("Admin Two").email("admin2@silo.dev").password("bcrypt-secret")
                .role(adminRole).active(false).tokenVersion(0).build());
        // Make admin2 active only in JWT principal by using a custom scenario:
        // Actually JwtAuthFilter requires user.isActive() == true, so let's test last-admin protection
        // when countByRoleIsAdminTrueAndActiveTrue() returns 1
        usersById.get(2L).setActive(true);
        String freshAdmin2Jwt = jwtService.generateToken("admin2@silo.dev", "ADMIN", usersById.get(2L).getTokenVersion());
        when(userRepository.countByRoleIsAdminTrueAndActiveTrue()).thenReturn(1L);

        mockMvc.perform(patch("/api/admin/users/1/status")
                        .header("Authorization", "Bearer " + freshAdmin2Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isConflict());

        mockMvc.perform(delete("/api/admin/users/1")
                        .header("Authorization", "Bearer " + freshAdmin2Jwt))
                .andExpect(status().isConflict());

        // Delete non-admin user 3 -> 204
        mockMvc.perform(delete("/api/admin/users/3")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isNoContent());
        verify(documentRepository).clearUploadedBy(3L);
        verify(conversationRepository).clearUser(3L);
    }
}
