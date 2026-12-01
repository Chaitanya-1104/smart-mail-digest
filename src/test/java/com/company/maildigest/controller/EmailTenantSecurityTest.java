package com.company.maildigest.controller;

import com.company.maildigest.repository.EmailMessageRepository;
import com.company.maildigest.config.SecurityConfig;
import com.company.maildigest.security.AuthTokenService;
import com.company.maildigest.security.BearerTokenFilter;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@WebMvcTest(EmailRestController.class)
@Import({SecurityConfig.class, BearerTokenFilter.class})
class EmailTenantSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EmailMessageRepository emailRepository;

    @MockitoBean
    private AuthTokenService authTokenService;

    @Test
    void rejectsRequestsWithoutBearerAuthentication() throws Exception {
        mockMvc.perform(get("/api/emails"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectsOperationalMetricsWithBearerAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void allowsUnauthenticatedHealthProbeRequests() throws Exception {
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(result -> assertNotEquals(
                        401, result.getResponse().getStatus()));
    }

    @Test
    void rejectsInvalidBearerTokens() throws Exception {
        when(authTokenService.authenticate("invalid-token")).thenReturn(null);

        mockMvc.perform(get("/api/emails")
                        .header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void callerCannotChooseAnotherTenantThroughQueryParameter() throws Exception {
        when(authTokenService.authenticate("valid-token")).thenReturn("alice@example.com");
        when(emailRepository.findPageByUserAndFilters(
                eq("alice@example.com"), any(), any(), isNull(), isNull(), any()))
                .thenAnswer(invocation -> {
                    var pageable = invocation.getArgument(5,
                            org.springframework.data.domain.Pageable.class);
                    return new PageImpl<>(List.of(), pageable, 4);
                });

        mockMvc.perform(get("/api/emails")
                        .queryParam("userEmail", "bob@example.com")
                        .queryParam("page", "2")
                        .queryParam("limit", "1")
                        .header("Authorization", "Bearer valid-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.pageSize").value(1))
                .andExpect(jsonPath("$.hasNext").value(true));

        org.mockito.ArgumentCaptor<org.springframework.data.domain.Pageable> pageableCaptor =
                org.mockito.ArgumentCaptor.forClass(org.springframework.data.domain.Pageable.class);
        verify(emailRepository).findPageByUserAndFilters(
                eq("alice@example.com"), any(), any(), isNull(), isNull(), pageableCaptor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(2, pageableCaptor.getValue().getPageNumber());
        org.junit.jupiter.api.Assertions.assertEquals(1, pageableCaptor.getValue().getPageSize());
        org.junit.jupiter.api.Assertions.assertEquals(2, pageableCaptor.getValue().getOffset());
    }
}
