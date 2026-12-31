package com.tinyasr.studio.ui

import androidx.compose.ui.graphics.Color

data class GlassPalette(
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val glassFill: Color,
    val glassBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accentCyan: Color,
    val accentEmerald: Color,
    val accentAmber: Color,
    val accentRose: Color,
    val accentViolet: Color,
    val waveA: Color,
    val waveB: Color,
)

fun buildGlassPalette(isDark: Boolean, preset: String, alpha: Float): GlassPalette {
    val a = alpha.coerceIn(0.04f, 0.45f)
    val fill = if (isDark) Color(1f, 1f, 1f, a * 0.65f) else Color(1f, 1f, 1f, (0.45f + a).coerceAtMost(0.92f))
    val border = if (isDark) Color(1f, 1f, 1f, 0.28f) else Color(0.58f, 0.64f, 0.72f, 0.45f)

    val (wA, wB, midDark, midLight) = when (preset) {
        "crystal" -> listOf(Color(0xFF7DD3FC), Color(0xFFA78BFA), Color(0xFF041024), Color(0xFFF0F9FF))
        "ocean"   -> listOf(Color(0xFF22D3EE), Color(0xFF38BDF8), Color(0xFF031926), Color(0xFFECFEFF))
        "sunset"  -> listOf(Color(0xFFFB7185), Color(0xFFC084FC), Color(0xFF1A0920), Color(0xFFFFF1F2))
        "steel"   -> listOf(Color(0xFFE2E8F0), Color(0xFF94A3B8), Color(0xFF0F172A), Color(0xFFF1F5F9))
        else      -> listOf(Color(0xFF5EFCA0), Color(0xFF22D3EE), Color(0xFF021412), Color(0xFFF0FDF8)) // emerald
    }

    return if (isDark) {
        GlassPalette(
            bgTop = Color(0xFF000000),
            bgMid = midDark,
            bgBottom = Color(0xFF000000),
            glassFill = fill,
            glassBorder = border,
            textPrimary = Color(0xFFF8FAFC),
            textSecondary = Color(0xFFCBD5E1),
            accentCyan = Color(0xFF38BDF8),
            accentEmerald = Color(0xFF34D399),
            accentAmber = Color(0xFFFBBF24),
            accentRose = Color(0xFFFB7185),
            accentViolet = Color(0xFFA78BFA),
            waveA = wA.copy(alpha = 0.38f),
            waveB = wB.copy(alpha = 0.32f),
        )
    } else {
        GlassPalette(
            bgTop = Color(0xFFFFFFFF),
            bgMid = midLight,
            bgBottom = Color(0xFFFFFFFF),
            glassFill = fill,
            glassBorder = border,
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF334155),
            accentCyan = Color(0xFF0284C7),
            accentEmerald = Color(0xFF047857),
            accentAmber = Color(0xFFB45309),
            accentRose = Color(0xFFBE123C),
            accentViolet = Color(0xFF6D28D9),
            waveA = wA.copy(alpha = 0.42f),
            waveB = wB.copy(alpha = 0.34f),
        )
    }
}
