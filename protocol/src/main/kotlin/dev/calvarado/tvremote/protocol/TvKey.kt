package dev.calvarado.tvremote.protocol

/** The buttons of the remote: their Android key code and their infrared command. */
enum class TvKey(internal val code: Int, private val infrared: Int) {
    POWER(26, 0x0C),
    HOME(3, 0x78),
    BACK(4, 0x64),
    UP(19, 0x42),
    DOWN(20, 0x43),
    LEFT(21, 0x44),
    RIGHT(22, 0x45),
    OK(23, 0x46),
    VOLUME_UP(24, 0x14),
    VOLUME_DOWN(25, 0x15),
    MUTE(164, 0x0D),
    ;

    /**
     * Alternating on and off times in microseconds, for a [INFRARED_CARRIER_HZ] carrier.
     *
     * Skyworth makes other Hyundai TVs, and its remotes use the Samsung32 protocol with address 0E. Confirmed on
     * a SW5_HYUNDAI. The commands come from Flipper-IRDB's "PrismPlus"
     * (https://github.com/Lucaslhm/Flipper-IRDB, CC0), another Android TV of that family.
     */
    fun infraredPattern(): IntArray {
        val pattern = mutableListOf(4_500, 4_500)
        for (byte in listOf(0x0E, 0x0E, infrared, infrared xor 0xFF)) {
            for (bit in 0 until 8) {
                pattern += 550
                pattern += if (byte shr bit and 1 == 1) 1_650 else 550
            }
        }
        pattern += 550
        pattern += 40_000
        return pattern.toIntArray()
    }

    companion object {
        const val INFRARED_CARRIER_HZ = 38_000
    }
}
