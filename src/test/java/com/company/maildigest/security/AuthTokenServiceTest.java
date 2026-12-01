package com.company.maildigest.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AuthTokenServiceTest {

    private final AuthTokenService tokenService =
            new AuthTokenService("0123456789abcdef0123456789abcdef");

    @Test
    void roundTripsAnAuthenticatedEmail() {
        String token = tokenService.create("person@example.com");

        assertEquals("person@example.com", tokenService.authenticate(token));
    }

    @Test
    void rejectsTamperedTokens() {
        String token = tokenService.create("person@example.com");
        String tampered = token.substring(0, token.length() - 1)
                + (token.endsWith("a") ? "b" : "a");

        assertNull(tokenService.authenticate(tampered));
    }

    @Test
    void rejectsMalformedTokens() {
        assertNull(tokenService.authenticate("not-a-token"));
    }
}
