# Sicherheit

## Was PocketDesk darf und tut

- **Root:** PocketDesk führt Befehle als Root aus (über KernelSU/Magisk), um Apps auf dem zweiten Bildschirm zu starten, Touchpad-Eingaben einzuspeisen, Miracast zu steuern und Systemeinstellungen zu setzen. Root ist eine weitreichende Berechtigung. Installiere nur APKs aus den offiziellen Releases oder baue selbst.
- **Kein Netzwerk:** Die App hat **keine Internet-Berechtigung**, öffnet **keinen Port** und sendet keine Daten an Server. Miracast läuft über das Android-System (Wi-Fi Direct).
- **Benachrichtigungen:** Mit dem Benachrichtigungszugriff zeigt PocketDesk Benachrichtigungen im Desktop an (Flyout, kurze Hinweise). Inhalte werden nicht gespeichert oder weitergegeben. Wer den großen Bildschirm sieht, sieht auch diese Hinweise.
- **Tastatur:** Getippter Text geht direkt als Tastendruck an den Desktop und wird **nicht protokolliert**. Zeichen ohne Taste (z. B. Emoji) laufen über die Zwischenablage.
- **Systemeinstellungen:** `enable_freeform_support` wird während einer Sitzung gesetzt und danach zurückgesetzt. Für die Navigationsleiste kann die App den Navigationsmodus kurz umschalten (HyperOS-Fehler, siehe Code `NavBarRepair`).

## Härtung

- Root-Befehle bekommen nur Werte aus dem System (Paketnamen, Display-/Task-Nummern) oder per Muster geprüfte Eingaben (z. B. MAC-Adressen). Komponentennamen werden in Anführungszeichen übergeben.
- Nach außen erreichbar sind nur: Startseite (Launcher), Boot-Empfänger (nur vom System auslösbar), Schnelleinstellungs-Kachel und Benachrichtigungs-Listener (beide nur über System-Berechtigungen bindbar). Alle anderen Komponenten sind nicht exportiert.
- PendingIntents sind unveränderlich (`FLAG_IMMUTABLE`). `allowBackup` ist aus.
- Release-Builds sind nicht debugbar. Signierschlüssel kommen nur aus Umgebungsvariablen und liegen nie im Repository.
- Keine API-Schlüssel, Tokens oder Zugangsdaten im Code.

## Schwachstelle melden

Bitte **nicht** öffentlich als Issue melden, sondern über die GitHub-Funktion „Report a vulnerability“ (Security Advisories) dieses Repositorys.
