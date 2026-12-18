package com.moham.cv_analyzer.service;

/** A profile whose JSON is larger than {@link CvProfileService#MAX_PROFILE_JSON_LENGTH}. */
public class ProfileTooLargeException extends RuntimeException {

    public ProfileTooLargeException(String message) {
        super(message);
    }
}
