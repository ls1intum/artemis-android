plugins {
    id("artemis.android.feature")
    id("artemis.android.library.compose")
    kotlin("plugin.serialization")
}

// src/main/res/raw/emojis.json contains the ids and the native emojis of emoji-mart (https://github.com/missive/emoji-mart).
// It is created from packages/emoji-mart-data/sets/14/native.json at commit d5676f0bb66c9c46b646db9b8a3d993b589bbe5c with:
// jq -cj '{categories: [.categories[] | {id, emojis}], entries: [.emojis[] | select(.skins[0]) | {a: .id, b: .skins[0].native}]}' native.json
android {
    namespace = "de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.emoji_picker"
}

dependencies {

    implementation(libs.androidx.dataStore.preferences)
}
