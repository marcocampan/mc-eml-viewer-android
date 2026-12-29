# MC - EML Viewer (Android)

[![Latest Release](https://img.shields.io/github/v/release/marcocampan/mc-eml-viewer-android?style=flat-square&label=versione)](https://github.com/marcocampan/mc-eml-viewer-android/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/marcocampan/mc-eml-viewer-android/total?style=flat-square&label=download)](https://github.com/marcocampan/mc-eml-viewer-android/releases/latest)
[![License: MIT](https://img.shields.io/badge/licenza-MIT-blue?style=flat-square)](LICENSE)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3DDC84?style=flat-square)

Visualizzatore leggero e veloce di file `.eml` per **Android**, sviluppato in **Kotlin + Jetpack Compose (Material 3)**.

Realizzato da **Marco Campana** — [marcocampana.net](https://marcocampana.net) · Versione desktop Windows: [mc-eml-viewer](https://github.com/marcocampan/mc-eml-viewer)

## Download

Scarica l'APK più recente (`mc-eml-viewer-v*.apk`) dalla pagina [**Releases**](https://github.com/marcocampan/mc-eml-viewer-android/releases/latest).

1. Scarica l'APK sul tuo smartphone Android (Android 7.0 o successivo).
2. Tocca il file per installarlo (consentendo l'installazione da origini sconosciute se richiesto).
3. Apri qualsiasi file `.eml` da File Manager, Google Files, WhatsApp, Telegram, Gmail o Google Drive scegliendo **MC - EML Viewer**.

## Caratteristiche principali

- **Apertura diretta da qualsiasi app**: integrato con *Apri con* e *Condividi* per `.eml` / `message/rfc822`, oltre al selettore file integrato.
- **Parser EML nativo in Kotlin**: decodifica veloce di intestazioni RFC 2047, `base64`, `quoted-printable`, multipart annidati e immagini inline `cid:`.
- **Visualizzazione completa e sicura**:
  - **HTML** in WebView Android con JavaScript disabilitato, pinch-to-zoom e immagini remote bloccate di default (con pulsante per caricarle).
  - **Testo semplice** selezionabile con copia rapida.
  - **Sorgente grezzo** e finestra **Intestazioni complete** (RFC 5322).
- **Gestione allegati e PEC**:
  - Pannello **Allegati** con badge per tipo file, dimensione, MIME type e filtro per immagini inline.
  - **Salva** singolo allegato (scegliendo la cartella), **Salva tutti in Download** (`Download/MC-EML-Viewer`), **Apri** con le app installate o **Condividi**.
  - **Supporto EML annidati** (es. `postacert.eml` delle PEC): apribili direttamente dentro l'app con tasto *Indietro* per tornare all'email padre.
- **Tema chiaro/scuro**, pulsante **Info (`i`)** e **Impostazioni (`⚙️`)** con controllo aggiornamenti automatico su GitHub Releases.

## Compilazione da sorgente

```powershell
# Esegui i test unitari
gradle testDebugUnitTest

# Compila l'APK release
gradle assembleRelease
```

L'APK compilato viene generato in `app\build\outputs\apk\release\app-release.apk`.

## Licenza

Distribuito con licenza [MIT](LICENSE) — © 2026 [Marco Campana](https://marcocampana.net).
