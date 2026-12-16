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

/** What one app tile looks like (ROW/GRID templates). */
enum class TileStyle {
    /** The app's TV banner, 16:9. */
    BANNER,

    /** The square app icon with its name underneath (Classic). */
    ICON,

    /** A card holding the icon and the name inside it (Modern, Gamer). */
    CARD,
}

/** Painted background art, rendered once (see [SceneDrawable]). */
enum class Scene { NONE, WAVES, GLASS, NEON }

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
    val tile: TileStyle = TileStyle.BANNER,
    val scene: Scene = Scene.NONE,
    /** Rows of tiles shown before the "All apps" tile (0 = show every app). */
    val rows: Int = 0,
    /** Icon size inside a [TileStyle.CARD]. */
    val iconDp: Int = 0,
    /** Gap above the tiles, as a fraction of the screen height. */
    val topGap: Float = 0f,
    /** [topGap] when the recommendations row is shown underneath the apps. */
    val topGapWithPicks: Float = topGap,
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
        background = 0xFF050B1E.toInt(),
        backgroundEnd = 0xFF0A1C4F.toInt(),
        surface = 0x00000000,
        surfaceFocus = 0x3318307A,
        accent = 0xFF3D7BFF.toInt(),
        text = 0xFFF2F6FF.toInt(),
        textDim = 0xFFA9B8DA.toInt(),
        layout = AppLayout.ROW,
        labels = LabelMode.ALWAYS,
        tileWidthDp = 116,
        tileHeightDp = 116,
        cornerDp = 24,
        focusScale = 1.1f,
        clockSp = 46f,
        glow = false,
        tile = TileStyle.ICON,
        scene = Scene.WAVES,
        rows = 1,
        topGap = 0.38f,
        topGapWithPicks = 0.12f,
    ),
    MODERN(
        id = "modern",
        title = R.string.template_modern,
        description = R.string.template_modern_desc,
        background = 0xFF1A1D24.toInt(),
        backgroundEnd = 0xFF2B2F3A.toInt(),
        surface = 0x14FFFFFF,
        surfaceFocus = 0x29FFFFFF,
        accent = 0xFF5AA0FF.toInt(),
        text = 0xFFF5F7FA.toInt(),
        textDim = 0xFFB4BAC8.toInt(),
        layout = AppLayout.GRID,
        labels = LabelMode.ALWAYS,
        tileWidthDp = 148,
        tileHeightDp = 124,
        cornerDp = 20,
        focusScale = 1.08f,
        clockSp = 46f,
        glow = false,
        tile = TileStyle.CARD,
        scene = Scene.GLASS,
        rows = 2,
        iconDp = 56,
        topGap = 0.05f,
        topGapWithPicks = 0.01f,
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
        background = 0xFF05030C.toInt(),
        backgroundEnd = 0xFF12082C.toInt(),
        surface = 0xCC0C0820.toInt(),
        surfaceFocus = 0xE6180E36.toInt(),
        accent = 0xFFFF2BD6.toInt(),
        text = 0xFFF4EEFF.toInt(),
        textDim = 0xFFB3A6DA.toInt(),
        layout = AppLayout.ROW,
        labels = LabelMode.ALWAYS,
        tileWidthDp = 128,
        tileHeightDp = 136,
        cornerDp = 14,
        focusScale = 1.1f,
        clockSp = 46f,
        glow = true,
        tile = TileStyle.CARD,
        scene = Scene.NEON,
        rows = 1,
        iconDp = 64,
        topGap = 0.22f,
        topGapWithPicks = 0.08f,
    );

    companion object {
        val DEFAULT = CLASSIC
        fun fromId(id: String?): Template? = entries.firstOrNull { it.id == id }
    }
}
