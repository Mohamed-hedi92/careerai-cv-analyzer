/**
 * Short privacy note for the closed beta. Plain language, no legal template:
 * before a public launch this needs a proper privacy policy and imprint.
 */
export default function Privacy() {
  return (
    <div className="privacy">
      <h2>Datenschutz in der Testphase</h2>

      <p>
        CareerAI läuft gerade als privater Test für eingeladene Personen. Betrieben
        wird es von der Person, die dich eingeladen hat. An sie wendest du dich
        mit Fragen zu deinen Daten.
      </p>

      <h3>Was gespeichert wird</h3>
      <ul>
        <li>Deine E-Mail-Adresse und dein Passwort, nur als sicherer Hash.</li>
        <li>Die CV-Profile, die du aus deinem Lebenslauf erstellst und bearbeitest.</li>
        <li>Ein tägliches Backup der Datenbank, 14 Tage lang.</li>
      </ul>
      <p>
        Hochgeladene PDFs, Stellenanzeigen und erstellte Anschreiben werden nicht
        gespeichert. Ein Analyse-Ergebnis bleibt höchstens 30 Minuten im
        Arbeitsspeicher, damit ein zweiter Klick nichts kostet.
      </p>

      <h3>Wer deine Daten verarbeitet</h3>
      <p>
        Für Analyse, Profil-Erkennung und Anschreiben schickt die App den Text
        deines Lebenslaufs bzw. Profils und der Stellenanzeige an den KI-Dienst
        Groq (USA). Die Ergebnisse erstellt eine KI. Prüfe sie, bevor du sie
        verwendest. Die Verbindung ins Internet läuft über Cloudflare.
      </p>

      <h3>Löschen</h3>
      <p>
        Einzelne Profile löschst du unter „Mein CV-Profil“. Unter „Konto“ löschst
        du dein Konto mit allen Profilen. In den Backups ist es spätestens nach
        14 Tagen nicht mehr enthalten.
      </p>
    </div>
  );
}
