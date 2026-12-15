plugins {
    alias(libs.plugins.android.ai.pack)
}

// Gemma 3 1B for Ask LW, only on phones with 6 GB+ RAM (device group "large", app/device_targeting_config.xml).
// assistant#group_large/ goes to those phones; everyone else ("other") gets assistant#group_other/, just a marker file.
// Google Play downloads it right after the app installs ("fast-follow"): the install itself stays small, users never
// fetch anything by hand, and LW still has no internet permission. Model files live in src/main/assets/assistant/
// and aren't checked in (see tools/fetch_models.sh and ml/README.md).
aiPack {
    packName.set("ai_assistant")
    dynamicDelivery {
        deliveryType.set("fast-follow")
    }
}
