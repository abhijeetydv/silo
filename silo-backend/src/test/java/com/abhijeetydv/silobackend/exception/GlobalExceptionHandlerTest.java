package com.abhijeetydv.silobackend.exception;

import com.abhijeetydv.silobackend.dto.ChatRequest;
import jakarta.validation.Valid;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestExceptionController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void dataIntegrityViolationReturns409WithoutSqlDetails() throws Exception {
        mockMvc.perform(get("/test/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Request conflicts with existing data."))
                .andExpect(content().string(not(containsString("duplicate key"))));
    }

    @Test
    void methodArgumentNotValidReturns400WithFieldMessage() throws Exception {
        String tooLong = "x".repeat(2001);
        String body = "{\"question\":\"" + tooLong + "\"}";

        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Question must be at most 2000 characters"));
    }

    @Test
    void nonTransientAiExceptionReturns503WithoutProviderSecret() throws Exception {
        mockMvc.perform(get("/test/ai-non-transient"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("AI service is temporarily unavailable. Please try again later."))
                .andExpect(content().string(not(containsString("sk-secret"))));
    }

    @Test
    void transientAiExceptionReturns503() throws Exception {
        mockMvc.perform(get("/test/ai-transient"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("AI service is temporarily unavailable. Please try again later."));
    }

    @Test
    void restClientExceptionReturns502() throws Exception {
        mockMvc.perform(get("/test/rest-client"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("AI service is temporarily unavailable. Please try again later."));
    }

    @Test
    void responseStatusExceptionIsPreserved() throws Exception {
        mockMvc.perform(get("/test/status").param("code", "404"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/test/status").param("code", "401"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/test/status").param("code", "403"))
                .andExpect(status().isForbidden());
    }

    @RestController
    static class TestExceptionController {

        @GetMapping("/test/conflict")
        void conflict() {
            throw new DataIntegrityViolationException("duplicate key value violates unique constraint");
        }

        @PostMapping("/test/validate")
        void validate(@Valid @RequestBody ChatRequest request) {
        }

        @GetMapping("/test/ai-non-transient")
        void nonTransientAi() {
            throw new NonTransientAiException("Invalid API key sk-secret-12345");
        }

        @GetMapping("/test/ai-transient")
        void transientAi() {
            throw new TransientAiException("Rate limit upstream");
        }

        @GetMapping("/test/rest-client")
        void restClient() {
            throw new RestClientException("Connection refused");
        }

        @GetMapping("/test/status")
        void statusEndpoint(@RequestParam int code) {
            throw new ResponseStatusException(HttpStatus.valueOf(code), "Explicit status");
        }
    }
}
