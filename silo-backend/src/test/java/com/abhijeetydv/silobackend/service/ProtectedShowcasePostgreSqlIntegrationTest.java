package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.AdminUserCredentialResponse;
import com.abhijeetydv.silobackend.dto.CreateRoleRequest;
import com.abhijeetydv.silobackend.dto.CreateUserRequest;
import com.abhijeetydv.silobackend.dto.RoleEdgeResponse;
import com.abhijeetydv.silobackend.dto.RoleResponse;
import com.abhijeetydv.silobackend.dto.UpdateRoleRequest;
import com.abhijeetydv.silobackend.model.Conversation;
import com.abhijeetydv.silobackend.model.ConversationMessage;
import com.abhijeetydv.silobackend.model.DocumentRecord;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.RoleHierarchyEdge;
import com.abhijeetydv.silobackend.model.RoleHierarchyEdgeId;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.RoleHierarchyRepository;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Isolated PostgreSQL integration test verifying M8 is_immutable protections across
 * users, roles, hierarchy edges, documents/vectors, conversations, concurrency, and mutable regressions.
 */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfSystemProperty(named = "silo.m8.it", matches = "true")
class ProtectedShowcasePostgreSqlIntegrationTest {

    @TestConfiguration
    static class StubAiConfig {
        @Bean
        @Primary
        EmbeddingModel stubEmbeddingModel() {
            return new EmbeddingModel() {
                @Override
                public EmbeddingResponse call(EmbeddingRequest request) {
                    List<Embedding> embeddings = request.getInstructions().stream()
                            .map(text -> new Embedding(unitVec(), 0))
                            .toList();
                    return new EmbeddingResponse(embeddings);
                }

                @Override
                public float[] embed(Document document) {
                    return unitVec();
                }

                private float[] unitVec() {
                    float[] vec = new float[768];
                    vec[0] = 1.0f;
                    return vec;
                }
            };
        }
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private RoleHierarchyRepository roleHierarchyRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private RoleHierarchyService roleHierarchyService;

    @Autowired
    private AdminUserService adminUserService;

    @Autowired
    private DocumentService documentService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private ChatModel chatModel;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @Test
    void enforcesImmutabilityAcrossAllProtectedEntitiesWhilePreservingMutableFunctionality() throws Exception {
        Integer maxVersion = jdbcTemplate.queryForObject(
                "SELECT max(version::int) FROM flyway_schema_history WHERE success = true", Integer.class);
        assertEquals(6, maxVersion);

        jdbcTemplate.execute("DELETE FROM vector_store");
        conversationRepository.deleteAll();
        documentRepository.deleteAll();
        userRepository.deleteAll();
        roleHierarchyRepository.deleteAll();
        roleRepository.deleteAll();
        roleHierarchyService.clearCache();

        // Seed immutable roles & edge, plus mutable roles
        RoleEntity immAdminRole = roleRepository.saveAndFlush(RoleEntity.builder()
                .name("ADMIN").displayName("Administrator").active(true).isAdmin(true).isImmutable(true).build());
        RoleEntity immBackendRole = roleRepository.saveAndFlush(RoleEntity.builder()
                .name("BACKEND").displayName("Backend").active(true).isAdmin(false).isImmutable(true).build());
        RoleEntity immInternRole = roleRepository.saveAndFlush(RoleEntity.builder()
                .name("INTERN").displayName("Intern").active(true).isAdmin(false).isImmutable(true).build());

        roleHierarchyRepository.saveAndFlush(RoleHierarchyEdge.builder()
                .id(new RoleHierarchyEdgeId(immAdminRole.getId(), immBackendRole.getId()))
                .parentRole(immAdminRole)
                .childRole(immBackendRole)
                .isImmutable(true)
                .build());
        roleHierarchyRepository.saveAndFlush(RoleHierarchyEdge.builder()
                .id(new RoleHierarchyEdgeId(immBackendRole.getId(), immInternRole.getId()))
                .parentRole(immBackendRole)
                .childRole(immInternRole)
                .isImmutable(true)
                .build());
        roleHierarchyService.clearCache();

        // Seed immutable admin & immutable backend user
        User immAdmin = userRepository.saveAndFlush(User.builder()
                .name("Showcase Admin").email("admin@nero.dev")
                .password(passwordEncoder.encode("ShowcasePass#123"))
                .role(immAdminRole).active(true).mustChangePassword(false).isImmutable(true).build());
        User immUser = userRepository.saveAndFlush(User.builder()
                .name("Showcase Backend").email("backend@nero.dev")
                .password(passwordEncoder.encode("ShowcasePass#123"))
                .role(immBackendRole).active(true).mustChangePassword(false).isImmutable(true).build());

        String adminJwt = jwtService.generateToken(immAdmin.getEmail(), immAdminRole.getName(), immAdmin.getTokenVersion());
        String immUserJwt = jwtService.generateToken(immUser.getEmail(), immBackendRole.getName(), immUser.getTokenVersion());

        // 1. Immutable user protections (all HTTP 403, tokenVersion unchanged)
        mockMvc.perform(delete("/api/admin/users/" + immUser.getId())
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/admin/users/" + immUser.getId() + "/status")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/admin/users/" + immUser.getId() + "/status")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":true}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/admin/users/" + immUser.getId() + "/role")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"INTERN\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/users/" + immUser.getId() + "/reset-password")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + immUserJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"ShowcasePass#123\",\"newPassword\":\"ChangedPass#999\"}"))
                .andExpect(status().isForbidden());

        User reloadedImmUser = userRepository.findById(immUser.getId()).orElseThrow();
        assertEquals(0, reloadedImmUser.getTokenVersion());
        assertTrue(reloadedImmUser.isActive());

        // 2. Immutable role & hierarchy edge protections (all HTTP 403)
        mockMvc.perform(patch("/api/admin/roles/" + immInternRole.getId())
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Renamed\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/admin/roles/" + immInternRole.getId())
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/admin/roles/" + immInternRole.getId())
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/admin/roles/edges")
                        .header("Authorization", "Bearer " + adminJwt)
                        .param("parentRoleId", immBackendRole.getId().toString())
                        .param("childRoleId", immInternRole.getId().toString()))
                .andExpect(status().isForbidden());

        // New edge involving immutable role must be rejected with 403
        RoleResponse customParent = roleHierarchyService.createRole(
                new CreateRoleRequest("CUSTOM_PARENT", "Custom Parent", false));
        RoleResponse customChild = roleHierarchyService.createRole(
                new CreateRoleRequest("CUSTOM_CHILD", "Custom Child", false));

        mockMvc.perform(post("/api/admin/roles/edges")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentRoleId\":" + customParent.id() + ",\"childRoleId\":" + immInternRole.getId() + "}"))
                .andExpect(status().isForbidden());

        // 3. Immutable document & vector protection (403 before vector_store deletion)
        MockMultipartFile immFile = new MockMultipartFile(
                "file", "showcase-guide.md", "text/markdown",
                "# Showcase Guide\nProtected content for M8 testing.".getBytes(StandardCharsets.UTF_8));
        var uploadedImm = documentService.upload(immFile, "INTERN", immAdmin.getEmail());
        DocumentRecord immDoc = documentRepository.findById(uploadedImm.id()).orElseThrow();
        immDoc.setImmutable(true);
        documentRepository.saveAndFlush(immDoc);

        Integer vectorsBefore = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM vector_store WHERE metadata->>'documentId' = ?",
                Integer.class, immDoc.getId().toString());
        assertNotNull(vectorsBefore);
        assertTrue(vectorsBefore > 0);

        mockMvc.perform(delete("/api/docs/" + immDoc.getId())
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isForbidden());

        MockMultipartFile replacementFile = new MockMultipartFile(
                "file", "showcase-guide.md", "text/markdown",
                "# Showcase Guide\nAttempted overwrite content.".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/docs/upload")
                        .file(replacementFile)
                        .param("defaultRole", "INTERN")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isForbidden());

        Integer vectorsAfter = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM vector_store WHERE metadata->>'documentId' = ?",
                Integer.class, immDoc.getId().toString());
        assertEquals(vectorsBefore, vectorsAfter);
        assertTrue(documentRepository.existsById(immDoc.getId()));

        // 4. Immutable conversation protection (403, no new messages added)
        Conversation immConv = Conversation.builder()
                .user(immUser).title("Showcase Conversation").isImmutable(true).build();
        immConv.getMessages().add(ConversationMessage.builder()
                .conversation(immConv).role(ConversationMessage.MessageRole.USER)
                .content("Initial showcase question").insufficientContext(false).sequenceNumber(0).build());
        immConv = conversationRepository.saveAndFlush(immConv);

        when(chatModel.call(any(Prompt.class))).thenReturn(new org.springframework.ai.chat.model.ChatResponse(
                List.of(new Generation(new AssistantMessage("{\"answer\":\"Should not persist\",\"citations\":[],\"insufficientContext\":false}")))));

        mockMvc.perform(post("/api/chat")
                        .header("Authorization", "Bearer " + immUserJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Follow-up\",\"conversationId\":\"" + immConv.getId() + "\"}"))
                .andExpect(status().isForbidden());

        Integer msgCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM conversation_messages WHERE conversation_id = ?",
                Integer.class, immConv.getId());
        assertEquals(1, msgCount);

        // 5. Concurrent modification attempts against immutable user both fail cleanly with 403
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Integer> statusTask = () -> {
            ready.countDown();
            go.await();
            return mockMvc.perform(patch("/api/admin/users/" + immUser.getId() + "/status")
                            .header("Authorization", "Bearer " + adminJwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"active\":false}"))
                    .andReturn().getResponse().getStatus();
        };
        Callable<Integer> resetTask = () -> {
            ready.countDown();
            go.await();
            return mockMvc.perform(post("/api/admin/users/" + immUser.getId() + "/reset-password")
                            .header("Authorization", "Bearer " + adminJwt))
                    .andReturn().getResponse().getStatus();
        };
        List<Future<Integer>> race = List.of(pool.submit(statusTask), pool.submit(resetTask));
        ready.await();
        go.countDown();
        assertEquals(403, race.get(0).get());
        assertEquals(403, race.get(1).get());
        pool.shutdown();

        // 6. Mutable resources retain normal functionality
        RoleEdgeResponse customEdge = roleHierarchyService.addEdge(customParent.id(), customChild.id());
        assertFalse(customEdge.isImmutable());
        roleHierarchyService.updateRole(customParent.id(), new UpdateRoleRequest("Updated Custom", null));
        roleHierarchyService.removeEdge(customParent.id(), customChild.id());
        roleHierarchyService.deleteRole(customChild.id());

        AdminUserCredentialResponse mutableUser = adminUserService.createUser(
                new CreateUserRequest("Mutable User", "mutable@nero.dev", "CUSTOM_PARENT"));
        assertFalse(mutableUser.user().isImmutable());
        adminUserService.updateUserStatus(mutableUser.user().id(), false, immAdmin.getEmail());
        adminUserService.deleteUser(mutableUser.user().id(), immAdmin.getEmail());

        MockMultipartFile mutableFile = new MockMultipartFile(
                "file", "mutable-doc.md", "text/markdown",
                "# Mutable Doc\nNormal mutable content.".getBytes(StandardCharsets.UTF_8));
        var uploadedMut = documentService.upload(mutableFile, "CUSTOM_PARENT", immAdmin.getEmail());
        assertFalse(uploadedMut.isImmutable());
        documentService.deleteDocument(uploadedMut.id());
        assertFalse(documentRepository.existsById(uploadedMut.id()));
        roleHierarchyService.deleteRole(customParent.id());
        roleHierarchyService.clearCache();
    }
}
