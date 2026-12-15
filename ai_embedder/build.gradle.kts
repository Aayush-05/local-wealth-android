plugins {
    alias(libs.plugins.android.ai.pack)
}

// EmbeddingGemma 300M: matches unknown merchants to categories by meaning. ~175 MB, every phone.
// Google Play downloads it right after the app installs ("fast-follow"): the install itself stays small, users never
// fetch anything by hand, and LW still has no internet permission. Model files live in src/main/assets/embedder/
// and aren't checked in (see tools/fetch_models.sh and ml/README.md).
aiPack {
    packName.set("ai_embedder")
    dynamicDelivery {
        deliveryType.set("fast-follow")
    }
}
