plugins {
    alias(libs.plugins.android.ai.pack)
}

// LW's own Gemma 3 270M, fine-tuned to read Indian bank and UPI messages and to turn questions into query plans. ~300 MB, every phone.
// Google Play downloads it right after the app installs ("fast-follow"): the install itself stays small, users never
// fetch anything by hand, and LW still has no internet permission. Model files live in src/main/assets/extractor/
// and aren't checked in (see tools/fetch_models.sh and ml/README.md).
aiPack {
    packName.set("ai_extractor")
    dynamicDelivery {
        deliveryType.set("fast-follow")
    }
}
