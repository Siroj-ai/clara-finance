# Clara (Android)

A privacy-first native Android (Kotlin + Jetpack Compose + Material 3) personal finance and AI advisor app for flagship Android devices (`arm64-v8a`).

## Features
- **Financial Health (`Day Book` Sync & Hygiene):** Syncs via Google Apps Script Web App (`?action=bootstrap` / `add_transaction`) or CSV/TSV/JSON import, with deterministic deduplication, abbreviation normalization, running-balance anomaly detection, split breakdowns, local auto-categorization, Credit Card tracking, daily spend coaching, and SSF Special Loan payoff planning.
- **Hybrid AI Financial Advisor (Tools + Actions):** Supports **Cloud Gemini API** (BYOK), **OpenAI-compatible providers** (OpenRouter, OpenAI, Groq, or local LAN Ollama), and **Offline LiteRT-LM** (`gemma-4-E4B-it.litertlm` or other `.litertlm` models) with a shared on-device tool layer: read-only SQLite analytics (`run_sql_query`, `query_ledger_totals`, `search_transactions`), SSF payoff modeling, Day Book expense/income logging, live Google Sheets sync, and persistent memory (with user approval before write actions and an instant Deterministic Consultant fallback).
- **GitHub Releases OTA Self-Updater:** Built-in in-app update checker, SHA-256 checksum verification, private/public repo support, and `FileProvider` package installer handoff.

## Building Locally

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug lintDebug
```

For signed OTA-compatible releases, see [docs/GITHUB_OTA_SETUP.md](docs/GITHUB_OTA_SETUP.md). For Google Sheets setup, see [docs/APPS_SCRIPT_BRIDGE.md](docs/APPS_SCRIPT_BRIDGE.md).
