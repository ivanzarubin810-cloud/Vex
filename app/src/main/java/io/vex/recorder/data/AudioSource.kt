package io.vex.recorder.data

/**
 * Available audio capture strategies.
 *
 *  - [MIC_ONLY]: microphone input only.
 *  - [INTERNAL]: app audio (media/game) via AudioPlaybackCapture (non-root).
 *  - [MIC_INTERNAL]: mix of mic and internal playback audio.
 *  - [ROOT_ALSA]: full system output captured from the ALSA hardware device
 *    (`/dev/snd/pcmC*D*c`) through `su` on a rooted device.
 *  - [MIC_ROOT]: mix of mic and ALSA system capture.
 */
enum class AudioSource(val label: String) {
    NONE("No audio"),
    MIC_ONLY("Microphone"),
    INTERNAL("Internal audio"),
    MIC_INTERNAL("Mic + Internal"),
    ROOT_ALSA("System audio (root)"),
    MIC_ROOT("Mic + System audio (root)");

    val usesMic: Boolean get() = this == MIC_ONLY || this == MIC_INTERNAL || this == MIC_ROOT
    val usesPlaybackCapture: Boolean get() = this == INTERNAL || this == MIC_INTERNAL
    val usesAlsa: Boolean get() = this == ROOT_ALSA || this == MIC_ROOT

    companion object {
        fun fromName(name: String): AudioSource =
            entries.firstOrNull { it.name == name } ?: MIC_INTERNAL
    }
}
