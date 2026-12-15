# LW — Local Wealth

**Product & technical specification · v0.1 · 2026-12-13**

A personal finance app for Android that reads finance-related messages, builds a full picture of your money, and helps you reach financial goals — with every byte of data and every AI model running **on the phone**.

---

## 0. Working assumptions (confirm or change)

| Topic | Assumption | Why it matters |
|---|---|---|
| Market | **India first** (UPI, Indian banks, INR, Apr–Mar financial year). Parser layer designed so other regions can be added later. | Decides which SMS formats, tax rules and sender IDs we build first. |
| Min Android | **minSdk 28 (Android 9)**, targetSdk latest. AI features scale by device tier. | Covers most active devices; older ones get a lighter AI tier. |
| Monetization | **One-time purchase / "Pro" unlock** (no subscription — no server costs to justify). | Shapes paywall placement; no backend needed for billing beyond Play Billing. |
| Open source | **Parser + rules engine open-source**, app closed (or fully open — TBD). | Trust: users can verify how their bank SMS is read. |
| Language | English UI first; Hindi + regional SMS support in parser (many banks send bilingual SMS). | |

---

## 1. Principles

1. **Local only.** The app ships **without the `INTERNET` permission**. Anyone can verify this in the Play listing. Models arrive through Google Play (asset packs), not through our own network calls.
2. **Numbers come from code, words come from AI.** The LLM never does arithmetic. It translates questions into structured queries and explains results; all money math is deterministic Kotlin.
3. **Correct ledger first.** Every feature sits on the ledger. Duplicates, missed transfers and wrong signs poison everything above, so the data layer gets the most testing.
4. **Learn from the user.** Every correction (category, merchant, "this is a transfer") becomes a rule and training signal.
5. **One answer up front.** The home screen leads with *Safe to spend today*.

---

## 2. Feature set

### 2.1 Ingestion — getting the data in
- **SMS**: full historical scan on first run (WorkManager, resumable, progress UI) + live `SMS_RECEIVED` receiver.
- **Notifications**: `NotificationListenerService` for UPI apps (GPay, PhonePe, Paytm, BHIM, CRED) and bank apps — also the fallback if SMS permission is denied by Play or the user.
- **Bank statement PDFs**: import password-protected e-statements (password = user-entered, never stored unless they opt in to encrypted storage). Backfills years of history that SMS no longer has.
- **CSV / Excel** import (bank exports, other apps like Walnut/Money Manager).
- **Receipt / bill scanning**: on-device OCR (ML Kit bundled model) → line items attached to a transaction.
- **Manual entry**: quick-add sheet, home-screen widget, cash wallet.

### 2.2 Ledger & accounts
- Accounts: savings, current, credit card, wallet (Paytm/Amazon Pay), cash, loan, investment, EPF/PPF/NPS, custom.
- Auto-discovery of accounts from SMS (masked account/card numbers like `XX1234`).
- **Balance tracking** from "Avl Bal" lines in SMS → balance history per account, with reconciliation alerts when computed and reported balances drift.
- **Transfer detection**: debit in one own account + credit in another within a time window → linked transfer, excluded from spend/income.
- **Deduplication** across SMS + notification + statement + manual (see §5.3).
- Split transactions (one payment, several categories) and **bill splits with friends** (who owes whom, settled-up tracking; local only).

### 2.3 Categorization
- Hierarchical categories (Food → Restaurants / Groceries / Delivery …), user-editable.
- Merchant normalization: `ZOMATO*ORDER 8823`, `zomato@hdfcbank`, `ZOMATO LTD` → **Zomato**.
- Pipeline: user rules → merchant dictionary → embedding similarity → "Uncategorized" queue.
- Every correction offers "apply to all past and future from this merchant".

### 2.4 Insights
- Monthly / weekly / custom-range dashboards: spend by category, merchant, account, payment method (UPI / card / cash / netbanking).
- Income vs expense, savings rate, trend lines, month-over-month comparisons.
- **Recurring detection**: subscriptions, EMIs, rent, SIPs, utility bills — with next-due prediction, **price-increase alerts**, and forgotten-trial detection.
- **Bills calendar**: everything due in the next 30 days.
- **Credit cards**: statement amount, minimum due, due date (from statement SMS), utilization %, payment reminders, late-risk warnings.
- **Net worth**: assets (bank balances, cash, investments, EPF) − liabilities (card dues, loans), tracked over time.
- **Investments**: detect SIP debits and mutual-fund confirmation SMS (CAMS / KFintech), demat/broker contract notes, EPF passbook SMS. Track invested amount (not live NAV — no internet; user can update values manually or import CAS PDF).
- **Weekly digest** notification, generated on-device.

### 2.5 Safe to spend
```
safe_to_spend_today =
  ( expected_income_this_cycle
  − spent_so_far
  − upcoming_bills_until_cycle_end
  − planned_goal_contributions
  − buffer )
  ÷ days_left_in_cycle
```
- Cycle aligns to the user's salary date (auto-detected), not the calendar month.
- Shown as a big number on Home + widget; tap to see the breakdown.

### 2.6 Budgets
- Per-category monthly budgets, suggested from history (e.g. 3-month median).
- Rollover option, mid-month pace alerts ("You've used 70% of Food with 12 days left").

### 2.7 Goals engine
- Goal types: save X by date, emergency fund (default goal: 6× monthly fixed expenses), debt payoff (avalanche / snowball), big purchase, custom.
- **Financial profile** computed from history: income level + stability (variance), fixed vs variable spend, recurring obligations, monthly surplus distribution, debt-to-income.
- **Feasibility**: required monthly amount vs realistic surplus → On track / Stretch / Not feasible, with the reason.
- **Multi-goal allocation**: priorities + deadlines → surplus is split automatically; reorder to see the effect.
- **What-if simulator**: "cut dining out 30%", "salary +15% from April", "move goal to 2028" → instant re-plan.
- Inflation-adjusted targets (user-set rate, default 6%).
- Concrete actions: "Cut Swiggy from ₹6,400 → ₹4,000/month and you hit Goa trip 2 months early."
- **Financial health score** (0–100) with transparent components: savings rate, emergency buffer, debt load, credit utilization, spending stability.
- **Compliance line**: planning and budgeting only — **no recommendations of specific securities/funds** (avoids SEBI Investment Adviser territory). Copy reviewed for this.

### 2.8 Alerts & protection
- Duplicate charges, unusually large amounts vs merchant history, first-time merchants, late-night debits, foreign-currency charges.
- **Failed UPI / refund tracker**: debit with failure SMS or no matching success → tracks expected refund, alerts after N days, shows how to raise a complaint (NPCI/bank).
- Low balance prediction ("Rent is due in 4 days, HDFC balance won't cover it").
- Card due-date and minimum-due warnings.

### 2.9 Tax (India)
- FY (Apr–Mar) views.
- Track 80C (ELSS, PPF, EPF, LIC, tuition), 80D (health insurance), HRA rent, home loan interest.
- Year-end summary to help with ITR filing; old vs new regime comparison (rules shipped as data, updated via app updates).

### 2.10 On-device AI assistant ("Ask LW")
- Natural-language questions: "How much did I spend on Zomato during Diwali week?", "Which subscription got costlier this year?", "Can I afford a ₹60k phone in March?"
- Explanations of insights, health score, and goal plans in plain language.
- Auto-generated weekly digest text.
- Details in §4.

### 2.11 Privacy & security
- **No `INTERNET` permission.**
- App lock: BiometricPrompt + PIN fallback; auto-lock timeout.
- Encrypted DB (SQLCipher) with key wrapped by Android Keystore.
- `FLAG_SECURE` (no screenshots / recents preview) — toggleable.
- **Privacy mode**: hide amounts (`₹ ••••`) with one tap / shake.
- Raw SMS bodies stored encrypted; option to discard raw text after parsing.
- **Backup**: user-exported encrypted file (password-derived key, Argon2id) to any location via Storage Access Framework. Auto-backup to a chosen folder on schedule.
- **Device-to-device sync** (later phase): own devices or partner's, over local Wi-Fi / Nearby Connections, end-to-end encrypted, no server.
- Panic wipe.

### 2.12 Surfaces
- Home screen widgets: Safe to spend, quick-add cash, upcoming bills.
- Quick Settings tile: quick-add.
- Material You dynamic color, dark mode, large-font safe layouts.

---

## 3. Architecture

### 3.1 Stack
| Layer | Choice |
|---|---|
| Language | Kotlin 2.x, Coroutines + Flow |
| UI | Jetpack Compose, Material 3, Navigation Compose, Vico (charts) |
| DI | Hilt |
| Storage | Room + SQLCipher; DataStore (prefs) |
| Background | WorkManager (scans, recurring detection, digests) |
| PDF | PdfBox-Android (encrypted statement parsing) |
| OCR | ML Kit Text Recognition (bundled, offline) |
| AI runtime | LiteRT-LM / MediaPipe LLM Inference; ML Kit GenAI (Gemini Nano via AICore) where available |
| Serialization | kotlinx.serialization |
| Security | Android Keystore, BiometricPrompt, Tink |
| Testing | JUnit5, Turbine, Robolectric, Compose UI tests, golden SMS corpus |

### 3.2 Modules
```
:app                      – entry, navigation, DI graph
:core:model               – pure Kotlin domain models (Money in paise as Long)
:core:database            – Room + SQLCipher, DAOs, migrations
:core:data                – repositories
:core:security            – keystore, biometrics, backup crypto
:core:ui                  – design system, components, charts
:parser                   – PURE KOTLIN/JVM. Sender registry, templates, normalizers. Open-sourceable.
:ingest:sms               – SMS reader, receiver, historical scan worker
:ingest:notifications     – NotificationListenerService adapters
:ingest:statements        – PDF/CSV importers
:ingest:ocr               – receipt scanning
:engine:ledger            – dedupe, transfer linking, balance reconciliation
:engine:categorize        – rules, merchant dictionary, embedding classifier
:engine:recurring         – recurring/subscription/EMI detection
:engine:insights          – aggregates, net worth, health score, alerts
:engine:goals             – profile, feasibility, allocation, what-if, safe-to-spend
:engine:tax               – FY rules, deductions
:ai                       – model manager, runtimes, prompt/DSL layer
:feature:home, :feature:transactions, :feature:accounts, :feature:insights,
:feature:budgets, :feature:goals, :feature:bills, :feature:assistant,
:feature:settings, :feature:onboarding
:widgets                  – Glance widgets
:tools:parser-lab         – JVM CLI to run parser on a corpus & report coverage
:ml/ (outside Gradle)     – Python training + eval + conversion pipeline
```

### 3.3 Ingestion pipeline
```
Source (SMS / notif / PDF / CSV / manual)
   → RawMessage (encrypted, hashed for idempotency)
   → Classifier: financial? (sender ID allowlist + keyword gate; drop OTP/promo)
   → Extractor
        1. template match (per sender, regex) ─ fast path, ~85–90%
        2. AI extractor (Gemma 270M fine-tune) ─ fallback
        3. → "Needs review" queue if confidence < threshold
   → ParsedEvent {amount, direction, account, counterparty, ref, balance, time, channel, kind}
   → Ledger engine: dedupe → transfer link → account balance update
   → Categorizer
   → Downstream engines (recurring, alerts, goals) via Flow / WorkManager
```

---

## 4. On-device AI

### 4.1 Model tiers
Each job uses the smallest model that does it well.

| Job | Model | Size (quantized) | Runs on |
|---|---|---|---|
| SMS / notification → structured JSON (fallback after regex) | **Gemma 3 270M**, fine-tuned (LoRA → merged) on labeled Indian bank/UPI SMS | ~150–300 MB (int4/int8) | All devices, CPU |
| Merchant & category matching | **EmbeddingGemma** (~300M) or a smaller distilled embedder; vector kNN against merchant dictionary + user-labeled examples | ~100–200 MB | All devices |
| "Ask LW" assistant | **Gemini Nano** via ML Kit GenAI Prompt API on supported devices (system-managed) → else **Gemma 3 1B** int4 via MediaPipe | 0 MB / ~530 MB | ≥6 GB RAM (Play device group `large`) |
| Smaller phones' assistant | Rules first, then the fine-tuned Gemma 3 270M (also trained on query plans) | (shared with extractor) | All devices |

> Gemma 3n E2B (~3 GB) was the original high-tier choice, but a Play AI pack is capped at 1.5 GB, so it can't be
> delivered without splitting files. Gemma 3 1B fits and handles query plans well; revisit if Play raises the limit.

> Model names/versions reflect what's available as of late 2026; re-check the Gemma / LiteRT lineup at build time and swap in newer small models if they win on our eval set.

### 4.2 Delivery without INTERNET permission
- Ship models as **Play Asset Delivery on-demand / Play for On-device AI packs**. Google Play downloads them; the app never opens a socket.
- **Device targeting**: high-RAM devices get the assistant pack; low-RAM devices only get extractor + embedder.
- Small extractor may be bundled install-time so parsing works offline from minute one.
- Model manager handles: availability check, download state UI, storage space check, version upgrades, deletion ("free up 2 GB").

### 4.3 Assistant design (safe and accurate)
```
User question
  → LLM with constrained JSON output → QueryPlan DSL
       { metric: "sum", measure: "amount", filters: {merchant:"Zomato",
         date_range: {from, to}, direction:"debit"}, group_by: null }
  → Validator (schema + allowed fields; never raw SQL)
  → Kotlin query executor on Room → exact numbers
  → LLM narrates the result (numbers injected, not generated)
  → UI shows answer + the underlying transactions (tap to verify)
```
- Date understanding ("Diwali week", "last quarter", "since my raise") resolved by a deterministic date resolver with a festival/holiday calendar; LLM only picks the expression.
- For goal what-ifs, the LLM emits a `Scenario` object; `:engine:goals` computes.
- Guardrail prompt + post-filter: no specific security/fund recommendations.

### 4.4 Training pipeline (`/ml`, Python, offline)
1. **Corpus**: own + volunteer SMS (anonymized: amounts jittered, account numbers/names replaced) + **synthetic SMS** generated from per-bank templates with variation.
2. **Labels**: JSON schema matching `ParsedEvent`; the regex parser auto-labels the easy cases, humans review the hard ones.
3. **Fine-tune**: LoRA on Gemma 3 270M (Unsloth / HF PEFT) → merge → quantize → convert to LiteRT-LM format.
4. **Eval gates** (must pass before shipping a model): field-level exact match ≥ 97% on amount/direction, ≥ 92% on counterparty; false-financial rate on OTP/promo < 0.5%; p95 latency < 300 ms on a mid-range reference device.
5. Assistant eval: 300+ question → expected QueryPlan pairs; measure plan accuracy, not prose.
6. **No telemetry** — improvement comes from opt-in, user-exported anonymized "parser miss" reports they choose to share manually (e.g. email/GitHub issue).

---

## 5. Data model (core entities)

All money stored as `Long` minor units (paise) + ISO currency code.

```
Account(id, type, institution, displayName, maskedNumber, currency,
        openingBalance, isOwn, archived)
RawMessage(id, source, sender, bodyEnc, receivedAt, hash, parseStatus)
Transaction(id, accountId, amount, direction[DEBIT|CREDIT], occurredAt,
            channel[UPI|CARD|NETBANKING|ATM|CASH|AUTO_DEBIT|OTHER],
            merchantId?, counterpartyRaw, categoryId?, note,
            refNumber?, transferGroupId?, recurringSeriesId?,
            status[POSTED|PENDING|FAILED|REVERSED], confidence,
            sourceIds[], userEdited)
TransactionSplit(id, transactionId, categoryId, amount)
BalanceSnapshot(id, accountId, balance, at, source)
Merchant(id, name, aliases[], defaultCategoryId, embedding?)
Category(id, parentId?, name, icon, type[EXPENSE|INCOME|TRANSFER])
Rule(id, matcher(json), action(json), priority, createdFromCorrection)
RecurringSeries(id, kind[SUBSCRIPTION|EMI|RENT|SIP|BILL|SALARY],
                merchantId, expectedAmount, cadence, nextDueAt, active)
CardStatement(id, accountId, periodEnd, totalDue, minDue, dueDate, paidAmount)
PendingRefund(id, originalTxnId, amount, expectedBy, status)
Budget(id, categoryId, amount, period, rollover)
Goal(id, type, name, targetAmount, targetDate, priority, inflationRate,
     linkedAccountId?, status)
GoalContribution(id, goalId, amount, at, transactionId?)
Split(id, transactionId, participants(json), settled)
Alert(id, type, payload(json), createdAt, seen)
```

### 5.3 Deduplication
Two events are the same transaction if: same account (or one unknown) + same amount + same direction + within ±10 min (±2 days for statement vs SMS), **or** same UPI/bank reference number. Merge keeps richest fields, records all `sourceIds`. Every merge is reversible ("these aren't the same").

---

## 6. Screens

1. **Onboarding**: value prop → privacy promise ("no internet permission") → SMS permission (with prominent disclosure) → notification access (optional) → historical scan with live progress → detected accounts confirmation → salary date → first goal (optional) → app lock setup.
2. **Home**: Safe to spend, month spend vs budget, upcoming bills (7 days), alerts, goal progress, quick-add.
3. **Transactions**: search, filters, bulk recategorize, needs-review queue.
4. **Transaction detail**: source messages, edit, split, mark as transfer, attach receipt.
5. **Accounts**: list with balances, net worth; account detail with balance chart.
6. **Insights**: category / merchant / trend / cash-flow / recurring tabs.
7. **Budgets**.
8. **Bills & subscriptions calendar**; credit card hub.
9. **Goals**: list, goal detail, what-if simulator, health score.
10. **Ask LW** assistant.
11. **Tax** (FY summary).
12. **Splits** (friends & balances).
13. **Settings**: security, privacy mode, backup/restore, AI models (download/delete), categories & rules, data export, delete all.

---

## 7. Build phases (full product, in dependency order)

| Phase | Scope | Exit criteria |
|---|---|---|
| **1. Foundation** | Project + modules, design system, encrypted DB, domain model, app lock | Builds, DB encrypted, CI running tests |
| **2. Parser & ingestion** | `:parser` with top ~20 Indian banks + UPI apps, SMS scan + receiver, notification listener, golden corpus + parser-lab CLI | ≥ 90% template coverage on corpus |
| **3. Ledger engine** | Dedupe, transfers, balances, reconciliation, manual entry, cash wallet | Property tests on dedupe/transfer; balances reconcile on sample data |
| **4. Categorization** | Merchant normalization, dictionary, rules from corrections | ≥ 85% auto-categorized on corpus |
| **5. Insights** | Dashboards, recurring detection, bills calendar, credit cards, net worth, alerts, refund tracker | |
| **6. Budgets, goals, safe-to-spend** | Profile, feasibility, multi-goal allocation, what-if, health score | Goal math unit-tested with fixtures |
| **7. Statements, OCR, CSV, tax** | Backfill importers, receipts, FY tax view | |
| **8. On-device AI** | ML pipeline, 270M extractor, embedder, assistant w/ QueryPlan DSL, model manager + asset packs | Eval gates in §4.4 pass |
| **9. Polish & surfaces** | Widgets, QS tile, digest, privacy mode, backup/restore, splits | |
| **10. Release** | Play SMS permission declaration, prominent disclosure, Data safety form, store listing | Approved on Play (internal → closed → production) |
| **Later** | Device-to-device sync, more regions/currencies, Wear OS | |

Phase 8's ML corpus work can start in parallel with Phase 2 (they share the golden corpus).

---

## 8. Risks & mitigations

| Risk | Mitigation |
|---|---|
| **Play rejects SMS permissions** | Declare under "SMS-based money management"; SMS is the core feature; prominent disclosure; notification + statement ingestion as full fallbacks; sideload/F-Droid build. |
| Bank SMS formats change silently | Golden corpus + parser-lab; AI extractor fallback; needs-review queue; parser updates ship with app updates. |
| Model size / low-end devices | Tiered packs by RAM; core features never depend on the large model. |
| LLM hallucinating numbers | QueryPlan DSL; numbers computed in Kotlin; show source transactions. |
| OEM battery killers (Xiaomi, Oppo, Vivo…) | SMS receiver is system-triggered; catch-up scan on app open; guided "disable battery optimization" screen per OEM. |
| Regulatory (investment advice) | Planning-only language, no product recommendations, disclaimer, copy review. |
| Data loss (local-only) | Scheduled encrypted auto-backup to a user-chosen folder; restore tested in CI. |
| Sensitive raw SMS at rest | SQLCipher + Keystore; option to purge raw text after parsing. |

---

## 9. Open questions
1. Confirm market (India-first?) and initial bank list.
2. Pricing: one-time Pro unlock — which features are free vs Pro?
3. Open-source scope: parser only, or whole app?
4. Minimum device for the assistant tier (RAM threshold).
5. Brand/visual direction for the design system.
