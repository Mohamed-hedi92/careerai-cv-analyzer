package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.repository.CvProfileRepository;
import com.moham.cv_analyzer.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AccountServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final CvProfileRepository profiles = mock(CvProfileRepository.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final AccountService service = new AccountService(users, profiles, encoder);

    private AppUser user() {
        AppUser user = mock(AppUser.class);
        when(user.getId()).thenReturn(7L);
        when(user.getPasswordHash()).thenReturn(encoder.encode("ein-langes-passwort"));
        when(users.findByEmail("max@example.com")).thenReturn(Optional.of(user));
        return user;
    }

    @Test
    void deletesTheProfilesFirstThenTheAccount() {
        AppUser user = user();

        service.deleteAccount(" Max@Example.com ", "ein-langes-passwort");

        InOrder order = inOrder(profiles, users);
        order.verify(profiles).deleteByOwner_Id(7L);
        order.verify(users).delete(user);
    }

    @Test
    void aWrongPasswordDeletesNothing() {
        user();

        assertThrows(AccountService.WrongPasswordException.class,
                () -> service.deleteAccount("max@example.com", "falsch"));

        verify(profiles, never()).deleteByOwner_Id(anyLong());
        verify(users, never()).delete(any());
    }
}
