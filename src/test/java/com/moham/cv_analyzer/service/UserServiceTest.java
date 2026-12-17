package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserServiceTest {

    private UserRepository repository;
    private UserService service;

    @BeforeEach
    void setUp() {
        repository = mock(UserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.encode(any())).thenReturn("hash");
        service = new UserService(repository, encoder);
    }

    @Test
    void registersANewAddress() {
        AppUser saved = mock(AppUser.class);
        when(repository.saveAndFlush(any())).thenReturn(saved);

        assertSame(saved, service.register(" Max@Example.com ", "ein-langes-passwort"));
    }

    @Test
    void rejectsAnAddressThatAlreadyExists() {
        when(repository.existsByEmail("max@example.com")).thenReturn(true);

        assertThrows(EmailAlreadyRegisteredException.class,
                () -> service.register("max@example.com", "ein-langes-passwort"));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void turnsASimultaneousDuplicateIntoTheSameAnswer() {
        // Both requests passed existsByEmail; the unique constraint stops the second.
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThrows(EmailAlreadyRegisteredException.class,
                () -> service.register("max@example.com", "ein-langes-passwort"));
    }
}
