package com.moham.cv_analyzer.service;

/** Registration with an e-mail address that already has an account. Answered with 409. */
public class EmailAlreadyRegisteredException extends RuntimeException {

    public EmailAlreadyRegisteredException() {
        super("Diese E-Mail-Adresse ist bereits registriert.");
    }
}
