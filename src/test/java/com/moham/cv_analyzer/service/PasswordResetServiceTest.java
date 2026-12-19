package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.model.PasswordResetToken;
import com.moham.cv_analyzer.repository.PasswordResetTokenRepository;
import com.moham.cv_analyzer.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PasswordResetServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-20T10:00:00Z");

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordResetTokenRepository tokens = mock(PasswordResetTokenRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final JavaMailSender mail = mock(JavaMailSender.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<JavaMailSender> mailProvider = mock(ObjectProvider.class);
    private final AppUser user = mock(AppUser.class);

    private PasswordResetService service;

    @BeforeEach
    void setUp() {
        when(mailProvider.getIfAvailable()).thenReturn(mail);
        when(user.getId()).thenReturn(7L);
        when(users.findByEmail("max@example.com")).thenReturn(Optional.of(user));
        when(encoder.encode(any())).thenReturn("new-hash");
        service = new PasswordResetService(
                users, tokens, encoder, mailProvider,
                Runnable::run,
                new TransactionTemplate(mock(PlatformTransactionManager.class)),
                Optional.of(Clock.fixed(NOW, ZoneOffset.UTC)),
                "https://careerai.example.ts.net/",
                "careerai@example.com");
    }

    @Test
    void mailsALinkAndStoresOnlyTheHashOfTheToken() {
        service.requestReset("  Max@Example.com ", false);

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(sent.capture());
        assertThat(sent.getValue().getTo()).containsExactly("max@example.com");
        assertThat(sent.getValue().getSubject()).isEqualTo("CareerAI: Passwort zurücksetzen");

        Matcher link = Pattern.compile("https://careerai\\.example\\.ts\\.net/#reset=([A-Za-z0-9_-]{43})")
                .matcher(sent.getValue().getText());
        assertThat(link.find()).isTrue();
        String token = link.group(1);

        ArgumentCaptor<PasswordResetToken> saved = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(tokens).save(saved.capture());
        assertThat(saved.getValue().getTokenHash())
                .isEqualTo(PasswordResetService.hash(token))
                .isNotEqualTo(token);
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(PasswordResetService.VALIDITY));
        verify(tokens).deleteAllForUser(7L);
    }

    @Test
    void writesInEnglishWhenAsked() {
        service.requestReset("max@example.com", true);

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(sent.capture());
        assertThat(sent.getValue().getSubject()).isEqualTo("CareerAI: reset your password");
    }

    @Test
    void sendsNothingForAnUnknownAddress() {
        service.requestReset("niemand@example.com", false);

        verify(mail, never()).send(any(SimpleMailMessage.class));
        verify(tokens, never()).save(any());
    }

    @Test
    void sendsAtMostOneMailPerPause() {
        when(tokens.existsByUserIdAndCreatedAtAfter(7L, NOW.minus(PasswordResetService.RESEND_PAUSE))).thenReturn(true);

        service.requestReset("max@example.com", false);

        verify(mail, never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void withoutAMailServerNothingIsStored() {
        when(mailProvider.getIfAvailable()).thenReturn(null);

        service.requestReset("max@example.com", false);

        verify(tokens, never()).save(any());
    }

    @Test
    void aValidTokenSetsTheNewPasswordAndIsUsedUp() {
        String token = PasswordResetService.newToken();
        when(tokens.findByTokenHash(PasswordResetService.hash(token)))
                .thenReturn(Optional.of(new PasswordResetToken(7L, PasswordResetService.hash(token), NOW, NOW.plusSeconds(60))));
        when(users.findById(7L)).thenReturn(Optional.of(user));

        service.resetPassword(token, "ein-neues-langes-passwort");

        verify(user).changePasswordHash("new-hash");
        verify(tokens).deleteAllForUser(7L);
    }

    @Test
    void anExpiredTokenIsRejected() {
        String token = PasswordResetService.newToken();
        when(tokens.findByTokenHash(PasswordResetService.hash(token)))
                .thenReturn(Optional.of(new PasswordResetToken(7L, PasswordResetService.hash(token), NOW.minusSeconds(7200), NOW)));

        assertThatThrownBy(() -> service.resetPassword(token, "ein-neues-langes-passwort"))
                .isInstanceOf(PasswordResetService.InvalidResetTokenException.class);
        verify(user, never()).changePasswordHash(any());
    }

    @Test
    void anUnknownTokenIsRejected() {
        assertThatThrownBy(() -> service.resetPassword("gibt-es-nicht", "ein-neues-langes-passwort"))
                .isInstanceOf(PasswordResetService.InvalidResetTokenException.class);
    }

    @Test
    void aTooShortPasswordKeepsTheToken() {
        String token = PasswordResetService.newToken();
        when(tokens.findByTokenHash(PasswordResetService.hash(token)))
                .thenReturn(Optional.of(new PasswordResetToken(7L, PasswordResetService.hash(token), NOW, NOW.plusSeconds(60))));

        assertThatThrownBy(() -> service.resetPassword(token, "kurz"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Das Passwort muss mindestens 12 Zeichen enthalten.");
        verify(tokens, never()).deleteAllForUser(any());
    }
}
