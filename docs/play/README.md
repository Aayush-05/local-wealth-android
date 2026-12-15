# Google Play release kit

Everything Play asks for, written to match what the app actually does. Re-check each item against the current
Play Console forms before submitting; Google changes wording often.

| File | What it's for |
|---|---|
| `sms-permissions-declaration.md` | Permissions Declaration Form for `READ_SMS` / `RECEIVE_SMS` |
| `data-safety.md` | Answers for the Data safety section |
| `listing.md` | Store listing text (title, short and full description) |
| `privacy-policy.md` | Privacy policy, to host at a public URL (Play requires one) |
| `release-checklist.md` | Steps from code to production |
| `assets/play-icon-512.png` | 512 × 512 app icon (from `branding/3-lw.svg`, unchanged mark) |
| `assets/feature-graphic-1024x500.png` | Feature graphic |

Screenshots: take them from a `qa` build with the test corpus (`tools/make_corpus.py`), with **Block screenshots**
turned off in Settings. Never use real financial data in store screenshots.
