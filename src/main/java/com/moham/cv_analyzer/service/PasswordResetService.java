package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.model.PasswordResetToken;
import com.moham.cv_analyzer.repository.PasswordResetTokenRepository;
import com.moham.cv_analyzer.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

/**
 * "Forgot password": a one-time link by e-mail, valid for one hour.
 *
 * <p>Whether an account exists is never visible to the caller: the request
 * always gets the same answer at once, and looking up the account and
 * sending the mail happen afterwards on another thread.
 */
@Service
public class PasswordResetService {

    /** The link is unknown, used or expired. */
    public static class InvalidResetTokenException extends RuntimeException {
        public InvalidResetTokenException() {
            super("Der Link ist ungültig oder abgelaufen. Fordere einen neuen an.");
        }
    }

    static final Duration VALIDITY = Duration.ofHours(1);
    /** At most one mail per account in this time, so the form cannot flood an inbox. */
    static final Duration RESEND_PAUSE = Duration.ofMinutes(2);

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final ObjectProvider<JavaMailSender> mailSender;
    private final TaskExecutor taskExecutor;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final String publicUrl;
    private final String mailFrom;

    public PasswordResetService(
            UserRepository userRepository,
            PasswordResetTokenRepository tokenRepository,
            PasswordEncoder passwordEncoder,
            ObjectProvider<JavaMailSender> mailSender,
            @Qualifier("applicationTaskExecutor") TaskExecutor taskExecutor,
            TransactionTemplate transactions,
            Optional<Clock> clock,
            @Value("${app.public-url:http://localhost:3000}") String publicUrl,
            @Value("${app.mail.from:}") String mailFrom
    ) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.mailSender = mailSender;
        this.taskExecutor = taskExecutor;
        this.transactions = transactions;
        this.clock = clock.orElse(Clock.systemUTC());
        this.publicUrl = publicUrl.replaceAll("/+$", "");
        this.mailFrom = mailFrom;
    }

    /** Starts a reset in the background. Returns at once, whether or not the account exists. */
    public void requestReset(String email, boolean english) {
        if (email == null || email.isBlank()) {
            return;
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        taskExecutor.execute(() -> {
            try {
                createAndSend(normalized, english);
            } catch (RuntimeException e) {
                // No address and no token in the log.
                log.warn("Password reset mail could not be sent: {}", e.getClass().getSimpleName());
            }
        });
    }

    /** Creates a token and mails the link. Package-private for tests (runs synchronously). */
    void createAndSend(String normalizedEmail, boolean english) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            log.warn("Password reset requested, but no mail server is configured (MAIL_HOST).");
            return;
        }

        String token = transactions.execute(status -> {
            Instant now = clock.instant();
            tokenRepository.deleteExpired(now);
            AppUser user = userRepository.findByEmail(normalizedEmail).orElse(null);
            if (user == null || tokenRepository.existsByUserIdAndCreatedAtAfter(user.getId(), now.minus(RESEND_PAUSE))) {
                return null;
            }
            // Only the newest link works.
            tokenRepository.deleteAllForUser(user.getId());
            String newToken = newToken();
            tokenRepository.save(new PasswordResetToken(user.getId(), hash(newToken), now, now.plus(VALIDITY)));
            return newToken;
        });
        if (token == null) {
            return;
        }

        SimpleMailMessage mail = new SimpleMailMessage();
        if (!mailFrom.isBlank()) {
            mail.setFrom(mailFrom.trim());
        }
        mail.setTo(normalizedEmail);
        // The token in the fragment (#): browsers send it to no server, not even ours.
        String link = publicUrl + "/#reset=" + token;
        if (english) {
            mail.setSubject("CareerAI: reset your password");
            mail.setText("""
                    Hello,

                    a new password was requested for your CareerAI account. Set it with this link:

                    %s

                    The link works once and for one hour. If this was not you, ignore this e-mail; your password stays as it is.

                    CareerAI
                    """.formatted(link));
        } else {
            mail.setSubject("CareerAI: Passwort zurücksetzen");
            mail.setText("""
                    Hallo,

                    für dein CareerAI-Konto wurde ein neues Passwort angefordert. Über diesen Link legst du es fest:

                    %s

                    Der Link gilt eine Stunde und nur einmal. Wenn du das nicht warst, ignoriere diese E-Mail; dein Passwort bleibt dann unverändert.

                    CareerAI
                    """.formatted(link));
        }
        try {
            sender.send(mail);
        } catch (MailException e) {
            log.warn("Password reset mail could not be sent: {}", e.getClass().getSimpleName());
        }
    }

    /**
     * Sets the new password if the token is valid, and uses the token up.
     *
     * @throws InvalidResetTokenException unknown, used or expired link
     * @throws IllegalArgumentException   the new password breaks the rules
     */
    @Transactional
    public void resetPassword(String token, String newPassword) {
        if (token == null || token.isBlank() || token.length() > 100) {
            throw new InvalidResetTokenException();
        }
        PasswordResetToken stored = tokenRepository.findByTokenHash(hash(token.trim()))
                .orElseThrow(InvalidResetTokenException::new);
        if (!stored.getExpiresAt().isAfter(clock.instant())) {
            throw new InvalidResetTokenException();
        }

        UserService.checkPasswordRules(newPassword);

        AppUser user = userRepository.findById(stored.getUserId())
                .orElseThrow(InvalidResetTokenException::new);
        user.changePasswordHash(passwordEncoder.encode(newPassword));
        tokenRepository.deleteAllForUser(user.getId());
    }

    static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing", e);
        }
    }
}
