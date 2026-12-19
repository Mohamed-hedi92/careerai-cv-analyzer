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
            this("Das Passwort ist falsch. Dein Konto wurde nicht gelöscht.");
        }

        public WrongPasswordException(String message) {
            super(message);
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

    /**
     * Sets a new password for the logged-in user. The current one is asked
     * again, as for deleting the account.
     *
     * @throws WrongPasswordException   the current password does not match
     * @throws IllegalArgumentException the new password breaks the rules
     */
    @Transactional
    public void changePassword(String email, String currentPassword, String newPassword) {
        AppUser user = userRepository.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new NoSuchElementException("Account not found."));

        if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new WrongPasswordException("Das aktuelle Passwort ist falsch.");
        }
        UserService.checkPasswordRules(newPassword);

        user.changePasswordHash(passwordEncoder.encode(newPassword));
    }
}
