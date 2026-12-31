package com.tinyasr.studio.ui

import androidx.compose.ui.graphics.Color

data class GlassPalette(
    val bgTop: Color,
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
)

val DarkGlassPalette = GlassPalette(
    bgTop = Color(0xFF000000),
    bgBottom = Color(0xFF021412),
    glassFill = Color(0x18FFFFFF),
    glassBorder = Color(0x44FFFFFF),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFFCBD5E1),
    accentCyan = Color(0xFF38BDF8),
    accentEmerald = Color(0xFF34D399),
    accentAmber = Color(0xFFFBBF24),
    accentRose = Color(0xFFFB7185),
    accentViolet = Color(0xFFA78BFA),
)

val LightGlassPalette = GlassPalette(
    bgTop = Color(0xFFFFFFFF),
    bgBottom = Color(0xFFF0FDF8),
    glassFill = Color(0x99FFFFFF),
    glassBorder = Color(0x9994A3B8),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF334155),
    accentCyan = Color(0xFF0284C7),
    accentEmerald = Color(0xFF047857),
    accentAmber = Color(0xFFB45309),
    accentRose = Color(0xFFBE123C),
    accentViolet = Color(0xFF6D28D9),
)
