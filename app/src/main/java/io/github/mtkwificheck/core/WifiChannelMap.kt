package io.github.mtkwificheck.core

object WifiChannelMap {
    fun frequencyToChannel(frequencyMhz: Int): Int? = when {
        frequencyMhz == 2484 -> 14
        frequencyMhz in 2412..2472 && (frequencyMhz - 2407) % 5 == 0 -> (frequencyMhz - 2407) / 5
        frequencyMhz in 5000..5895 && (frequencyMhz - 5000) % 5 == 0 -> (frequencyMhz - 5000) / 5
        frequencyMhz in 5955..7115 && (frequencyMhz - 5950) % 5 == 0 -> (frequencyMhz - 5950) / 5
        frequencyMhz == 5935 -> 2
        else -> null
    }

    fun bandLabel(frequencyMhz: Int): String = when {
        frequencyMhz in 2400..2500 -> "2.4 GHz"
        frequencyMhz in 4900..5900 -> "5 GHz"
        frequencyMhz in 5925..7125 -> "6 GHz"
        else -> "$frequencyMhz MHz"
    }
}
