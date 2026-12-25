package com.hdrcam.app.data

/** RGB affine transform shared by the live TextureView, chips and final full-size image. */
enum class Look(val title: String, private val saturation: Float = 1f,
                private val contrast: Float = 1f, private val red: Float = 0f,
                private val green: Float = 0f, private val blue: Float = 0f) {
    ORIGINAL("Original"),
    VIVID("Vivid", 1.34f, 1.09f, 4f, 2f),
    CINEMA("Cinema", .82f, 1.13f, 5f, 3f, -4f),
    PORTRAIT("Petal", .91f, .96f, 13f, 2f, 5f),
    MOSS("Forest", 1.09f, 1.12f, -9f, 4f, -3f),
    DAWN("Honey", 1.14f, 1.03f, 15f, 5f, -12f),
    ICE("Glacier", .91f, 1.06f, -9f, 4f, 14f),
    FADE("Film", .77f, .83f, 9f, 4f, -1f),
    DUSK("Twilight", 1.1f, 1.12f, 5f, -6f, 12f),
    MONO("Mono", 0f, 1.14f),
    SAND("Sepia", .12f, .97f, 22f, 5f, -21f),
    NOIR("Noir", 0f, 1.48f, -13f, -13f, -13f);

    fun matrix(strength: Int): FloatArray {
        val mix = strength.coerceIn(0,100)/100f
        val rgb = floatArrayOf(red, green, blue)
        val y = floatArrayOf(.2126f, .7152f, .0722f)
        return FloatArray(20).also { m ->
            for (i in 0..2) {
                for (j in 0..2) {
                    val identity = if (i == j) 1f else 0f
                    val tinted = contrast * ((1 - saturation) * y[j] + identity * saturation)
                    m[i*5+j] = identity + (tinted - identity) * mix
                }
                m[i*5+4] = ((1 - contrast) * 128f + rgb[i]) * mix
            }
            // Split toning depends on luminance and keeps the neutrals gentle.
            if (this == CINEMA) {
                for (j in 0..2) {
                    m[j] += .17f * y[j] * mix
                    m[10+j] -= .12f * y[j] * mix
                }
                m[4] -= 21 * mix
                m[14] += 15 * mix
            }
            m[18] = 1f
        }
    }
}
