package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.dto.ChatResponse;
import com.abhijeetydv.silobackend.dto.ResponseStatus;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.RoleHierarchyRepository;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtService;
import com.abhijeetydv.silobackend.service.ChatService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Verifies real embedded Tomcat SSE authentication and async dispatch completion without mutating silo_test_db.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.autoconfigure.exclude="
                        + "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
                        + "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,"
                        + "org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration,"
                        + "org.springframework.ai.vectorstore.pgvector.autoconfigure.PgVectorStoreAutoConfiguration"
        }
)
@ActiveProfiles("test")
class ChatControllerTomcatStreamIntegrationTest {

    @LocalServerPort
    private int port;

    @MockitoBean
    private ChatService chatService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private RoleRepository roleRepository;

    @MockitoBean
    private RoleHierarchyRepository roleHierarchyRepository;

    @MockitoBean
    private DocumentRepository documentRepository;

    @MockitoBean
    private ConversationRepository conversationRepository;

    @MockitoBean
    private org.springframework.ai.vectorstore.VectorStore vectorStore;

    @MockitoBean
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Test
    void rejectsUnauthenticatedStreamRequestWith401OnRealTomcat() throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/chat/stream"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"question\":\"hi\"}"))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(401, response.statusCode());
    }

    @Test
    void streamsAndCompletesAsyncSseRequestWithValidJwtOnRealTomcat() throws Exception {
        RoleEntity internRole = RoleEntity.builder()
                .id(1L).name("INTERN").displayName("Intern").active(true).isAdmin(false).build();
        when(jwtService.parseToken("valid-tomcat-jwt"))
                .thenReturn(Optional.of(new JwtService.JwtPrincipal("ron@silo.dev", "INTERN", 0)));
        when(userRepository.findByEmail("ron@silo.dev"))
                .thenReturn(Optional.of(User.builder().id(1L).email("ron@silo.dev").role(internRole).tokenVersion(0).build()));

        when(chatService.streamAsk(eq("hi"), any(), any(), eq("ron@silo.dev"), eq("INTERN"))).thenAnswer(inv -> {
            SseEmitter emitter = new SseEmitter(5_000L);
            CompletableFuture.runAsync(() -> {
                try {
                    Thread.sleep(50L);
                    emitter.send(SseEmitter.event()
                            .name("token")
                            .data(Map.of("text", "Hey Ron!"), MediaType.APPLICATION_JSON));
                    emitter.send(SseEmitter.event()
                            .name("done")
                            .data(new ChatResponse(ResponseStatus.ANSWERED, "Hey Ron!", List.of(), false),
                                    MediaType.APPLICATION_JSON));
                    emitter.complete();
                } catch (Exception ex) {
                    emitter.completeWithError(ex);
                }
            });
            return emitter;
        });

        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/chat/stream"))
                .header("Authorization", "Bearer valid-tomcat-jwt")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"question\":\"hi\"}"))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("event:token"));
        assertTrue(response.body().contains("Hey Ron!"));
        assertTrue(response.body().contains("event:done"));
    }
}
