package com.moham.cv_analyzer.i18n;

import com.moham.cv_analyzer.dto.CoverLetterResponse;
import com.moham.cv_analyzer.service.CoverLetterReview;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ApiMessagesTest {

    @Test
    void translatesFixedMessages() {
        assertThat(ApiMessages.toEnglish("Bitte melde dich an.")).isEqualTo("Please log in.");
        assertThat(ApiMessages.toEnglish("Die Stellenanzeige ist zu lang (max. 10.000 Zeichen)."))
                .isEqualTo("The job ad is too long (max. 10,000 characters).");
    }

    @Test
    void translatesMessagesWithNumbers() {
        assertThat(ApiMessages.toEnglish("Zu viele Anfragen. Bitte versuche es in 30 Sekunden erneut."))
                .isEqualTo("Too many requests. Please try again in 30 seconds.");
        assertThat(ApiMessages.toEnglish("Das Profil ist zu groß (max. 50.000 Zeichen). Kürze lange Texte."))
                .isEqualTo("The profile is too large (max. 50,000 characters). Shorten long texts.");
        assertThat(ApiMessages.toEnglish("Das PDF hat mehr als 5 Seiten.")).isEqualTo("The PDF has more than 5 pages.");
    }

    @Test
    void translatesCoverLetterWarningsAndKeepsTheQuotedPassage() {
        String phrase = new CoverLetterReview.Issue("mit großer Leidenschaft", CoverLetterReview.IssueKind.PHRASE).warning();
        assertThat(ApiMessages.toEnglish(phrase))
                .isEqualTo("“mit großer Leidenschaft” sounds like an empty phrase. "
                        + "Better: a concrete example from your profile.");

        String unsupported = new CoverLetterReview.Issue("Kafka", CoverLetterReview.IssueKind.UNSUPPORTED).warning();
        assertThat(ApiMessages.toEnglish(unsupported)).isEqualTo("“Kafka”: your profile gives no evidence for this.");

        assertThat(ApiMessages.toEnglish(CoverLetterReview.repeatedPhraseWarning("habe ich REST-Services mit Java entwickelt")))
                .isEqualTo("“habe ich REST-Services mit Java entwickelt” appears twice in the letter. Once is enough.");

        assertThat(ApiMessages.toEnglish("„12 Projekte“: Die Zahl 12 steht nicht in deinem Profil."))
                .isEqualTo("“12 Projekte”: the number 12 is not in your profile.");
    }

    @Test
    void keepsUnknownMessages() {
        assertThat(ApiMessages.toEnglish("Etwas ganz Neues.")).isEqualTo("Etwas ganz Neues.");
        assertThat(ApiMessages.toEnglish(null)).isNull();
    }

    @Test
    void followsTheRequestLanguage() {
        assertThat(ApiMessages.wantsEnglish(Locale.ENGLISH)).isTrue();
        assertThat(ApiMessages.wantsEnglish(Locale.UK)).isTrue();
        assertThat(ApiMessages.wantsEnglish(Locale.GERMAN)).isFalse();

        MockHttpServletRequest english = new MockHttpServletRequest();
        english.addHeader("Accept-Language", "en");
        assertThat(ApiMessages.forRequest("Zugriff verweigert.", english)).isEqualTo("Access denied.");

        MockHttpServletRequest german = new MockHttpServletRequest();
        german.addHeader("Accept-Language", "de");
        assertThat(ApiMessages.forRequest("Zugriff verweigert.", german)).isEqualTo("Zugriff verweigert.");

        // No header: the container's default locale (often English) must not switch the language.
        MockHttpServletRequest noHeader = new MockHttpServletRequest();
        assertThat(noHeader.getLocale()).isEqualTo(Locale.ENGLISH);
        assertThat(ApiMessages.forRequest("Zugriff verweigert.", noHeader)).isEqualTo("Zugriff verweigert.");
    }

    @Test
    void adviceTranslatesErrorsFieldsAndWarningsButNotContent() {
        Object error = ApiMessageTranslationAdvice.translate(Map.of(
                "error", "Bitte gib ein Passwort ein.",
                "fields", Map.of("password", "Bitte gib ein Passwort ein.")));
        assertThat(error).isEqualTo(Map.of(
                "error", "Please enter a password.",
                "fields", Map.of("password", "Please enter a password.")));

        CoverLetterResponse letter = (CoverLetterResponse) ApiMessageTranslationAdvice.translate(new CoverLetterResponse(
                "Bitte melde dich an.",
                List.of("Die zusätzliche Faktenprüfung war gerade nicht möglich. Prüfe den Text bitte besonders genau."),
                List.of("maßgeblich")));
        // The letter and the corrections are the user's text, not messages.
        assertThat(letter.coverLetter()).isEqualTo("Bitte melde dich an.");
        assertThat(letter.corrections()).containsExactly("maßgeblich");
        assertThat(letter.warnings()).containsExactly(
                "The extra fact check was not possible just now. Please check the text especially carefully.");
    }
}
