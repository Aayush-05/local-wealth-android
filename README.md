<div align="center">

<img src="docs/play/assets/play-icon-512.png" width="96" alt="LW logo" />

# Local Wealth

**Your money, worked out on your phone.**

An Android personal-finance app, built for India, that reads your bank, card, UPI and investment messages, builds a clean ledger, tracks bills and goals,
and answers questions with AI that runs entirely on the device. It has **no internet permission**, so your data can't leave the phone.

[![CI](https://github.com/Aayush-05/local-wealth-android/actions/workflows/ci.yml/badge.svg)](https://github.com/Aayush-05/local-wealth-android/actions/workflows/ci.yml)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-UI-4285F4?logo=jetpackcompose&logoColor=white)
![On-device AI](https://img.shields.io/badge/AI-Gemma%20on--device-0F9D58)
![No internet](https://img.shields.io/badge/Internet%20permission-none-1f1f1f)
[![License: Apache-2.0](https://img.shields.io/badge/License-Apache%202.0-blue)](LICENSE)

<br/>

<a href="https://github.com/Aayush-05/local-wealth-android/releases/latest">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/download-dark.svg">
    <img src="docs/assets/download-light.svg" width="300" alt="Download for Android: APK v0.1.0, early preview">
  </picture>
</a>

<sub>Android 9+ · ~70 MB · <a href="#ai-in-the-github-download">what's included in this download</a></sub>

</div>

<br/>

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" width="190" alt="Home" /><br/><sub><b>Home</b><br/>Safe to spend, bills, net worth</sub></td>
    <td align="center"><img src="docs/screenshots/activity.png" width="190" alt="Activity" /><br/><sub><b>Activity</b><br/>Every transaction, auto-categorised</sub></td>
    <td align="center"><img src="docs/screenshots/insights.png" width="190" alt="Insights" /><br/><sub><b>Insights</b><br/>Where the money went</sub></td>
    <td align="center"><img src="docs/screenshots/goals.png" width="190" alt="Goals" /><br/><sub><b>Goals</b><br/>Financial health score</sub></td>
    <td align="center"><img src="docs/screenshots/bills.png" width="190" alt="Bills" /><br/><sub><b>Bills &amp; cards</b><br/>Card dues and recurring bills</sub></td>
  </tr>
</table>

<sub>Screenshots use a synthetic three-month history (<code>tools/make_corpus.py</code>), not real data.</sub>

## Why LW

Most finance apps want your bank login, upload your transactions to a server and sell you a credit card. LW does the opposite.

| Promise | How |
|---|---|
| 🔒 **Private by design** | No `INTERNET` permission; CI fails the build if one appears. The database is encrypted with SQLCipher, its key sits in the Android Keystore, and backups are password-encrypted. |
| 🧠 **AI that stays on the phone** | Three small Gemma models do the clever parts offline: reading messy SMS, sorting spending into categories, and answering questions in plain language. |
| 🇮🇳 **Built for India** | Understands messages from 30 banks plus cards, UPI wallets, brokers, mutual funds, EPF and NPS. Rupees in lakh/crore, the April–March financial year, and old vs new tax regime. |
| ⚡ **Zero data entry** | Transactions arrive as messages land. Duplicates and self-transfers are matched automatically across accounts. |

## What it does

- **Ledger from messages**: bank, card and UPI SMS and notifications become transactions, merchants and accounts on their own.
- **Statement import**: PDF (including password-protected) and CSV statements, plus receipt scanning with on-device OCR.
- **Safe to spend**: how much you can spend today until your next salary, after bills and goals.
- **Bills and subscriptions**: recurring payments, EMIs and credit-card dues are detected and put on a timeline.
- **Insights**: monthly trends, category breakdown and unusual spending.
- **Goals and planning**: goal planner, what-if scenarios, debt payoff and a financial health score.
- **Tax**: old vs new regime comparison for the Indian financial year.
- **Ask LW**: ask "how much did I spend on food last month?" and get an answer from your own data, computed on the phone.
- **Extras**: home-screen widget, quick-settings tile, weekly summary, split bills, app lock and encrypted backup/restore.

## Coverage

LW recognises messages from these senders out of the box. Anything else still goes through the on-device AI extractor.

| Type | Supported |
|---|---|
| **Banks (30)** | HDFC, ICICI, SBI, Axis, Kotak, PNB, Bank of Baroda, Bank of India, Canara, Union Bank, IDFC FIRST, IndusInd, Yes Bank, Federal, AU Small Finance, RBL, IDBI, Indian Bank, Indian Overseas Bank, Central Bank, Standard Chartered, HSBC, Citibank, DBS, Jupiter, Fi, Paytm Payments Bank, Airtel Payments Bank, Equitas, Ujjivan |
| **Credit cards** | Amex, SBI Card, OneCard, Slice, plus the bank cards above |
| **UPI and wallets** | PhonePe, Paytm, Amazon Pay, MobiKwik, and UPI from every bank above |
| **Investments** | Zerodha, Groww, CAMS and KFintech (mutual funds), NSDL and CDSL (demat) |
| **Retirement** | EPFO (PF), NPS |

## How it works

```mermaid
flowchart LR
    A[Bank / card / UPI SMS<br/>and notifications] --> B[Rule-based parser]
    S[PDF / CSV statements<br/>receipt OCR] --> B
    B -->|"unknown format"| C[Fine-tuned Gemma 3 270M<br/>extractor]
    C -->|"validated by rules"| D
    B --> D[(Encrypted ledger<br/>Room + SQLCipher)]
    D --> E[Dedup and transfer matching]
    E --> F[Categories<br/>dictionary + EmbeddingGemma]
    F --> G[Insights · Bills · Goals · Tax]
    D --> H[Ask LW<br/>Gemma 3 1B]
```

Rules handle the formats they know, fast and exactly. The AI handles the long tail, and its output is always checked before it touches the ledger, so a model mistake can't corrupt your numbers.

### On-device models

| Model | Job | Runs on |
|---|---|---|
| Gemma 3 270M, being fine-tuned for LW ([training pipeline](ml/README.md)) | Pull amount, merchant, account and type out of unfamiliar SMS | Every phone, once trained |
| EmbeddingGemma 300M | Smart categories for merchants the dictionary doesn't know | Every phone |
| Gemma 3 1B | Ask LW, the plain-language assistant | Phones with 6 GB+ RAM |

Models ship as Play AI packs and run through MediaPipe. On supported phones, Gemini Nano can be used instead.

### AI in the GitHub download

The Gemma models above are delivered through Google Play, so **the APK on the [releases page](https://github.com/Aayush-05/local-wealth-android/releases/latest) doesn't include them.** Here's what that means:

| | In the GitHub APK |
|---|---|
| Reading bank, card and UPI messages | ✅ Works: LW's rule-based parser covers every sender in [Coverage](#coverage) |
| Categories | ✅ Works: built-in merchant dictionary and your own rules |
| Insights, bills, goals, tax, backups | ✅ Works: no AI needed |
| Unfamiliar message formats | ⚠️ Read by Gemini Nano or your own model file if available; otherwise they wait in **Needs review** in Activity |
| Smart categories for unknown merchants | ⚠️ Play build only |
| Ask LW | ⚠️ Works on phones with **Gemini Nano** built in (recent Pixel and Galaxy flagships), or with a Gemma model file: [how to set it up](#getting-the-ai-on-a-github-install) |

#### Getting the AI on a GitHub install

Open **Settings → On-device AI** in LW. It shows which models your phone has and offers the right option:

1. **Gemini Nano (easiest, if your phone supports it).** On phones with Google's AICore, such as recent Pixel and Galaxy flagships, tap **Download Gemini Nano**. Android downloads it once (about 1–3 GB, Wi-Fi recommended). It then powers Ask LW and reads unfamiliar messages.
2. **A Gemma model file (any phone with 6 GB+ RAM).** If Nano isn't available, LW shows **Use a model file**:
   1. Sign in at [Hugging Face](https://huggingface.co) (free) and accept the Gemma terms on [litert-community/Gemma3-1B-IT](https://huggingface.co/litert-community/Gemma3-1B-IT).
   2. Download **`Gemma3-1B-IT_multi-prefill-seq_q4_ekv2048.task`** (about 530 MB) from the repo's *Files* tab, on your phone or on a computer and then copy it over.
   3. In LW, tap **Use a model file** and pick it. LW copies it into its private storage; you can delete the download afterwards.

LW never downloads anything itself; Android or you do. Smart categories (EmbeddingGemma) and LW's fine-tuned extractor can't be added by hand yet; they arrive with the Play Store build.

## Tech stack

Kotlin · Jetpack Compose · Hilt · Room + SQLCipher · WorkManager · MediaPipe GenAI (Gemma) · ML Kit OCR ·
Android Keystore · Gradle convention plugins · GitHub Actions CI · 90+ unit tests

<details>
<summary><b>Project structure</b> (19 modules)</summary>

<br/>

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

</details>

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

## License

Local Wealth is open source under the [Apache License 2.0](LICENSE): you can use, change and share the code, including commercially, as long as you keep the licence and [NOTICE](NOTICE). The name "Local Wealth" and the LW logo aren't covered by the licence.

The Gemma models the app uses aren't in this repository; they're covered by Google's [Gemma Terms of Use](https://ai.google.dev/gemma/terms).

---

<div align="center">

Built by **[Aayush Raj Verma](https://www.linkedin.com/in/aayushrajverma)**: product, design and engineering, working with AI coding agents.

Product spec: [`docs/SPEC.md`](docs/SPEC.md) · Play Store kit: [`docs/play/`](docs/play/README.md) · Model pipeline: [`ml/`](ml/README.md)

</div>
