# Data safety answers

LW has no INTERNET permission. Nothing is collected by the developer and nothing is shared.

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | **No.** Play defines "collect" as transmitting data off the device. LW processes SMS, financial info and photos (receipt scans) on the device only, and has no network access. |
| Is all of the user data collected by your app encrypted in transit? | Not applicable (nothing is transmitted). |
| Do you provide a way for users to request that their data is deleted? | Yes: uninstalling removes everything. In-app: Settings → *Delete original message text*; individual transactions and goals can be deleted. Clearing app storage erases the database. |
| Independent security review | Not yet. |

Notes for reviewers (Data safety "additional information" or App content notes):
- On-device AI: Gemini Nano runs inside Android AICore (system component). The optional Gemma model is delivered by
  Google Play as an asset pack and runs inside the app. Neither sends data anywhere from LW.
- Third-party SDKs bundled: ML Kit text recognition (bundled model) and ML Kit GenAI Prompt API. With no
  INTERNET permission they cannot report telemetry from this app.
- Backups: the user exports an encrypted file (PBKDF2-SHA256, 600k iterations + AES-256-GCM) to a location they pick.
  LW does not upload it.
