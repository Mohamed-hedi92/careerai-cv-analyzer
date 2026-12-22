import { t } from './i18n';
/**
 * Short privacy note for the closed beta. Plain language, no legal template:
 * before a public launch this needs a proper privacy policy and imprint.
 */
export default function Privacy() {
  return (
    <div className="privacy">
      <h2>{t("Datenschutz in der Testphase")}</h2>

      <p>
        {t("CareerAI läuft gerade als privater Test für eingeladene Personen. Betrieben wird es von der Person, die dich eingeladen hat. An sie wendest du dich mit Fragen zu deinen Daten.")}
      </p>

      <h3>{t("Was gespeichert wird")}</h3>
      <ul>
        <li>{t("Deine E-Mail-Adresse und dein Passwort, nur als sicherer Hash.")}</li>
        <li>{t("Die CV-Profile, die du aus deinem Lebenslauf erstellst und bearbeitest.")}</li>
        <li>{t("Ein tägliches Backup der Datenbank, 14 Tage lang.")}</li>
      </ul>
      <p>
        {t("Hochgeladene PDFs, Stellenanzeigen und erstellte Anschreiben werden nicht gespeichert. Ein Analyse-Ergebnis bleibt höchstens 30 Minuten im Arbeitsspeicher, damit ein zweiter Klick nichts kostet.")}
      </p>

      <h3>{t("Wer deine Daten verarbeitet")}</h3>
      <p>
        {t("Für Analyse, Profil-Erkennung und Anschreiben schickt die App den Text deines Lebenslaufs bzw. Profils und der Stellenanzeige an den KI-Dienst Groq (USA). Die Ergebnisse erstellt eine KI. Prüfe sie, bevor du sie verwendest. Die Verbindung ins Internet läuft über einen Tunnel-Dienst: Tailscale, das die Verbindung nur verschlüsselt weiterleitet, oder Cloudflare, das sie unterwegs entschlüsselt.")}
      </p>

      <p>
        {t("Vorher ersetzt die App Name, E-Mail, Telefon, Anschrift, Links, Arbeitgeber und Hochschulen durch Platzhalter wie [NAME], soweit sie sie erkennt, und setzt sie in der Antwort wieder ein. Zeiträume, Tätigkeiten und Kenntnisse gehen mit, denn ohne sie gibt es keine Analyse. Beim allerersten Hochladen kennt die App deinen Namen noch nicht; ab dem zweiten Mal ersetzt sie ihn auch dort.")}
      </p>

      <h3>{t("Löschen")}</h3>
      <p>
        {t("Einzelne Profile löschst du unter „Mein CV-Profil“. Unter „Konto“ löschst du dein Konto mit allen Profilen. In den Backups ist es spätestens nach 14 Tagen nicht mehr enthalten.")}
      </p>
    </div>
  );
}
