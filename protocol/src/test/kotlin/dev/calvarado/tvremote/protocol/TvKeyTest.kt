package dev.calvarado.tvremote.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class TvKeyTest {
    @Test
    fun `power is the Samsung32 frame 0E 0E 0C F3, lowest bit first`() {
        val bits = "01110000" + "01110000" + "00110000" + "11001111"
        val expected = listOf(4_500, 4_500) +
            bits.flatMap { listOf(550, if (it == '1') 1_650 else 550) } +
            listOf(550, 40_000)
        assertArrayEquals(expected.toIntArray(), TvKey.POWER.infraredPattern())
    }

    @Test
    fun `every button carries its own command and the inverse`() {
        val commands = mapOf(
            TvKey.POWER to 0x0C, TvKey.HOME to 0x78, TvKey.BACK to 0x64, TvKey.UP to 0x42, TvKey.DOWN to 0x43,
            TvKey.LEFT to 0x44, TvKey.RIGHT to 0x45, TvKey.OK to 0x46, TvKey.VOLUME_UP to 0x14,
            TvKey.VOLUME_DOWN to 0x15, TvKey.MUTE to 0x0D,
        )
        for (key in TvKey.entries) {
            val spaces = key.infraredPattern().toList().chunked(2).drop(1).take(32).map { it[1] }
            val bytes = spaces.chunked(8).map { byte ->
                byte.foldIndexed(0) { i, sum, space -> if (space == 1_650) sum or (1 shl i) else sum }
            }
            val command = commands.getValue(key)
            assertEquals(key.name, listOf(0x0E, 0x0E, command, command xor 0xFF), bytes)
        }
    }
}
