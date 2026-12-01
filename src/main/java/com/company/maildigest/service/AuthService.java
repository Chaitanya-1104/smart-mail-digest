package com.company.maildigest.service;

import com.company.maildigest.entity.User;
import com.company.maildigest.repository.UserRepository;
import com.company.maildigest.security.AuthTokenService;
import com.company.maildigest.util.EncryptionUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

@Service
public class AuthService {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthTokenService tokenService;

    @Value("${auth.registration-key:}")
    private String registrationKey;

    @Value("${ENCRYPTION_KEY:#{systemProperties['ENCRYPTION_KEY']}}")
    private String encryptionKey;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthTokenService tokenService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
    }

    public String register(
            String emailInput,
            String password,
            String imapPassword,
            String providedRegistrationKey) throws Exception {
        if (registrationKey == null || registrationKey.isBlank()
                || !registrationKey.equals(providedRegistrationKey)) {
            throw new IllegalArgumentException("Registration is disabled or the invitation key is invalid");
        }

        String email = normalizeEmail(emailInput);
        validatePassword(password);
        User user = userRepository.findByEmailIgnoreCase(email).orElseGet(User::new);
        if (user.getPasswordHash() != null) {
            throw new IllegalArgumentException("An account already exists for this email");
        }

        String accountEmail = user.getEmail() == null ? email : user.getEmail();
        user.setEmail(accountEmail);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setIsActive(true);
        if (imapPassword != null && !imapPassword.isBlank()) {
            if (encryptionKey == null || encryptionKey.isBlank()) {
                throw new IllegalStateException("ENCRYPTION_KEY is required to store an IMAP password");
            }
            user.setImapPasswordEncrypted(EncryptionUtil.encrypt(imapPassword, encryptionKey));
        } else if (user.getImapPasswordEncrypted() == null) {
            user.setImapPasswordEncrypted("");
        }
        userRepository.save(user);
        return tokenService.create(accountEmail);
    }

    public String login(String emailInput, String password) {
        String email = normalizeEmail(emailInput);
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Invalid email or password");
        }
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new IllegalArgumentException("Invalid email or password"));
        if (!Boolean.TRUE.equals(user.getIsActive())
                || user.getPasswordHash() == null
                || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new IllegalArgumentException("Invalid email or password");
        }
        return tokenService.create(user.getEmail());
    }

    private String normalizeEmail(String emailInput) {
        if (emailInput == null || !EMAIL_PATTERN.matcher(emailInput.trim()).matches()) {
            throw new IllegalArgumentException("A valid email is required");
        }
        return emailInput.trim().toLowerCase(Locale.ROOT);
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Password must be between 12 and 72 characters");
        }
    }
}
