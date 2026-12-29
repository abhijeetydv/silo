package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.dto.ChatResponse;
import com.abhijeetydv.silobackend.dto.ResponseStatus;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtAuthFilter;
import com.abhijeetydv.silobackend.security.JwtService;
import com.abhijeetydv.silobackend.security.SecurityConfig;
import com.abhijeetydv.silobackend.service.ChatService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChatController.class)
@Import({SecurityConfig.class, JwtAuthFilter.class})
class ChatControllerStreamSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChatService chatService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void rejectsUnauthenticatedStreamRequestsWith401() throws Exception {
        mockMvc.perform(post("/api/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"hi\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void streamsAuthenticatedResponseAndRetainsSecurityAcrossAsyncDispatch() throws Exception {
        RoleEntity internRole = RoleEntity.builder()
                .id(1L).name("INTERN").displayName("Intern").active(true).isAdmin(false).build();
        when(jwtService.parseToken("valid-jwt"))
                .thenReturn(Optional.of(new JwtService.JwtPrincipal("ron@silo.dev", "INTERN", 0)));
        when(userRepository.findByEmail("ron@silo.dev"))
                .thenReturn(Optional.of(User.builder().id(1L).email("ron@silo.dev").role(internRole).tokenVersion(0).build()));

        SseEmitter emitter = new SseEmitter(5_000L);
        emitter.send(SseEmitter.event().name("token").data("{\"text\":\"Hey Ron!\"}", MediaType.APPLICATION_JSON));
        emitter.send(SseEmitter.event().name("done").data(
                new ChatResponse(ResponseStatus.ANSWERED, "Hey Ron!", List.of(), false),
                MediaType.APPLICATION_JSON));
        emitter.complete();

        when(chatService.streamAsk(eq("hi"), any(), any(), eq("ron@silo.dev"), eq("INTERN"))).thenReturn(emitter);

        MvcResult mvcResult = mockMvc.perform(post("/api/chat/stream")
                        .header("Authorization", "Bearer valid-jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"hi\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("event:token")))
                .andExpect(content().string(containsString("event:done")));
    }
}
