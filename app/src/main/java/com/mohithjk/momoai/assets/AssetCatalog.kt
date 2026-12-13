package com.mohithjk.momoai.assets

enum class CatAnimState(val fileName: String, val label: String) {
    IDLE("dex-waiting.webp", "Idle"),
    LISTENING("dex-listening-v2-recut.webp", "Listening"),
    THINKING("dex-idea.webp", "Thinking"),
    SPEAKING("dex-thumbs-up.webp", "Speaking"),
    WALKING("dex-walking.webp", "Walking"),
    LEAPING("dex-fall-11-smooth.webp", "Leaping"),
    DRAGGED("dex-sitting-fall-straight-11.webp", "Dragged"),
    SLEEPING("dex-sleep-wake-simple-clean-v2.webp", "Sleeping"),
    DANCING("dex-six-seven.webp", "Dancing"),
    ANGRY("dex-angry.webp", "Angry"),
    CONFUSED("dex-confused.webp", "Confused"),
    COFFEE("dex-coffee-slow-sip.webp", "Coffee"),
    READING("dex-reading.webp", "Reading"),
    CLEAN_GLASSES("dex-glasses-cleaning-stabilized-final.webp", "Clean Glasses"),
    SITTING("dex-sitting-recut-v2.webp", "Sitting"),
    HERO_ENTRANCE("dex-hero-entrance.webp", "Hero Entrance"),
    PORTAL("dex-portal-enter-first-second-face-axis-fixed.webp", "Portal"),
    SIU("dex-siu.webp", "Siu"),
    STILL("cat-still.png", "Still");

    fun assetUri(): String = "file:///android_asset/cat/animations/$fileName"
}

enum class CatSoundEffect(val files: List<String>) {
    HEY(listOf("hey-1.wav", "hey-2.wav", "hey-3.wav")),
    OOF(listOf("oof-1.wav", "oof-2.wav", "oof-3.wav")),
    WHOA(listOf("whoa-1.wav", "whoa-2.wav", "whoa-3.wav")),
    CUT(listOf("cut-1.wav", "cut-2.wav", "cut-3.wav", "cut-4.wav", "cut-5.wav", "cut-6.wav", "cut-7.wav", "cut-8.wav")),
    THUD(listOf("landing-thud.mp3")),
    SIU(listOf("siu.mp3")),
    SIXSEVEN(listOf("sixseven.mp3"));

    fun assetPath(index: Int = 0): String {
        val f = files[index.mod(files.size)]
        return "cat/sounds/$f"
    }
}

object AssetCatalog {
    fun allAnimationAssets(): List<CatAnimState> = CatAnimState.entries

    fun uriFor(state: CatAnimState): String = state.assetUri()

    fun randomSound(effect: CatSoundEffect): String {
        val pick = effect.files.random()
        return "cat/sounds/$pick"
    }
}
