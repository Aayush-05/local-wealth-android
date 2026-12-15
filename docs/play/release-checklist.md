# Release checklist

1. Bump `versionCode` / `versionName` in `app/build.gradle.kts`.
2. `./gradlew testDebugUnitTest test` (all green) and the instrumented `EncryptedDatabaseTest` on a device.
3. Models: train `lw-extractor.task` with `ml/LW_train_extractor.ipynb` (it must pass the acceptance bar) and put it
   in `ai_extractor/src/main/assets/extractor/`; run `tools/fetch_models.sh` for EmbeddingGemma and Gemma 3 1B.
   Play installs all three automatically after the app (fast-follow AI packs; Gemma 3 1B only on 6 GB+ phones).
   Gemma's terms allow redistribution: include the Gemma Terms of Use notice and its use restrictions in the app's
   About screen and the store listing.
4. `./gradlew :app:assembleQa`, install, run the test corpus (`tools/make_corpus.py` + debug receiver) and check
   Home, Activity, Insights, Goals, Ask LW, Import, Backup/Restore, widget and tile. This is the R8-shrunk code.
5. Confirm the merged release manifest has no `android.permission.INTERNET` (CI does this too).
6. Configure Play App Signing; build `./gradlew :app:bundleRelease` with the upload key (never commit keystores).
7. Upload to internal testing. On a 6 GB+ phone and a smaller one, check Settings → On-device AI shows each model
   arriving by itself (the small phone should say the larger Ask LW model needs 6 GB of RAM).
8. Fill in the SMS permissions declaration, Data safety, content rating, target audience and financial features
   declaration (Finance → "Budgeting / expense tracking", no loans, no investment advice).
9. Closed test with ≥12 testers for 14 days (required for new personal developer accounts), then production.
