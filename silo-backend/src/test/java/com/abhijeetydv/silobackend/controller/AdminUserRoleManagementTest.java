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
import com.abhijeetydv.silobackend.service.RoleHierarchyService;
import com.abhijeetydv.silobackend.service.TemporaryPasswordGenerator;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({AdminUserController.class, DocumentController.class})
@Import({SecurityConfig.class, JwtAuthFilter.class, JwtService.class, AdminUserService.class, TemporaryPasswordGenerator.class})
@TestPropertySource(properties = {
        "app.jwt.secret=test-only-hs256-secret-key-at-least-32-bytes-long",
        "app.jwt.expiration-ms=86400000"
})
class AdminUserRoleManagementTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private DocumentRepository documentRepository;

    @MockitoBean
    private ConversationRepository conversationRepository;

    @MockitoBean
    private com.abhijeetydv.silobackend.service.DocumentService documentService;

    @MockitoBean
    private RoleHierarchyService roleHierarchyService;

    private final Map<Long, User> usersById = new ConcurrentHashMap<>();
    private RoleEntity internRole;
    private RoleEntity backendRole;
    private RoleEntity adminRole;

    @BeforeEach
    void setUpUsers() {
        usersById.clear();
        internRole = RoleEntity.builder().id(1L).name("INTERN").displayName("Intern").active(true).isAdmin(false).build();
        backendRole = RoleEntity.builder().id(2L).name("BACKEND").displayName("Backend").active(true).isAdmin(false).build();
        adminRole = RoleEntity.builder().id(3L).name("ADMIN").displayName("Administrator").active(true).isAdmin(true).build();

        usersById.put(1L, User.builder().id(1L).name("Admin").email("admin@silo.dev").password("bcrypt-secret").role(adminRole).tokenVersion(0).build());
        usersById.put(2L, User.builder().id(2L).name("Other Admin").email("admin2@silo.dev").password("bcrypt-secret").role(adminRole).tokenVersion(0).build());
        usersById.put(3L, User.builder().id(3L).name("Target User").email("user@silo.dev").password("bcrypt-secret").role(internRole).tokenVersion(0).build());

        when(roleHierarchyService.requireActiveRole(anyString())).thenAnswer(inv -> {
            String name = inv.<String>getArgument(0).trim().toUpperCase(java.util.Locale.ROOT);
            return switch (name) {
                case "INTERN" -> internRole;
                case "BACKEND" -> backendRole;
                case "ADMIN" -> adminRole;
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown role: " + name);
            };
        });

        when(userRepository.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(usersById.get(inv.<Long>getArgument(0))));
        when(userRepository.findByIdForUpdate(anyLong())).thenAnswer(inv -> Optional.ofNullable(usersById.get(inv.<Long>getArgument(0))));
        when(userRepository.findByEmail(anyString())).thenAnswer(inv -> {
            String email = inv.getArgument(0);
            return usersById.values().stream().filter(u -> u.getEmail().equalsIgnoreCase(email)).findFirst();
        });
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            usersById.put(u.getId(), u);
            return u;
        });
        when(userRepository.findAllByOrderByIdAsc()).thenAnswer(inv -> usersById.values().stream()
                .sorted(java.util.Comparator.comparing(User::getId))
                .toList());
    }

    @Test
    void listsAllUsersForAdminAndForbidsNonAdmin() throws Exception {
        String adminJwt = jwtService.generateToken("admin@silo.dev", "ADMIN", 0);
        String internJwt = jwtService.generateToken("user@silo.dev", "INTERN", 0);

        mockMvc.perform(get("/api/admin/users")
                        .header("Authorization", "Bearer " + internJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/users")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].email").value("admin@silo.dev"))
                .andExpect(jsonPath("$[0].role").value("ADMIN"))
                .andExpect(jsonPath("$[0].isAdmin").value(true))
                .andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[1].id").value(2))
                .andExpect(jsonPath("$[1].email").value("admin2@silo.dev"))
                .andExpect(jsonPath("$[1].isAdmin").value(true))
                .andExpect(jsonPath("$[1].active").value(true))
                .andExpect(jsonPath("$[2].id").value(3))
                .andExpect(jsonPath("$[2].email").value("user@silo.dev"))
                .andExpect(jsonPath("$[2].role").value("INTERN"))
                .andExpect(jsonPath("$[2].isAdmin").value(false))
                .andExpect(jsonPath("$[2].active").value(true))
                .andExpect(content().string(not(containsString("password"))))
                .andExpect(content().string(not(containsString("tokenVersion"))))
                .andExpect(content().string(not(containsString("bcrypt-secret"))));
    }

    @Test
    void promotesInternToBackendAndDemotesBackendToInternWithoutExposingPassword() throws Exception {
        String adminJwt = jwtService.generateToken("admin@silo.dev", "ADMIN", 0);

        mockMvc.perform(patch("/api/admin/users/3/role")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"BACKEND\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(3))
                .andExpect(jsonPath("$.name").value("Target User"))
                .andExpect(jsonPath("$.email").value("user@silo.dev"))
                .andExpect(jsonPath("$.role").value("BACKEND"))
                .andExpect(content().string(not(containsString("password"))))
                .andExpect(content().string(not(containsString("bcrypt-secret"))));

        assertEquals("BACKEND", usersById.get(3L).getRole().getName());
        assertEquals(1, usersById.get(3L).getTokenVersion());

        mockMvc.perform(patch("/api/admin/users/3/role")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"INTERN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("INTERN"));

        assertEquals("INTERN", usersById.get(3L).getRole().getName());
        assertEquals(2, usersById.get(3L).getTokenVersion());
    }

    @Test
    void rejectsNonAdminAdminTargetSelfModificationMissingUserAndInvalidRole() throws Exception {
        String adminJwt = jwtService.generateToken("admin@silo.dev", "ADMIN", 0);
        String internJwt = jwtService.generateToken("user@silo.dev", "INTERN", 0);

        // Non-ADMIN receives 403
        mockMvc.perform(patch("/api/admin/users/3/role")
                        .header("Authorization", "Bearer " + internJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"BACKEND\"}"))
                .andExpect(status().isForbidden());

        // ADMIN target cannot be modified -> 403
        mockMvc.perform(patch("/api/admin/users/2/role")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"INTERN\"}"))
                .andExpect(status().isForbidden());

        // Self-role modification rejected -> 400
        mockMvc.perform(patch("/api/admin/users/1/role")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"INTERN\"}"))
                .andExpect(status().isBadRequest());

        // Missing target -> 404
        mockMvc.perform(patch("/api/admin/users/999/role")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"BACKEND\"}"))
                .andExpect(status().isNotFound());

        // Invalid target role (ADMIN) -> 400
        mockMvc.perform(patch("/api/admin/users/3/role")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isBadRequest());

        // Null role -> 400
        mockMvc.perform(patch("/api/admin/users/3/role")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidatesOldJwtImmediatelyOnRoleChangeAndAcrossFlipFlopAndAcceptsNewJwt() throws Exception {
        String adminJwt = jwtService.generateToken("admin@silo.dev", "ADMIN", 0);

        // Start user as BACKEND (tokenVersion=0)
        usersById.get(3L).setRole(backendRole);
        String oldBackendJwt = jwtService.generateToken("user@silo.dev", "BACKEND", 0);

        // Old token works before role change
        mockMvc.perform(get("/api/docs")
                        .header("Authorization", "Bearer " + oldBackendJwt))
                .andExpect(status().isOk());

        // Demote BACKEND -> INTERN (tokenVersion becomes 1)
        mockMvc.perform(patch("/api/admin/users/3/role")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"INTERN\"}"))
                .andExpect(status().isOk());

        // Old BACKEND JWT is immediately rejected -> 401
        mockMvc.perform(get("/api/docs")
                        .header("Authorization", "Bearer " + oldBackendJwt))
                .andExpect(status().isUnauthorized());

        // Re-promote INTERN -> BACKEND (tokenVersion becomes 2)
        mockMvc.perform(patch("/api/admin/users/3/role")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"BACKEND\"}"))
                .andExpect(status().isOk());

        // Old tokenVersion=0 JWT remains rejected even after returning to BACKEND -> 401
        mockMvc.perform(get("/api/docs")
                        .header("Authorization", "Bearer " + oldBackendJwt))
                .andExpect(status().isUnauthorized());

        // Newly issued JWT with tokenVersion=2 works with updated role
        String freshBackendJwt = jwtService.generateToken("user@silo.dev", "BACKEND", 2);
        mockMvc.perform(get("/api/docs")
                        .header("Authorization", "Bearer " + freshBackendJwt))
                .andExpect(status().isOk());
    }

    @Test
    void allowsCorsPreflightPatchForRoleUpdates() throws Exception {
        mockMvc.perform(options("/api/admin/users/3/role")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "PATCH")
                        .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Allow-Methods", containsString("PATCH")));
    }
}
