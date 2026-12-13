package dev.swifthome.launcher

import androidx.annotation.StringRes

/** How the app tiles are arranged on the home screen. */
enum class AppLayout {
    ROW,
    GRID,

    /** Cinematic: ambient backdrop + featured app on top, one shelf of large cards. */
    HERO,

    /** "Your way": the user's own rows and blocks (see custom.CustomHome). */
    CUSTOM,
}

/** When the app name is shown under a tile. */
enum class LabelMode { ALWAYS, ON_FOCUS, NEVER }

/**
 * A home screen template: a complete visual preset the user picks on first
 * launch (and can change later). Colors are ARGB ints so no theme inflation or
 * extra resources are needed at runtime.
 */
enum class Template(
    val id: String,
    @StringRes val title: Int,
    @StringRes val description: Int,
    val background: Int,
    val backgroundEnd: Int,
    val surface: Int,
    val surfaceFocus: Int,
    val accent: Int,
    val text: Int,
    val textDim: Int,
    val layout: AppLayout,
    val labels: LabelMode,
    val tileWidthDp: Int,
    val tileHeightDp: Int,
    val cornerDp: Int,
    val focusScale: Float,
    val clockSp: Float,
    val glow: Boolean,
    /** Accent outline on focus; when false the card lifts with a shadow instead. */
    val focusBorder: Boolean = true,
) {
    MINIMAL(
        id = "minimal",
        title = R.string.template_minimal,
        description = R.string.template_minimal_desc,
        background = 0xFF000000.toInt(),
        backgroundEnd = 0xFF000000.toInt(),
        surface = 0x00000000,
        surfaceFocus = 0xFF1C1C1E.toInt(),
        accent = 0xFFFFFFFF.toInt(),
        text = 0xFFFFFFFF.toInt(),
        textDim = 0xFF8E8E93.toInt(),
        layout = AppLayout.CUSTOM,
        labels = LabelMode.NEVER,
        tileWidthDp = 128,
        tileHeightDp = 72,
        cornerDp = 12,
        focusScale = 1.08f,
        clockSp = 72f,
        glow = false,
    ),
    CLASSIC(
        id = "classic",
        title = R.string.template_classic,
        description = R.string.template_classic_desc,
        background = 0xFF0B0D12.toInt(),
        backgroundEnd = 0xFF0B0D12.toInt(),
        surface = 0xFF1A1D26.toInt(),
        surfaceFocus = 0xFF2A2F3D.toInt(),
        accent = 0xFF4F8CFF.toInt(),
        text = 0xFFF2F4F8.toInt(),
        textDim = 0xFF8A90A0.toInt(),
        layout = AppLayout.ROW,
        labels = LabelMode.ON_FOCUS,
        tileWidthDp = 192,
        tileHeightDp = 108,
        cornerDp = 14,
        focusScale = 1.12f,
        clockSp = 28f,
        glow = false,
    ),
    MODERN(
        id = "modern",
        title = R.string.template_modern,
        description = R.string.template_modern_desc,
        background = 0xFF14161C.toInt(),
        backgroundEnd = 0xFF232733.toInt(),
        surface = 0xFF262A36.toInt(),
        surfaceFocus = 0xFF363C4D.toInt(),
        accent = 0xFF7CC4FF.toInt(),
        text = 0xFFF5F7FA.toInt(),
        textDim = 0xFF9AA1B2.toInt(),
        layout = AppLayout.GRID,
        labels = LabelMode.ALWAYS,
        tileWidthDp = 176,
        tileHeightDp = 99,
        cornerDp = 22,
        focusScale = 1.1f,
        clockSp = 32f,
        glow = false,
    ),
    PREMIUM(
        id = "premium",
        title = R.string.template_premium,
        description = R.string.template_premium_desc,
        background = 0xFF09090B.toInt(),
        backgroundEnd = 0xFF15151A.toInt(),
        surface = 0x1FFFFFFF,
        surfaceFocus = 0x33FFFFFF,
        accent = 0xFFFFFFFF.toInt(),
        text = 0xFFF4F4F6.toInt(),
        textDim = 0xFFA3A3AD.toInt(),
        layout = AppLayout.HERO,
        labels = LabelMode.ALWAYS,
        tileWidthDp = 168,
        tileHeightDp = 94,
        cornerDp = 14,
        focusScale = 1.1f,
        clockSp = 22f,
        glow = false,
        focusBorder = false,
    ),
    GAMER(
        id = "gamer",
        title = R.string.template_gamer,
        description = R.string.template_gamer_desc,
        background = 0xFF07060D.toInt(),
        backgroundEnd = 0xFF1A0F2E.toInt(),
        surface = 0xFF151025.toInt(),
        surfaceFocus = 0xFF241A40.toInt(),
        accent = 0xFF00F0FF.toInt(),
        text = 0xFFF0EAFF.toInt(),
        textDim = 0xFF9C8CC8.toInt(),
        layout = AppLayout.GRID,
        labels = LabelMode.ON_FOCUS,
        tileWidthDp = 176,
        tileHeightDp = 99,
        cornerDp = 8,
        focusScale = 1.14f,
        clockSp = 32f,
        glow = true,
    );

    companion object {
        val DEFAULT = CLASSIC
        fun fromId(id: String?): Template? = entries.firstOrNull { it.id == id }
    }
}
