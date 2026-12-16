package com.moham.cv_analyzer.dto;

import java.util.List;

/**
 * @param warnings hints to check before sending, e.g. numbers or names that
 *                 are neither in the profile nor in the job advertisement
 */
public record CoverLetterResponse(
        String coverLetter,
        List<String> warnings
) {
}
