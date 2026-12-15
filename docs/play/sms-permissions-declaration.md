# SMS permissions declaration

**Permissions requested:** `READ_SMS`, `RECEIVE_SMS`. LW is not the default SMS app and never sends SMS.

**Core functionality category (Play exception):** *SMS-based money management*: apps that track and manage
finances (budgeting, expense tracking) by reading financial SMS such as bank transaction alerts.

**Why the permission is needed**
LW turns bank, card, UPI and wallet transaction alerts into a ledger: spending by category, recurring bills,
credit card dues, failed-payment refunds, balances and goals. In India these alerts arrive only as SMS; there is
no other source on the phone. Without SMS access the app's main feature does not work (manual entry and statement
import remain as fallbacks).

**How it's used**
- `READ_SMS`: one-time scan of the inbox when the user turns it on, so past months are tracked from day one.
  A "read all messages again" option in Settings repeats it on request.
- `RECEIVE_SMS`: new transaction alerts are processed as they arrive.
- Messages from non-financial senders, OTPs and promotions are discarded without being stored. Personal
  messages are never stored.

**Where data goes:** nowhere. The app has **no INTERNET permission** (removed from the merged manifest and checked
in CI), so it can't transmit SMS content or anything derived from it. Data is stored in an encrypted database
(SQLCipher, key in Android Keystore) on the device. Backups are encrypted files the user saves themselves.

**Prominent disclosure (in-app, before the runtime prompt):** onboarding step "Read bank messages":
> LW needs SMS access to read transaction messages from banks, cards, wallets and UPI. It reads your inbox once to
> build your history, then each new message as it arrives. Only financial messages are kept. OTPs and personal
> chats are skipped. Nothing leaves your phone.

with **Allow SMS access** and **Not now**. The app stays usable if declined.

**Video for the declaration:** record onboarding on a test device showing the disclosure, the system permission
dialog, and a transaction appearing after a test SMS (`adb emu sms send` on an emulator).
