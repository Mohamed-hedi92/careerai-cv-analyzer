package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.repository.CvProfileRepository;
import com.moham.cv_analyzer.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.NoSuchElementException;

/** Deletes an account and everything stored for it. */
@Service
public class AccountService {

    /** The password did not match: nothing was deleted. */
    public static class WrongPasswordException extends RuntimeException {
        public WrongPasswordException() {
            super("Das Passwort ist falsch. Dein Konto wurde nicht gelöscht.");
        }
    }

    private final UserRepository userRepository;
    private final CvProfileRepository cvProfileRepository;
    private final PasswordEncoder passwordEncoder;

    public AccountService(UserRepository userRepository,
                          CvProfileRepository cvProfileRepository,
                          PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.cvProfileRepository = cvProfileRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Deletes the user's CV profiles and the account, in one transaction.
     * The password is asked again, so an open session alone (a borrowed
     * laptop) cannot delete the account.
     */
    @Transactional
    public void deleteAccount(String email, String password) {
        AppUser user = userRepository.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new NoSuchElementException("Account not found."));

        if (password == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new WrongPasswordException();
        }

        cvProfileRepository.deleteByOwner_Id(user.getId());
        userRepository.delete(user);
    }
}
