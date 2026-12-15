# LW · Local Wealth

![Local Wealth](docs/play/assets/feature-graphic-1024x500.png)

Android personal finance that runs entirely on the phone. LW reads bank, card and UPI messages, builds a ledger,
spots bills and subscriptions, plans goals, and answers questions with an on-device model. The app has **no INTERNET
permission**.

**What makes it different**

- **Private by design.** No internet permission at all; CI fails the build if one sneaks in. The database is encrypted
  (SQLCipher, key in the Android Keystore) and backups are password-encrypted.
- **On-device AI, three models.** A fine-tuned Gemma 3 270M pulls transactions out of messy bank SMS, EmbeddingGemma
  sorts spending into categories, and Gemma 3 1B answers questions like "how much did I spend on food last month?"
  on phones that can run it. Every AI answer is checked against rules before it touches the ledger.
- **Built for India.** UPI, bank and card SMS from Indian banks, PDF and CSV statement import, amounts in lakh/crore
  grouping, Indian financial year and old vs new tax regime comparison.
- **More than a tracker.** Duplicate and transfer matching across accounts, subscription and bill detection,
  safe-to-spend, goal planning, what-if scenarios, debt payoff and a home-screen widget.

Built by [Aayush Raj Verma](https://www.linkedin.com/in/aayushrajverma): product, design and engineering, working
with AI coding agents.

Product spec: [`docs/SPEC.md`](docs/SPEC.md). Play Store kit: [`docs/play/`](docs/play/README.md). Model pipeline:
[`ml/`](ml/README.md).

## Modules

| Module | Kind | What it does |
|---|---|---|
| `app` | Android app | Compose UI, navigation, widget, quick-settings tile, debug/qa test hooks |
| `core:model` | Kotlin | `Money` (paise, Indian grouping), domain types |
| `core:database` | Android | Room + SQLCipher schema and DAOs |
| `core:security` | Android | Keystore-wrapped DB key, app lock, encrypted backup format |
| `core:data` | Android | Ledger writer, ingestion pipeline, balances, planning, backup/restore |
| `core:ui` | Android | Theme, lw mark, money text, charts |
| `parser` | Kotlin | Rule-based SMS/notification parser (open-sourceable) |
| `engine:ledger` | Kotlin | Duplicate and transfer matching, account resolution |
| `engine:categorize` | Kotlin | Merchant normalisation, dictionary, user rules |
| `engine:insights` | Kotlin | Recurring payments, anomalies, salary-cycle maths |
| `engine:goals` | Kotlin | Safe-to-spend, goal planner, what-if, debt payoff, health score |
| `engine:tax` | Kotlin | Indian FY, old vs new regime comparison |
| `engine:assistant` | Kotlin | "Ask LW": question parser, query plan, date phrases, executor |
| `ingest` | Android | SMS receiver/backfill, notification listener, workers, digest |
| `importer` | Android | PDF/CSV statements, receipt OCR (ML Kit, bundled) |
| `ai` | Android | Model manager, task routing (Gemini Nano / Gemma via MediaPipe), EmbeddingGemma, validated extraction, Ask LW |
| `ai_extractor` | AI pack | LW's fine-tuned Gemma 3 270M (`ml/LW_train_extractor.ipynb`), every phone, fast-follow |
| `ai_embedder` | AI pack | EmbeddingGemma 300M for smart categories, every phone, fast-follow |
| `ai_assistant` | AI pack | Gemma 3 1B for Ask LW, only phones with 6 GB+ RAM (device targeting), fast-follow |

## Build and test

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21   # JDK 21
./gradlew testDebugUnitTest test                # all unit tests
./gradlew assembleDebug                         # debug APK
./gradlew :app:assembleQa                       # release code (R8) signed with the debug key, for device checks
./gradlew :app:bundleRelease                    # Play bundle (needs your upload key configured)
```

## Trying it on an emulator

Debug and qa builds include `DebugToolsReceiver`, which can switch off the app lock (for emulators with a device
PIN) and feed a synthetic three-month SMS history through the real pipeline:

```bash
python3 tools/make_corpus.py > corpus.txt
adb push corpus.txt /data/local/tmp/corpus.txt
adb shell run-as app.localwealth.debug cp /data/local/tmp/corpus.txt cache/corpus.txt
adb shell am broadcast -a app.localwealth.debug.SET_APP_LOCK -p app.localwealth.debug --ez enabled false --ez onboarded true --es inject corpus.txt
adb emu sms send AXHDFCBK "Rs.1,499.00 spent on HDFC Bank Card x9087 at CROMA RETAIL on 2026-12-13:10:00:00."
```
