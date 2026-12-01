package com.company.maildigest.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;

@Service
public class AuthTokenService {

    private static final String VERSION = "v1";
    private static final long TOKEN_LIFETIME_SECONDS = 12 * 60 * 60;
    private final byte[] signingKey;

    public AuthTokenService(@Value("${auth.token.secret:}") String configuredSecret) {
        if (configuredSecret == null || configuredSecret.isBlank()) {
            signingKey = new byte[32];
            new SecureRandom().nextBytes(signingKey);
        } else {
            byte[] configuredBytes = configuredSecret.getBytes(StandardCharsets.UTF_8);
            if (configuredBytes.length < 32) {
                throw new IllegalStateException("AUTH_TOKEN_SECRET must be at least 32 bytes");
            }
            signingKey = configuredBytes;
        }
    }

    public String create(String email) {
        long expiresAt = Instant.now().getEpochSecond() + TOKEN_LIFETIME_SECONDS;
        String payload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                (email + "\n" + expiresAt).getBytes(StandardCharsets.UTF_8));
        String unsignedToken = VERSION + "." + payload;
        return unsignedToken + "." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(sign(unsignedToken));
    }

    public String authenticate(String token) {
        if (token == null) {
            return null;
        }
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 3 || !VERSION.equals(parts[0])) {
                return null;
            }
            String unsignedToken = parts[0] + "." + parts[1];
            byte[] suppliedSignature = Base64.getUrlDecoder().decode(parts[2]);
            if (!MessageDigest.isEqual(sign(unsignedToken), suppliedSignature)) {
                return null;
            }
            String payload = new String(
                    Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
            String[] claims = payload.split("\n", -1);
            if (claims.length != 2 || claims[0].isBlank()
                    || Long.parseLong(claims[1]) <= Instant.now().getEpochSecond()) {
                return null;
            }
            return claims[0];
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private byte[] sign(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingKey, "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to sign authentication token", e);
        }
    }
}
