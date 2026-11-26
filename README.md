# PocketDesk

**Ein Desktop aus dem Handy – für Xiaomi-, Redmi- und POCO-Geräte mit HyperOS.**
Verbinde dein Handy kabellos mit einem Fernseher (Miracast / „Bildschirm spiegeln“) oder per USB mit einem PC und arbeite dort mit einer Desktop-Oberfläche: Taskleiste, App-Liste, Apps im Vollbild, Benachrichtigungen, Schnelleinstellungen. Gesteuert wird über das Handy als Touchpad und Tastatur.

> Inoffizielles Community-Projekt. Nicht mit Xiaomi oder Samsung verbunden. „Xiaomi“, „Redmi“, „POCO“ und „HyperOS“ sind Marken der Xiaomi Inc.

*English summary below.*

## Screenshots

| Desktop auf dem Fernseher | App im Vollbild |
|---|---|
| ![Desktop](docs/screenshots/tv-desktop.png) | ![App im Vollbild](docs/screenshots/tv-app.png) |
| **Schnelleinstellungen** | **Geöffnete Fenster** |
| ![Schnelleinstellungen](docs/screenshots/tv-quick.png) | ![Fensterliste](docs/screenshots/tv-windows.png) |
| **App-Liste** (Apps aus Datenschutzgründen unkenntlich) | **YouTube im Fenster** |
| ![App-Liste](docs/screenshots/tv-drawer.png) | ![YouTube](docs/screenshots/tv-youtube.png) |

<sub>Video im Screenshot: „Big Buck Bunny“ © 2008 Blender Foundation, [peach.blender.org](https://peach.blender.org/), Lizenz CC BY 3.0. Empfehlungen und Kommentare sind unkenntlich gemacht.</sub>

| Startseite | Touchpad | Touchpad mit Tastatur |
|---|---|---|
| <img src="docs/screenshots/phone-home.png" width="240"> | <img src="docs/screenshots/phone-touchpad.png" width="240"> | <img src="docs/screenshots/phone-keyboard.png" width="240"> |

## Funktionen

- **Kabellos ohne Zusatz-App am Fernseher:** Miracast („Bildschirm spiegeln“, „Screen Mirroring“, Fire TV „Display duplizieren“, Windows „Drahtlose Anzeige“). Der Fernseher zeigt einen eigenen Desktop, nicht das Handy-Bild. Ton läuft über den Fernseher.
- **PC per USB:** Windows-Tray-Programm startet den Desktop automatisch, sobald das Handy angesteckt wird (nutzt [scrcpy](https://github.com/Genymobile/scrcpy)).
- **Desktop:** Taskleiste (blendet sich aus), App-Liste mit Suche, laufende Apps in der Leiste, Fensterliste, Home/Desktop zeigen, Benachrichtigungen, Schnelleinstellungen, Kalender, Hinweise bei neuen Nachrichten.
- **Handy als Touchpad:** Zeiger, Klick, Rechtsklick (2 Finger tippen), Wischen/Scrollen mit 2 Fingern (Reels rasten ein), Ziehen (lange drücken), Tastatur (3 Finger tippen oder Knopf), Apps vom Handy aus auf dem großen Bildschirm öffnen.
- **Komfort:** Startet nach dem Hochfahren, Schnelleinstellungs-Kachel, automatische Miracast-Neuverbindung, Trennen vom Handy aus.

## Voraussetzungen

| | |
|---|---|
| Handy | Xiaomi/Redmi/POCO mit **HyperOS** (Android 14 oder neuer). Entwickelt und getestet auf POCO/Redmi K80 Pro, HyperOS 3, Android 16. |
| Root | **Erforderlich** (KernelSU oder Magisk). Ohne Root geht es derzeit nicht, siehe unten. |
| Fernseher | Beliebiges Gerät mit Miracast-Empfang. Getestet: Fire TV Stick 4K Max. |
| PC (optional) | Windows 10/11 mit [scrcpy](https://github.com/Genymobile/scrcpy) und adb (`winget install Genymobile.scrcpy`). |

## Installation

1. APK aus den Releases installieren (`PocketDesk-x.y.apk`).
2. PocketDesk öffnen und den **Root-Zugriff erlauben**. Magisk fragt nach; bei **KernelSU** muss PocketDesk in der KernelSU-App unter „Superuser“ von Hand eingeschaltet werden.
   *Nach einer Neuinstallation (nicht bei Updates) kann KernelSU noch die alte App-Nummer gespeichert haben: KernelSU-App schließen, neu öffnen, Liste aktualisieren und den Schalter für PocketDesk einmal aus- und wieder einschalten.*
3. Benachrichtigungen erlauben. Die App richtet sich den Rest per Root selbst ein (Overlay-Recht, Benachrichtigungszugriff, Autostart).
4. Optional: Kachel „PocketDesk“ in die Schnelleinstellungen ziehen.

### Mit einem Fernseher verbinden (Miracast)

1. Am Fernseher die Spiegel-Funktion öffnen. Fire TV: Home-Taste lang drücken → „Display duplizieren“ (danach keine Taste drücken, das beendet das Spiegeln).
2. In PocketDesk auf **Verbinden** tippen und das Gerät wählen.
3. Bedienen mit **Touchpad** in der App. **Trennen** auf der Startseite beendet die Verbindung.

### Mit einem PC verbinden (USB)

1. USB-Debugging am Handy aktivieren, Handy per Kabel anschließen.
2. `pc-tray\Start-PocketDesk-Tray.vbs` starten. Das Symbol erscheint im Infobereich, der Desktop öffnet sich automatisch.

## Geht es ohne Root?

Noch nicht. PocketDesk startet Apps mit speziellen Fenster-Optionen auf einem zweiten Bildschirm, speist Touchpad-Eingaben ein, steuert Miracast und setzt Systemeinstellungen. Das meiste davon ginge grundsätzlich auch mit ADB-Rechten über [Shizuku](https://shizuku.rikka.app/) (ohne Root, aber nach jedem Neustart neu aktivieren). Ein Shizuku-Modus ist geplant, aber noch nicht umgesetzt.

## Sicherheit

Siehe [SECURITY.md](SECURITY.md). Kurz: PocketDesk öffnet **keinen Netzwerk-Port**, braucht **keine Internet-Berechtigung** und schickt keine Daten an Server. Root-Befehle bekommen nur geprüfte Werte.

## Lizenz

Alle Rechte vorbehalten, siehe [LICENSE](LICENSE). Erlaubt ist die private Nutzung der offiziellen Release-APKs. Nutzung, Änderung oder Weitergabe des Codes nur mit schriftlicher Genehmigung.

## Selbst bauen (nur mit Genehmigung)

```
cd android
gradlew assembleRelease          # unsigniert
# signiert: POCKETDESK_KEYSTORE, POCKETDESK_KEYSTORE_PASSWORD, POCKETDESK_KEY_ALIAS, POCKETDESK_KEY_PASSWORD setzen
```

Benötigt JDK 17 und Android SDK 35. Tests: `gradlew testDebugUnitTest`.

## Bekannte Grenzen

- Apps im Vollbild lassen sich nicht per Win+←/→ halbieren (HyperOS macht daraus ein verkleinertes Fenster).
- Steuerung über die Fernbedienung des Fernsehers ist bei Miracast nicht möglich (Miracast überträgt keine Eingaben zurück).
- HyperOS-Eigenheiten können sich mit Updates ändern.

---

## English summary

PocketDesk turns a rooted Xiaomi/Redmi/POCO phone running HyperOS into a desktop computer on any Miracast-capable TV (no app needed on the TV) or on a Windows PC via USB (scrcpy). It provides a taskbar, app drawer, full-screen apps, notifications, quick settings, and uses the phone as touchpad and keyboard. Root (KernelSU/Magisk) is required for now; a Shizuku mode is planned. The app opens no network port, has no internet permission and sends no data anywhere. See [SECURITY.md](SECURITY.md).

License: all rights reserved (see LICENSE). Private use of the official release APKs is permitted; any use or modification of the code requires written permission.
