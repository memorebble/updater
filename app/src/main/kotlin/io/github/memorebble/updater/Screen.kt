package io.github.memorebble.updater

/**
 * How each colour looks on the screen of a watch, which is paler than a phone. The watch stores
 * them with two bits for each part. From pebble-tool, which corrects screenshots with them.
 */
val SCREEN_COLORS = intArrayOf(
    0x000000, 0x001E41, 0x004387, 0x0068CA,
    0x2B4A2C, 0x27514F, 0x16638D, 0x007DCE,
    0x5E9860, 0x5C9B72, 0x57A5A2, 0x4CB4DB,
    0x8EE391, 0x8EE69E, 0x8AEBC0, 0x84F5F1,
    0x4A161B, 0x482748, 0x40488A, 0x2F6BCC,
    0x564E36, 0x545454, 0x4F6790, 0x4180D0,
    0x759A64, 0x759D76, 0x71A6A4, 0x69B5DD,
    0x9EE594, 0x9DE7A0, 0x9BECC2, 0x95F6F2,
    0x99353F, 0x983E5A, 0x955694, 0x8F74D2,
    0x9D5B4D, 0x9D6064, 0x9A7099, 0x9587D5,
    0xAFA072, 0xAEA382, 0xABABAB, 0xA7BAE2,
    0xC9E89D, 0xC9EAA7, 0xC7F0C8, 0xC3F9F7,
    0xE35462, 0xE25874, 0xE16AA3, 0xDE83DC,
    0xE66E6B, 0xE6727C, 0xE37FA7, 0xE194DF,
    0xF1AA86, 0xF1AD93, 0xEFB5B8, 0xECC3EB,
    0xFFEEAB, 0xFFF1B5, 0xFFF6D3, 0xFFFFFF,
).also { for (i in it.indices) it[i] = it[i] or (0xFF shl 24) }

/**
 * Doubles the size of the screen into [large] and rounds its edges, for sizes that would make some
 * pixels wider than others (Scale2x).
 */
fun smooth(pixels: IntArray, large: IntArray) {
    val width = Watch.WIDTH
    for (y in 0 until Watch.HEIGHT) for (x in 0 until width) {
        val at = y * width + x
        val here = pixels[at]
        val up = if (y > 0) pixels[at - width] else here
        val down = if (y < Watch.HEIGHT - 1) pixels[at + width] else here
        val left = if (x > 0) pixels[at - 1] else here
        val right = if (x < width - 1) pixels[at + 1] else here
        val edge = up != down && left != right
        val to = (y * width * 2 + x) * 2
        large[to] = if (edge && left == up) left else here
        large[to + 1] = if (edge && up == right) right else here
        large[to + width * 2] = if (edge && left == down) left else here
        large[to + width * 2 + 1] = if (edge && down == right) right else here
    }
}
