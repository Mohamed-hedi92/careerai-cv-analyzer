package com.moham.cv_analyzer.dto;

import java.util.List;

/**
 * @param warnings hints to check before sending, e.g. numbers or names that
 *                 are neither in the profile nor in the job advertisement
 * @param corrections passages the automatic correction round removed or
 *                    reworded, e.g. "maßgeblich" or "Rufbereitschaften"
 */
public record CoverLetterResponse(
        String coverLetter,
        List<String> warnings,
        List<String> corrections
) {
}
