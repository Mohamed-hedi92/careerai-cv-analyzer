package com.moham.cv_analyzer.service;

/**
 * The upload is not a PDF we accept (wrong file type, too many pages,
 * protected or damaged). The message is meant for the user; controllers
 * answer 400 with it.
 */
public class InvalidPdfException extends IllegalArgumentException {

    public InvalidPdfException(String message) {
        super(message);
    }

    public InvalidPdfException(String message, Throwable cause) {
        super(message, cause);
    }
}
