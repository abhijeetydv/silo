package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.dto.RoleEdgeResponse;
import com.abhijeetydv.silobackend.dto.RoleResponse;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtAuthFilter;
import com.abhijeetydv.silobackend.security.JwtService;
import com.abhijeetydv.silobackend.security.SecurityConfig;
import com.abhijeetydv.silobackend.service.RoleHierarchyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminRoleController.class)
@Import({SecurityConfig.class, JwtAuthFilter.class, JwtService.class})
@TestPropertySource(properties = {
        "app.jwt.secret=test-only-hs256-secret-key-at-least-32-bytes-long",
        "app.jwt.expiration-ms=86400000"
})
class AdminRoleControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private RoleHierarchyService roleHierarchyService;

    private RoleEntity customAdminRole;
    private RoleEntity devRole;
    private RoleEntity inactiveRole;

    @BeforeEach
    void setUp() {
        customAdminRole = RoleEntity.builder()
                .id(10L).name("SEC_ADMIN").displayName("Security Admin").active(true).isAdmin(true).build();
        devRole = RoleEntity.builder()
                .id(11L).name("BACKEND").displayName("Backend").active(true).isAdmin(false).build();
        inactiveRole = RoleEntity.builder()
                .id(12L).name("LEGACY").displayName("Legacy").active(false).isAdmin(false).build();

        when(userRepository.findByEmail("secadmin@silo.dev"))
                .thenReturn(Optional.of(User.builder().id(1L).email("secadmin@silo.dev").role(customAdminRole).tokenVersion(0).build()));
        when(userRepository.findByEmail("dev@silo.dev"))
                .thenReturn(Optional.of(User.builder().id(2L).email("dev@silo.dev").role(devRole).tokenVersion(0).build()));
        when(userRepository.findByEmail("legacy@silo.dev"))
                .thenReturn(Optional.of(User.builder().id(3L).email("legacy@silo.dev").role(inactiveRole).tokenVersion(0).build()));
    }

    @Test
    void authorizesCustomIsAdminRoleAndRejectsNonAdminAndInactiveRoles() throws Exception {
        String customAdminJwt = jwtService.generateToken("secadmin@silo.dev", "SEC_ADMIN", 0);
        String devJwt = jwtService.generateToken("dev@silo.dev", "BACKEND", 0);
        String inactiveJwt = jwtService.generateToken("legacy@silo.dev", "LEGACY", 0);

        when(roleHierarchyService.listRoles()).thenReturn(List.of(
                new RoleResponse(10L, "SEC_ADMIN", "Security Admin", true, true, Instant.now(), Instant.now()),
                new RoleResponse(11L, "BACKEND", "Backend", true, false, Instant.now(), Instant.now())));

        mockMvc.perform(get("/api/admin/roles")
                        .header("Authorization", "Bearer " + customAdminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(get("/api/admin/roles")
                        .header("Authorization", "Bearer " + devJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/roles")
                        .header("Authorization", "Bearer " + inactiveJwt))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createsRoleAndEdgeViaAdminEndpoint() throws Exception {
        String customAdminJwt = jwtService.generateToken("secadmin@silo.dev", "SEC_ADMIN", 0);

        when(roleHierarchyService.createRole(any())).thenReturn(
                new RoleResponse(15L, "DEVOPS", "DevOps", true, false, Instant.now(), Instant.now()));
        when(roleHierarchyService.addEdge(10L, 15L)).thenReturn(
                new RoleEdgeResponse(10L, "SEC_ADMIN", 15L, "DEVOPS"));

        mockMvc.perform(post("/api/admin/roles")
                        .header("Authorization", "Bearer " + customAdminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"DEVOPS\",\"displayName\":\"DevOps\",\"isAdmin\":false}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("DEVOPS"));

        mockMvc.perform(post("/api/admin/roles/edges")
                        .header("Authorization", "Bearer " + customAdminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentRoleId\":10,\"childRoleId\":15}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.childRoleName").value("DEVOPS"));
    }
}
