
package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class UserService {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * The rules for every new password (registration, change, reset):
     * at least 12 characters, at most 72 UTF-8 bytes (BCrypt ignores the rest).
     */
    public static void checkPasswordRules(String password) {
        if (password == null || password.length() < 12) {
            throw new IllegalArgumentException(
                    "Das Passwort muss mindestens 12 Zeichen enthalten."
            );
        }

        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException(
                    "Das Passwort darf maximal 72 UTF-8-Bytes enthalten."
            );
        }
    }

    @Transactional
    public AppUser register(String email, String password) {

        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("E-Mail-Adresse ist erforderlich.");
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);

        if (normalizedEmail.length() > 255
                || !EMAIL_PATTERN.matcher(normalizedEmail).matches()) {
            throw new IllegalArgumentException(
                    "Bitte gib eine gültige E-Mail-Adresse ein."
            );
        }

        checkPasswordRules(password);

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new EmailAlreadyRegisteredException();
        }

        String passwordHash = passwordEncoder.encode(password);

        AppUser user = new AppUser(normalizedEmail, passwordHash);

        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            // Two registrations with the same address at the same moment: the
            // unique constraint stops the second one. Same answer as above.
            throw new EmailAlreadyRegisteredException();
        }
    }
}
