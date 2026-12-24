package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.model.Role;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class DocumentControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private VectorStore vectorStore;

    private MockMvc mockMvc;
    private String adminToken;
    private String internToken;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        documentRepository.deleteAll();
        userRepository.deleteAll();

        userRepository.save(User.builder().email("admin@silo.dev").password("hash").role(Role.ADMIN).build());
        userRepository.save(User.builder().email("intern@silo.dev").password("hash").role(Role.INTERN).build());

        adminToken = jwtService.generateToken("admin@silo.dev", Role.ADMIN);
        internToken = jwtService.generateToken("intern@silo.dev", Role.INTERN);
    }

    @Test
    void adminCanUploadListAndDeleteWhileInternIsForbiddenToMutate() throws Exception {
        MockMultipartFile mdFile = new MockMultipartFile(
                "file",
                "guide.md",
                "text/markdown",
                """
                <!-- role: INTERN -->
                ## Onboarding
                Welcome to Silo engineering.

                <!-- role: ADMIN -->
                ## Prod Keys
                Admin-only key rotation steps.
                """.getBytes(StandardCharsets.UTF_8)
        );

        // Intern cannot upload
        mockMvc.perform(multipart("/api/docs/upload")
                        .file(mdFile)
                        .param("defaultRole", "INTERN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + internToken))
                .andExpect(status().isForbidden());

        // Admin uploads successfully
        mockMvc.perform(multipart("/api/docs/upload")
                        .file(mdFile)
                        .param("defaultRole", "ADMIN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("guide.md"))
                .andExpect(jsonPath("$.defaultRole").value("ADMIN"))
                .andExpect(jsonPath("$.chunkCount").value(2));

        verify(vectorStore).add(anyList());

        // Intern does not see ADMIN-defaulted doc in listing; Admin sees it
        mockMvc.perform(get("/api/docs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + internToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(get("/api/docs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        String docId = documentRepository.findAll().get(0).getId().toString();

        // Intern cannot delete
        mockMvc.perform(delete("/api/docs/" + docId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + internToken))
                .andExpect(status().isForbidden());

        // Admin deletes doc and vectors
        mockMvc.perform(delete("/api/docs/" + docId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        verify(vectorStore).delete(any(Filter.Expression.class));
    }
}
