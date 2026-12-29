package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class AuthControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ConversationRepository conversationRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        conversationRepository.deleteAll();
        documentRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void registerEndpointIsRemovedAndRejected() throws Exception {
        String registerPayload = """
                {
                  "name": "Backend Engineer",
                  "email": "backend@silo.dev",
                  "password": "password123"
                }
                """;

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isUnauthorized());

        assertThat(userRepository.existsByEmail("backend@silo.dev")).isFalse();
    }

    @Test
    void loginReturnsJwtForActiveUserAndEnforcesAccountAndRouteGuards() throws Exception {
        RoleEntity internRole = roleRepository.findByNameIgnoreCase("INTERN")
                .orElseThrow();

        userRepository.save(User.builder()
                .name("Backend Engineer")
                .email("backend@silo.dev")
                .password(passwordEncoder.encode("password123"))
                .role(internRole)
                .active(true)
                .build());

        userRepository.save(User.builder()
                .name("Deactivated User")
                .email("inactive@silo.dev")
                .password(passwordEncoder.encode("password123"))
                .role(internRole)
                .active(false)
                .build());

        // Valid login returns 200 OK with JWT
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "backend@silo.dev",
                                  "password": "password123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Backend Engineer"))
                .andExpect(jsonPath("$.email").value("backend@silo.dev"))
                .andExpect(jsonPath("$.role").value("INTERN"))
                .andExpect(jsonPath("$.token").isNotEmpty());

        // Wrong password returns 401 Unauthorized
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "backend@silo.dev",
                                  "password": "wrong-password"
                                }
                                """))
                .andExpect(status().isUnauthorized());

        // Deactivated user receives 403 Forbidden
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "inactive@silo.dev",
                                  "password": "password123"
                                }
                                """))
                .andExpect(status().isForbidden());

        // Unauthenticated request to a protected endpoint returns 401 Unauthorized
        mockMvc.perform(get("/api/docs"))
                .andExpect(status().isUnauthorized());
    }
}
