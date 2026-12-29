package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.RoleRepository;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
    private RoleRepository roleRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ConversationRepository conversationRepository;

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
        conversationRepository.deleteAll();
        documentRepository.deleteAll();
        userRepository.deleteAll();

        RoleEntity adminRole = roleRepository.findByNameIgnoreCase("ADMIN").orElseThrow();
        RoleEntity internRole = roleRepository.findByNameIgnoreCase("INTERN").orElseThrow();
        userRepository.save(User.builder().email("admin@silo.dev").password("hash").role(adminRole).build());
        userRepository.save(User.builder().email("intern@silo.dev").password("hash").role(internRole).build());

        adminToken = jwtService.generateToken("admin@silo.dev", "ADMIN");
        internToken = jwtService.generateToken("intern@silo.dev", "INTERN");
    }

    @Test
    void adminCanUploadListAndDeleteWhileInternIsForbiddenToMutate() throws Exception {
        MockMultipartFile mdFile = new MockMultipartFile(
                "file",
                "guide.md",
                "text/markdown",
                """
                ---
                access_role: ADMIN
                ---
                ## Onboarding
                Welcome to Silo engineering.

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

    @Test
    void rejectsPdfUploadWithBadRequest() throws Exception {
        MockMultipartFile pdfFile = new MockMultipartFile(
                "file",
                "handbook.pdf",
                "application/pdf",
                "%PDF-1.4 fake pdf content".getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(pdfFile)
                        .param("defaultRole", "ADMIN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        assertEquals(0, documentRepository.count());
        verifyNoInteractions(vectorStore);
    }

    @Test
    void frontmatterAccessRoleSucceedsWithoutDefaultRoleAndOverridesSuppliedDefaultRole() throws Exception {
        MockMultipartFile frontmatterOnly = new MockMultipartFile(
                "file",
                "intern-guide.md",
                "text/markdown",
                """
                ---
                access_role: INTERN
                ---
                ## Setup
                Local setup guide.
                """.getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(frontmatterOnly)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultRole").value("INTERN"));

        MockMultipartFile frontmatterWins = new MockMultipartFile(
                "file",
                "backend-guide.md",
                "text/markdown",
                """
                ---
                access_role: BACKEND
                ---
                ## API
                Backend service notes.
                """.getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(frontmatterWins)
                        .param("defaultRole", "ADMIN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultRole").value("BACKEND"));
    }

    @Test
    void defaultRoleWorksWithoutAccessRoleAndMissingBothReturnsBadRequest() throws Exception {
        MockMultipartFile noFrontmatter = new MockMultipartFile(
                "file",
                "plain.md",
                "text/markdown",
                "## Notes\nPlain markdown without frontmatter.".getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(noFrontmatter)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest());

        assertEquals(0, documentRepository.count());
        verifyNoInteractions(vectorStore);

        mockMvc.perform(multipart("/api/docs/upload")
                        .file(noFrontmatter)
                        .param("defaultRole", "INTERN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultRole").value("INTERN"));
    }
}
