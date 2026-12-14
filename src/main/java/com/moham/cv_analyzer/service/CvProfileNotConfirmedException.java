package com.moham.cv_analyzer.service;

public class CvProfileNotConfirmedException extends RuntimeException {

    public CvProfileNotConfirmedException(String message) {
        super(message);
    }
}