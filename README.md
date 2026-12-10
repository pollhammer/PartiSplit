<div align="center">

<picture><img src="logo/logo.svg" width="800" alt="PartiSplit Logo"></picture>

# PartiSplit <br>v1.0.4
**PDF scores ➔ individual sheet music parts**<br>
[Manuel Pollhammer](https://www.pollhammer.org)

<p>
  <picture><img src="https://img.shields.io/badge/Android-5.0%2B-3DDC84?logo=android&logoColor=white" alt="Android"></picture>
  <picture><img src="https://img.shields.io/badge/version-1.0.4-176c65" alt="Version"></picture>
  <picture><img src="https://img.shields.io/badge/Internet%20permission-none-success" alt="Offline"></picture>
  <picture><img src="https://img.shields.io/badge/cost-free-success" alt="Cost"></picture>
  <picture><img src="https://img.shields.io/badge/languages-9-blue" alt="Languages"></picture>
</p>

<p>
  <picture><img src="./logo/google-play.svg" height="28" alt="Google Play download (not yet available)" title="Not yet available on Google Play"></picture>&nbsp;
  <a href="https://github.com/pollhammer/PartiSplit/releases/download/partisplit_v1.0.4/PartiSplit-v1.0.4.apk"><img src="./logo/github-apk-download.svg" height="28" alt="Download PartiSplit v1.0.4 APK from GitHub"></a>
</p>

</div>

---

## 🚀 What is PartiSplit?

**PartiSplit** is a free Android utility designed to separate PDF music scores into individual instrumental or vocal parts directly on a smartphone or tablet. It provides an independent mobile editor with entirely local PDF processing, without registration, advertising or internet permission.

## ⚖️ PartiSplit vs. Partifi

PartiSplit is inspired by [Partifi](https://partifi.org), a well-established web tool for splitting scores. Both tools serve the same purpose, but are designed for different workflows:

| Feature | PartiSplit | Partifi |
| :--- | :--- | :--- |
| **Platform** | Native Android app (smartphones & tablets) | Web browser (primarily desktop/laptop) |
| **Connectivity** | **100% offline** (no internet permission required) | Online web service |
| **File Processing** | Strictly local on your device | Cloud-based processing |
| **Output Formats** | Vector-preserving PDF (clipping) or raster mode | Rasterized PDF parts |
| **Key Strengths** | Mobile touch editing, privacy for copyrighted scores, reusable presets | Desktop workflow, measure numbers, cues, page deskewing & IMSLP library |

## 📦 Components

* **PartiSplit APK:** Interactive Android editor, PDF import, staff markers, part assignment, local projects and export.
* **StaffDetector.java:** Heuristic staff and whitespace detection, including a paired-staff piano mode.
* **PDFBox-Android:** Locally bundled PDF library for vector-based extraction and original-quality output.
* **GitHub Actions:** Automated compilation, tests, signature verification, permission checks and release publishing.

## 📝 Usage Modes

1. **Manual separation:** Open a PDF, adjust red markers and name the selected score sections.
2. **Automatic staff detection:** Detect staff boundaries; choose individual staves or paired piano staves in the menu.
3. **Recurring instrumentation:** Assign recurring parts and save reusable presets. Use `all` for shared material or `skip` to omit a section.
4. **Preview and export:** Select a part for preview. Swipe left or right to turn pages, pinch to zoom and drag to pan when enlarged. Before exporting, choose one individual part or all parts, then select a local folder.
5. **Project management:** Reopen, rename or delete projects, or clear the local project list after confirmation.
6. **Language:** Use the flag and language selector at the top right. Choose English, German, Italian, Spanish, French, Russian, Japanese, Simplified Chinese or Polish. English is the default; the last selected language is remembered.

---

## 🛠️ New in v1.0.4: Zoom & Offline Privacy

* **Zoom:** The “− Zoom” button is disabled at 100% and becomes active again when you zoom in.
* **Privacy policy:** Read the English or German policy directly from the legal notice, even offline.

---

## 🛠️ New in v1.0.3: Android 16 & Privacy

* **Android 16:** PartiSplit now targets API level 36, with the editor and controls kept clear of the system bars. Android 5.0 remains the minimum version.
* **Legal notice:** The developer name matches the link colour, and the app version appears below the links.
* **Privacy policy:** A new link in the legal notice opens the [English and German privacy policy](https://pollhammer.github.io/PartiSplit/).

---

## ✨ Key Features

* **Smart Staff Detection:** Finds potential cut positions in the whitespace between staves.
* **Manual Marker Editing:** Add, remove or drag separators to fine-tune extraction.
* **Zoom:** Enlarge the editor score up to 350% with horizontal scrolling; preview pages support pinch zoom up to 500%.
* **Reusable Presets:** Store and reuse typical instrumental or vocal lineups.
* **Original Quality:** Vector-based PDF export preserves source vectors and embedded images where supported.
* **Raster Mode:** Export only visible rendered score sections as an alternative.
* **A4 Layout:** Automatically arrange selected score sections on output pages.
* **Progress Feedback:** Percentage and page/part status during preview, assignment and export.
* **Local Project Storage:** Save work on-device; permanent deletion requires confirmation.
* **No Ads, No Account:** Core functions operate entirely offline.

---

## Screenshots

<p align="left">
  <a href="./screenshots/score-editor.jpg"><img src="./screenshots/score-editor.jpg" alt="Score editor with labeled vocal parts and red separators" width="115"></a>
  <a href="./screenshots/project-actions.jpg"><img src="./screenshots/project-actions.jpg" alt="Project actions: open, rename or delete a saved score" width="115"></a>
  <a href="./screenshots/menu.jpg"><img src="./screenshots/menu.jpg" alt="Main menu with Help, Settings, Contact and Legal notice" width="115"></a>
  <a href="./screenshots/settings.jpg"><img src="./screenshots/settings.jpg" alt="Settings for detection, PDF quality, presets and navigation" width="115"></a>
  <a href="./screenshots/language.jpg"><img src="./screenshots/language.jpg" alt="Language picker with nine interface languages" width="115"></a>
  <a href="./screenshots/help.jpg"><img src="./screenshots/help.jpg" alt="Built-in guide to splitting and exporting a score" width="115"></a>
  <a href="./screenshots/legal-notice.jpg"><img src="./screenshots/legal-notice.jpg" alt="PartiSplit legal notice with privacy policy link" width="115"></a>
</p>

---

## 📋 Prerequisites & Installation

* Android 5.0 (API 21) or higher.
* A locally accessible PDF score and available storage.
* Download the latest **PartiSplit APK** from [Releases](../../releases/latest) and open it. Android may request permission to install from this source.
* **One-time transition:** The previous 0.1–0.2.1 test applications used temporary debug signing identities. PartiSplit 0.3.0 introduced a separate installation. Existing projects stay in the older applications; they are not migrated automatically.
* **Updates from v0.3.0 onward:** Install a higher version with the same application ID and dedicated signing certificate over PartiSplit. Local projects and preferences are retained when Android accepts the update.

## ⚙️ Build from Source

JDK 17, Android SDK 36 and Gradle 8.11.1 are required.

```bash
bash tests/test.sh
gradle --no-daemon :app:assembleRelease
```

Local release builds are unsigned unless explicitly signed. Published APKs use a dedicated signing certificate. Maintainers must preserve the signing key in a secure backup and configure the GitHub Actions secret `PARTISPLIT_SIGNING_BUNDLE`; never commit private keys or passwords.

## ⚠️ Limitations

Staff recognition is heuristic, not optical music recognition. Inspect markers before exporting. Original-quality PDF export uses clipping: hidden source content may remain embedded. Choose raster mode if only visible content should be retained. The app does not reproduce every Partifi feature. Device-level validation of each update is recommended.

## 🔗 Links

* **Developer:** [www.pollhammer.org](https://www.pollhammer.org)
* **APK downloads:** [GitHub Releases](../../releases)
* **Builds:** [GitHub Actions](../../actions)
* **Inspiration:** [Partifi](https://partifi.org/)
* **PDF library:** [PDFBox-Android](https://github.com/TomRoush/PdfBox-Android) (Apache License 2.0)

---

**by Manuel Pollhammer | Release 2026** 
<br> [www.pollhammer.org](https://www.pollhammer.org)
