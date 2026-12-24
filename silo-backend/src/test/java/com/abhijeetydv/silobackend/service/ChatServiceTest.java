package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.ChatResponse;
import com.abhijeetydv.silobackend.model.Role;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    @Mock
    private VectorStore vectorStore;

    @Mock
    private ChatClient chatClient;

    @Mock
    private UserRepository userRepository;

    @Test
    void shortCircuitsWithoutCallingLlmWhenNoPermittedChunksMatch() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        ChatService chatService = new ChatService(vectorStore, chatClient, userRepository);
        ChatResponse response = chatService.ask("How do I reset the prod DB?", "intern@silo.dev", Role.INTERN);

        assertTrue(response.insufficientContext());
        assertTrue(response.citations().isEmpty());
        verifyNoInteractions(chatClient);

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        assertEquals(
                new FilterExpressionBuilder().in("role", "INTERN").build(),
                captor.getValue().getFilterExpression());
    }

    @Test
    void buildsDeterministicRoleFilterExpressions() {
        ChatService chatService = new ChatService(vectorStore, chatClient, userRepository);

        assertEquals(
                new FilterExpressionBuilder().in("role", "INTERN").build(),
                chatService.buildRoleFilter(Role.INTERN));
        assertEquals(
                new FilterExpressionBuilder().in("role", "INTERN", "BACKEND").build(),
                chatService.buildRoleFilter(Role.BACKEND));
        assertEquals(
                new FilterExpressionBuilder().in("role", "INTERN", "BACKEND", "ADMIN").build(),
                chatService.buildRoleFilter(Role.ADMIN));
    }

    @Test
    void respondsNaturallyToSimpleGreetingsWithoutVectorSearch() {
        when(userRepository.findByEmail("ada@silo.dev"))
                .thenReturn(Optional.of(User.builder().name("Ada").email("ada@silo.dev").role(Role.INTERN).build()));
        ChatService chatService = new ChatService(vectorStore, chatClient, userRepository);

        ChatResponse response = chatService.ask("hi", "ada@silo.dev", Role.INTERN);

        assertFalse(response.insufficientContext());
        assertTrue(response.citations().isEmpty());
        assertEquals(
                "Hi Ada! I'm Silo, your engineering docs assistant. Ask me a question about the docs or runbooks.",
                response.answer());
        verifyNoInteractions(vectorStore, chatClient);
    }
}
