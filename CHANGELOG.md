# Changelog

All notable changes to **RetainX** (formerly CurveGuard) are documented in this file.

## [v1.2.0] - 2026-12-29

### Added
- **Exam Readiness Score (0–100%):** Weighted readiness ring combining syllabus coverage (45%) and live forgetting-curve memory (55%) with higher weight for 80/20 IMP chapters — displayed on both the **Subjects** screen and the **Today** dashboard.
- **2-Minute Active Recall Flashcards:** Auto-generates flip cards from PYQ IMP questions, formula notes, and IMP summaries directly inside the Revision Timer, with a quick **⚡ 2m Flashcards** mode and recall score summary.
- **In-App GitHub Update Checker:** Checks GitHub Releases automatically on launch (session-cached) and manually in **Settings → App Version & Updates**, with an in-app **Update Available** download banner.
- **New `RX` Gold & Obsidian App Icons:** Updated adaptive launcher icons for both **RetainX** and **RetainX Vault** to match the RetainX brand identity.
- **GitHub Repository Polish:** Added GitHub Actions CI (`android-ci.yml`), structured Bug Report & Feature Request issue templates, custom `1280×640` social preview card, and GitHub Pages landing site.

### Changed
- Bumped version to `1.2.0` (`versionCode = 3`), keeping package ID `com.curveguard.app` so existing study databases update seamlessly.

## [v1.1.0] - 2026-12-15

### Added
- Initial public release of **RetainX** (Dual-App Planner + Vault workspace).
- Ebbinghaus + FSRS-Lite forgetting-curve engine with exam-compressed revision intervals.
- 0→100 multi-subject roadmap planner, Syllabus PDF parser, and PYQ 80/20 IMP analyzer.
- Gemini 4 Hydrogen (default), Gemini 4 Neon, Gemini 3.8 Flash, and fast cancellable fallback to Gemini 3.5 Flash-Lite + offline fuzzy intent engine.
- Level 3 full-screen alarms, dynamic hourly quiet/class hours, and distraction shield with WhatsApp emergency allowlist.
- Creamy-white, obsidian black & gold laptop web companion (`port 8787`) with private local PDF Study Desk.
- Android app display labels renamed to **RetainX** and **RetainX Vault**.
