package com.zeusvault.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Colour themes. Each keeps the clay recipe — one main colour and one accent, each in several
 * intensities of the same shade — and has its own day and night versions with readable contrast
 * (muted text on cards is at least 4.5:1). The default is the original violet and peach.
 */
data class Palette(
    val id: String,
    val name: String,
    val light: ClayColors,
    val dark: ClayColors,
)

private data class Tones(
    val bg: Long, val surface: Long, val text: Long, val muted: Long, val faint: Long,
    val p1: Long, val p2: Long, val p3: Long, val p5: Long, val pInk: Long,
    val s1: Long, val s2: Long, val s3: Long, val s5: Long, val sInk: Long,
    val success: Long,
)

private fun clay(dark: Boolean, t: Tones) = ClayColors(
    isDark = dark,
    background = Color(t.bg), surface = Color(t.surface), text = Color(t.text), muted = Color(t.muted), faint = Color(t.faint),
    violet1 = Color(t.p1), violet2 = Color(t.p2), violet3 = Color(t.p3), violet5 = Color(t.p5), violetInk = Color(t.pInk),
    peach1 = Color(t.s1), peach2 = Color(t.s2), peach3 = Color(t.s3), peach5 = Color(t.s5), peachInk = Color(t.sInk),
    onHero = Color.White,
    shadow = if (dark) Color(0x8C000000) else Color(t.p5).copy(alpha = 0.20f),
    shadowLight = if (dark) Color(t.p5).copy(alpha = 0.06f) else Color(0xF2FFFFFF),
    highlight = if (dark) Color(0x1AFFFFFF) else Color(0xD9FFFFFF),
    innerShade = if (dark) Color(0x4D000000) else Color(t.p5).copy(alpha = 0.10f),
    success = Color(t.success),
)

object Palettes {
    val violetPeach = Palette("violet", "Violet & Peach", LightClay, DarkClay)

    val oceanCoral = Palette(
        "ocean", "Ocean & Coral",
        clay(false, Tones(0xFFEEF6F9, 0xFFFAFDFE, 0xFF17323D, 0xFF4F6B78, 0xFF7E97A3, 0xFFE0F2F7, 0xFFBEE3EE, 0xFF5FB3D1, 0xFF1A7299, 0xFF145C7A, 0xFFFFEDEA, 0xFFFFD3CB, 0xFFFF9E8C, 0xFFF2694F, 0xFFB0412B, 0xFF2E8B57)),
        clay(true, Tones(0xFF0E1C23, 0xFF18303A, 0xFFEAF6FA, 0xFFA3C3CF, 0xFF7FA0AD, 0xFF1C3A46, 0xFF24505F, 0xFF3A8DB0, 0xFF6CC4E6, 0xFFFFFFFF, 0xFF3A2626, 0xFF5C3532, 0xFFC9705E, 0xFFFF9C87, 0xFFFF9C87, 0xFF6FD3A0)),
    )

    val forestAmber = Palette(
        "forest", "Forest & Amber",
        clay(false, Tones(0xFFEFF7F1, 0xFFFBFEFC, 0xFF1B3326, 0xFF4E6A5A, 0xFF7C9887, 0xFFE3F4EA, 0xFFC3E6D1, 0xFF6CC08D, 0xFF24774A, 0xFF1F6640, 0xFFFFF4DE, 0xFFFFE2A8, 0xFFF7BE52, 0xFFE89B12, 0xFF8F5D00, 0xFF2E8B57)),
        clay(true, Tones(0xFF0F1D16, 0xFF1A3024, 0xFFEAF6EE, 0xFFA5C6B2, 0xFF80A28D, 0xFF1F3A2B, 0xFF2A5039, 0xFF3F9A66, 0xFF78D49F, 0xFFFFFFFF, 0xFF3A2F1A, 0xFF5C4920, 0xFFC99A3D, 0xFFFFC861, 0xFFFFC861, 0xFF78D49F)),
    )

    val rosePlum = Palette(
        "rose", "Rose & Plum",
        clay(false, Tones(0xFFFBF0F5, 0xFFFFFBFD, 0xFF3A1F2C, 0xFF73525F, 0xFF9C7C89, 0xFFFCE7F0, 0xFFF8C9DC, 0xFFE58AB0, 0xFFC2457A, 0xFF8E2655, 0xFFF0E8FA, 0xFFDCCBF2, 0xFFA98AD8, 0xFF7A4FB5, 0xFF55328A, 0xFF3E9C6B)),
        clay(true, Tones(0xFF1E1218, 0xFF33202A, 0xFFFBEFF5, 0xFFD2AEBF, 0xFFAD8798, 0xFF45263A, 0xFF5E3150, 0xFFC0577F, 0xFFF08DB4, 0xFFFFFFFF, 0xFF2E2440, 0xFF44345E, 0xFF8D6BC4, 0xFFC2A3F2, 0xFFC2A3F2, 0xFF6FD3A0)),
    )

    val midnightGold = Palette(
        "midnight", "Midnight & Gold",
        clay(false, Tones(0xFFF0F2FA, 0xFFFCFCFF, 0xFF1C2240, 0xFF545B7C, 0xFF838AA8, 0xFFE6E9F8, 0xFFC9CFF0, 0xFF7C8AD9, 0xFF3A4BB8, 0xFF27348A, 0xFFFFF6DC, 0xFFFDE7A6, 0xFFE9C35A, 0xFFC9971B, 0xFF7E5D00, 0xFF3E9C6B)),
        clay(true, Tones(0xFF0D1020, 0xFF1A1F38, 0xFFEEF0FF, 0xFFAAB0D6, 0xFF858CB4, 0xFF22284A, 0xFF2E3666, 0xFF5868C9, 0xFF93A2F5, 0xFFFFFFFF, 0xFF342C14, 0xFF554419, 0xFFB8902E, 0xFFF2C553, 0xFFF2C553, 0xFF6FD3A0)),
    )

    val graphiteSky = Palette(
        "graphite", "Graphite & Sky",
        clay(false, Tones(0xFFF1F3F6, 0xFFFCFDFE, 0xFF1E2430, 0xFF555E6F, 0xFF838B9A, 0xFFE8ECF1, 0xFFCDD5DF, 0xFF8494A8, 0xFF475569, 0xFF2F3B4C, 0xFFE5F3FD, 0xFFC6E4FA, 0xFF6DB5EC, 0xFF2B8AD8, 0xFF145C96, 0xFF3E9C6B)),
        clay(true, Tones(0xFF111418, 0xFF1D222A, 0xFFF0F3F7, 0xFFAEB7C4, 0xFF8A93A1, 0xFF262D37, 0xFF333C49, 0xFF6B7A8F, 0xFFA9B6C7, 0xFFFFFFFF, 0xFF16293A, 0xFF1E3D57, 0xFF3C8AC4, 0xFF7CC4F7, 0xFF7CC4F7, 0xFF6FD3A0)),
    )

    /** Royal blue and mint on white by day, on deep navy by night: the Wallet style's own colours. */
    val walletBlue = Palette(
        "wallet", "Wallet Blue & Mint",
        clay(false, Tones(0xFFF3F5FA, 0xFFFFFFFF, 0xFF0F1530, 0xFF535C78, 0xFF8890A8, 0xFFE9EDFF, 0xFFCCD6FF, 0xFF7F97FF, 0xFF3D5AFE, 0xFF2238C9, 0xFFDDF8F2, 0xFFB2EFE2, 0xFF5CDCC2, 0xFF12A88C, 0xFF0A6F5D, 0xFF1FA971)),
        clay(true, Tones(0xFF0A0F1E, 0xFF141A2E, 0xFFEEF2FF, 0xFFA0A9C6, 0xFF7A83A2, 0xFF1B2342, 0xFF26315F, 0xFF4862E9, 0xFF7E96FF, 0xFFFFFFFF, 0xFF0E2C28, 0xFF15423B, 0xFF22A88E, 0xFF45E2C2, 0xFF45E2C2, 0xFF4FD69C)),
    )

    val all = listOf(violetPeach, oceanCoral, forestAmber, rosePlum, midnightGold, graphiteSky, walletBlue)

    fun byId(id: String?): Palette = all.firstOrNull { it.id == id } ?: violetPeach
}
