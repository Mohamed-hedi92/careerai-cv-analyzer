package com.moham.cv_analyzer.i18n;

import jakarta.servlet.http.HttpServletRequest;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * English versions of the messages the API sends to the user.
 *
 * <p>The code writes its messages in German; that text is also the key here,
 * like in the frontend's i18n.en.json. When a request asks for English
 * (header {@code Accept-Language: en}), {@link ApiMessageTranslationAdvice}
 * and the filters replace the German text. A message without an English
 * version stays German, so a missing entry never hides an error.
 */
public final class ApiMessages {

    private ApiMessages() {
    }

    /**
     * True when the client asked for English. Without an Accept-Language
     * header the servlet container reports its own default locale, which
     * may well be English; German stays the default then.
     */
    public static boolean wantsEnglish(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        String header = request.getHeader("Accept-Language");
        return header != null && !header.isBlank() && wantsEnglish(request.getLocale());
    }

    public static boolean wantsEnglish(Locale locale) {
        return locale != null && "en".equals(locale.getLanguage());
    }

    /** The message for the given request: English if asked for, otherwise unchanged. */
    public static String forRequest(String german, HttpServletRequest request) {
        return wantsEnglish(request) ? toEnglish(german) : german;
    }

    /** English version of a German API message, or the message itself if none is known. */
    public static String toEnglish(String german) {
        if (german == null) {
            return null;
        }
        String exact = EXACT.get(german);
        if (exact != null) {
            return exact;
        }
        for (Rule rule : PATTERNS) {
            Matcher matcher = rule.pattern().matcher(german);
            if (matcher.matches()) {
                return rule.english().apply(matcher);
            }
        }
        return german;
    }

    private record Rule(Pattern pattern, Function<Matcher, String> english) {
    }

    private static Rule rule(String regex, Function<Matcher, String> english) {
        return new Rule(Pattern.compile(regex, Pattern.DOTALL), english);
    }

    /** "50.000" (German) -> "50,000" (English). */
    private static String englishNumber(String germanNumber) {
        return germanNumber.replace('.', ',');
    }

    /** A passage of the letter, quoted English-style. */
    private static String quoted(Matcher matcher) {
        return "“" + matcher.group(1) + "”";
    }

    private static final Map<String, String> EXACT = Map.ofEntries(
            // Sign-in, registration, account
            Map.entry("Bitte melde dich an.", "Please log in."),
            Map.entry("Zugriff verweigert.", "Access denied."),
            Map.entry("Registrierung erfolgreich.", "Registration complete."),
            Map.entry("Login erfolgreich.", "Logged in."),
            Map.entry("Benutzer ist angemeldet.", "User is logged in."),
            Map.entry("E-Mail-Adresse oder Passwort ist falsch.", "Email address or password is wrong."),
            Map.entry("Der Einladungscode ist falsch. Frag die Person, die dich eingeladen hat.",
                    "The invite code is wrong. Ask the person who invited you."),
            Map.entry("Diese E-Mail-Adresse ist bereits registriert.", "This email address is already registered."),
            Map.entry("E-Mail-Adresse ist erforderlich.", "An email address is required."),
            Map.entry("Bitte gib eine gültige E-Mail-Adresse ein.", "Please enter a valid email address."),
            Map.entry("Das Passwort muss mindestens 12 Zeichen enthalten.", "The password must have at least 12 characters."),
            Map.entry("Das Passwort darf maximal 72 UTF-8-Bytes enthalten.", "The password may have at most 72 UTF-8 bytes."),
            Map.entry("Bitte gib eine E-Mail-Adresse ein.", "Please enter an email address."),
            Map.entry("Die E-Mail-Adresse ist zu lang.", "The email address is too long."),
            Map.entry("Bitte gib ein Passwort ein.", "Please enter a password."),
            Map.entry("Bitte gib dein Passwort ein.", "Please enter your password."),
            Map.entry("Das Passwort ist zu lang.", "The password is too long."),
            Map.entry("Der Einladungscode ist zu lang.", "The invite code is too long."),
            Map.entry("Bitte gib E-Mail-Adresse und Passwort ein.", "Please enter email address and password."),
            Map.entry("Das Passwort ist falsch. Dein Konto wurde nicht gelöscht.",
                    "The password is wrong. Your account was not deleted."),
            Map.entry("Dieses Konto gibt es nicht mehr.", "This account no longer exists."),
            Map.entry("Dein Konto und alle Profile wurden gelöscht.", "Your account and all profiles have been deleted."),
            Map.entry("Benutzer wurde nicht gefunden.", "User not found."),
            Map.entry("Bitte gib dein aktuelles Passwort ein.", "Please enter your current password."),
            Map.entry("Bitte gib ein neues Passwort ein.", "Please enter a new password."),
            Map.entry("Das aktuelle Passwort ist falsch.", "The current password is wrong."),
            Map.entry("Dein Passwort wurde geändert.", "Your password has been changed."),
            Map.entry("Dein Passwort wurde geändert. Melde dich mit dem neuen an.",
                    "Your password has been changed. Log in with the new one."),
            Map.entry("Der Link ist ungültig oder abgelaufen. Fordere einen neuen an.",
                    "The link is invalid or has expired. Request a new one."),
            Map.entry("Wenn es ein Konto mit dieser Adresse gibt, ist eine E-Mail mit einem Link unterwegs. Er gilt eine Stunde.",
                    "If there is an account with this address, an e-mail with a link is on its way. It works for one hour."),
            Map.entry("Angemeldeter Benutzer nicht gefunden.", "Logged-in user not found."),

            // Requests in general
            Map.entry("Die Anfrage ist ungültig.", "The request is invalid."),
            Map.entry("Die Anfrage konnte nicht gelesen werden.", "The request could not be read."),
            Map.entry("Die Datei ist größer als 5 MB.", "The file is larger than 5 MB."),

            // PDF upload
            Map.entry("Bitte lade deinen Lebenslauf hoch.", "Please upload your CV."),
            Map.entry("Bitte lade eine PDF-Datei hoch.", "Please upload a PDF file."),
            Map.entry("Bitte lade deinen Lebenslauf als PDF hoch.", "Please upload your CV as a PDF."),
            Map.entry("Die Datei ist kein PDF.", "The file is not a PDF."),
            Map.entry("Das PDF ist mit einem Passwort geschützt. Speichere es ohne Passwort und lade es erneut hoch.",
                    "The PDF is password protected. Save it without a password and upload it again."),
            Map.entry("Das PDF konnte nicht gelesen werden. Vielleicht ist es beschädigt.",
                    "The PDF could not be read. It may be damaged."),
            Map.entry("Das PDF konnte nicht verarbeitet werden.", "The PDF could not be processed."),
            Map.entry("Im PDF ist kein lesbarer Text. Falls es ein Scan ist, exportiere den Lebenslauf als Text-PDF.",
                    "The PDF contains no readable text. If it is a scan, export your CV as a text PDF."),
            Map.entry("Der Lebenslauf enthält keinen Text.", "The CV contains no text."),

            // AI service
            Map.entry("Die KI-Antwort war unvollständig. Versuche es noch einmal.",
                    "The AI answer was incomplete. Try again."),
            Map.entry("Das Limit des KI-Dienstes ist erreicht. Versuche es später noch einmal.",
                    "The AI service limit has been reached. Try again later."),
            Map.entry("Der KI-Dienst ist gerade nicht erreichbar. Versuche es später noch einmal.",
                    "The AI service is not reachable right now. Try again later."),
            Map.entry("Die KI-Antwort enthielt keine Anforderungen.", "The AI answer contained no requirements."),
            Map.entry("Die KI-Antwort konnte nicht gelesen werden.", "The AI answer could not be read."),
            Map.entry("Die KI-Antwort war leer.", "The AI answer was empty."),
            Map.entry("Die KI hat kein CV-Profil geliefert.", "The AI returned no CV profile."),
            Map.entry("Die KI hat eine unlesbare Anforderungsliste geliefert.", "The AI returned an unreadable list of requirements."),

            // Analysis
            Map.entry("Die Analyse hat nicht geklappt. Versuche es noch einmal.", "The analysis did not work. Try again."),
            Map.entry("Der Wert ist eine Schätzung, keine Einstellungswahrscheinlichkeit.",
                    "The score is an estimate, not a probability of being hired."),

            // CV profiles
            Map.entry("Deine Profile konnten nicht geladen werden.", "Your profiles could not be loaded."),
            Map.entry("Dieses Profil gibt es nicht mehr. Lade die Liste neu.", "This profile no longer exists. Reload the list."),
            Map.entry("Das Profil konnte nicht gelöscht werden.", "The profile could not be deleted."),
            Map.entry("Das Profil konnte nicht geladen werden.", "The profile could not be loaded."),
            Map.entry("Das Profil konnte nicht gespeichert werden.", "The profile could not be saved."),
            Map.entry("Das Profil konnte nicht bestätigt werden.", "The profile could not be confirmed."),
            Map.entry("Das CV-Profil konnte nicht gespeichert werden.", "The CV profile could not be saved."),
            Map.entry("Das gespeicherte CV-Profil konnte nicht gelesen werden.", "The stored CV profile could not be read."),
            Map.entry("Das CV-Profil konnte nicht aktualisiert werden.", "The CV profile could not be updated."),
            Map.entry("Das CV-Profil konnte nicht bestätigt werden.", "The CV profile could not be confirmed."),
            Map.entry("Das CV-Profil konnte nicht gelesen werden.", "The CV profile could not be read."),
            Map.entry("Das erkannte CV-Profil konnte nicht gelesen werden.", "The extracted CV profile could not be read."),
            Map.entry("Bitte bestätige zuerst dein CV-Profil.", "Please confirm your CV profile first."),
            Map.entry("Bitte wähle ein CV-Profil.", "Please choose a CV profile."),

            // Job ad, requirements, cover letter
            Map.entry("Bitte füge die Stellenanzeige ein.", "Please paste the job ad."),
            Map.entry("Die Stellenanzeige ist zu lang (max. 10.000 Zeichen).", "The job ad is too long (max. 10,000 characters)."),
            Map.entry("Die Anforderungen konnten nicht erkannt werden. Versuche es noch einmal.",
                    "The requirements could not be extracted. Try again."),
            Map.entry("Zu viele Anforderungen (max. 40).", "Too many requirements (max. 40)."),
            Map.entry("Zu viele Anforderungen.", "Too many requirements."),
            Map.entry("Die Sprache muss 'de' oder 'en' sein.", "The language must be 'de' or 'en'."),
            Map.entry("Das Anschreiben ist leer.", "The cover letter is empty."),
            Map.entry("Das Anschreiben ist zu lang (max. 12.000 Zeichen).", "The cover letter is too long (max. 12,000 characters)."),
            Map.entry("Der Betreff ist zu lang (max. 200 Zeichen).", "The subject is too long (max. 200 characters)."),
            Map.entry("Der Ort ist zu lang (max. 100 Zeichen).", "The place is too long (max. 100 characters)."),
            Map.entry("Die automatische Korrektur war gerade nicht möglich. Die markierten Stellen stehen deshalb noch im Text.",
                    "The automatic correction was not possible just now, so the marked passages are still in the text."),
            Map.entry("Die zusätzliche Faktenprüfung war gerade nicht möglich. Prüfe den Text bitte besonders genau.",
                    "The extra fact check was not possible just now. Please check the text especially carefully."),
            Map.entry("Die Anzeige verlangt einen Abschluss, aber dein Abschluss steht nicht im Brief.",
                    "The ad asks for a degree, but your degree is not in the letter.")
    );

    private static final List<Rule> PATTERNS = List.of(
            rule("Zu viele Anfragen\\. Bitte versuche es in (\\d+) Sekunden erneut\\.",
                    m -> "Too many requests. Please try again in " + m.group(1) + " seconds."),
            rule("Zu viele falsche Passwörter\\. Bitte versuche es in (\\d+) Sekunden erneut\\.",
                    m -> "Too many wrong passwords. Please try again in " + m.group(1) + " seconds."),
            rule("Zu viele fehlgeschlagene Anmeldungen für dieses Konto\\. Bitte versuche es in (\\d+) Sekunden erneut\\.",
                    m -> "Too many failed logins for this account. Please try again in " + m.group(1) + " seconds."),
            rule("Das Profil ist zu groß \\(max\\. ([\\d.]+) Zeichen\\)\\. Kürze lange Texte\\.",
                    m -> "The profile is too large (max. " + englishNumber(m.group(1)) + " characters). Shorten long texts."),
            rule("Das PDF hat mehr als (\\d+) Seiten\\.",
                    m -> "The PDF has more than " + m.group(1) + " pages."),
            rule("Fehlender Parameter: (.+)", m -> "Missing parameter: " + m.group(1)),
            rule("Fehlende Datei: (.+)", m -> "Missing file: " + m.group(1)),

            // Cover letter warnings; the quoted passage is the letter's own wording.
            rule("„(.+)“: Stimmt deine Rolle so\\? Dein Profil sagt das nicht\\.",
                    m -> quoted(m) + ": Is that really your role? Your profile does not say so."),
            rule("„(.+)“: Die Zahl (.+) steht nicht in deinem Profil\\.",
                    m -> quoted(m) + ": the number " + m.group(2) + " is not in your profile."),
            rule("„(.+)“ steht nicht in deinem Profil\\.",
                    m -> quoted(m) + " is not in your profile."),
            rule("„(.+)“ steht weder in deinem Profil noch in der Anzeige\\.",
                    m -> quoted(m) + " is neither in your profile nor in the ad."),
            rule("„(.+)“ ist eine Zusage in deinem Namen\\. Behalte sie nur, wenn du sie wirklich geben willst\\.",
                    m -> quoted(m) + " is a promise in your name. Keep it only if you really want to make it."),
            rule("„(.+)“ klingt nach Floskel\\. Besser konkret mit einem Beispiel aus deinem Profil\\.",
                    m -> quoted(m) + " sounds like an empty phrase. Better: a concrete example from your profile."),
            rule("„(.+)“: Dafür gibt es in deinem Profil keinen Beleg\\.",
                    m -> quoted(m) + ": your profile gives no evidence for this."),
            rule("„(.+)“ steht zweimal im Brief\\. Einmal reicht\\.",
                    m -> quoted(m) + " appears twice in the letter. Once is enough."),
            rule("Die Anzeige verlangt (.+), aber deine Kenntnisse stehen nicht im Brief\\.",
                    m -> "The ad asks for " + m.group(1) + ", but your skills in it are not in the letter.")
    );
}
