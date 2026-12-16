package dev.swifthome.launcher

import android.annotation.SuppressLint
import android.app.Activity
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.window.OnBackInvokedDispatcher
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.swifthome.launcher.ambient.AmbientController
import dev.swifthome.launcher.cleanup.CleanupActivity
import dev.swifthome.launcher.custom.CustomHome
import dev.swifthome.launcher.custom.CustomizeActivity
import dev.swifthome.launcher.custom.HomeLayout
import dev.swifthome.launcher.custom.Wallpapers
import dev.swifthome.launcher.perf.PerformanceActivity
import dev.swifthome.launcher.ambient.Games
import dev.swifthome.launcher.ambient.Landscapes
import dev.swifthome.launcher.ambient.Net
import dev.swifthome.launcher.ambient.Pick
import dev.swifthome.launcher.ambient.Picks
import dev.swifthome.launcher.ambient.YouTubeFeed
import dev.swifthome.launcher.ambient.YouTubeVideo
import java.io.File
import java.util.concurrent.Executors

/**
 * SwiftHome home screen.
 *
 * Plain Activity + RecyclerView on purpose: no AppCompat, no Compose and no
 * Leanback library, to keep memory usage and startup time as low as possible.
 */
class MainActivity : Activity() {

    // Pictures and network (TMDB, YouTube, landscapes): can wait up to the network timeout.
    private val io = Executors.newSingleThreadExecutor()

    // The app list only: never queued behind a slow download, so the home is never empty.
    private val appsIo = Executors.newSingleThreadExecutor()

    // Reload the app list only after an install/uninstall/update, not on every return home.
    @Volatile private var appsDirty = true

    // Whether [apps] holds square icons (true) or TV banners (false).
    private var appsSquare = false
    private val packagesReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            appsDirty = true
        }
    }
    private lateinit var adapter: AppAdapter
    private lateinit var appRow: RecyclerView
    private lateinit var store: TemplateStore
    private var applied: Template? = null

    // HERO templates: featured app + ambient backdrop, updated shortly after focus settles.
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var heroEntry: AppEntry? = null
    private var pendingHero: AppEntry? = null
    private val ambientCache = HashMap<String, BitmapDrawable>()
    private val showPendingHero = Runnable { pendingHero?.let(::showHero) }

    // HERO templates: "trending this week" shelf (TMDB).
    private lateinit var pickAdapter: PickAdapter
    private lateinit var pickRow: RecyclerView
    @Volatile private var heroPick: Pick? = null
    private var pendingPick: Pick? = null
    private val showPendingPick = Runnable { pendingPick?.let(::showPickHero) }
    private var picksMode = false
    private var hasPicks = false

    // HERO templates: one landscape photo per visit as the backdrop of non-streaming apps.
    private var landscape: BitmapDrawable? = null
    private var landscapeLoading = false

    // HERO templates: newest videos from your YouTube subscriptions on the YouTube tile.
    private var ytVideos: List<YouTubeVideo> = emptyList()
    private var ytShown: YouTubeVideo? = null
    private var ytIndex = 0
    private val nextYouTube = Runnable { heroEntry?.let { showYouTube(it, ytIndex) } }

    // HERO templates: left navigation panel and the "all apps" grid section.
    private lateinit var sidePanel: SidePanel
    private lateinit var content: ViewGroup
    private var apps: List<AppEntry> = emptyList()
    private var focusBeforePanel: View? = null

    // "Your way" template: the user's own rows.
    private lateinit var customHome: CustomHome

    // HERO templates: landscape intro shown when the TV turns on; any key reveals the apps.
    private var introView: View? = null
    private var intro: AmbientController? = null
    private var introRequested = false
    private var screenOnAt = 0L
    private val screenOnReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOnAt = SystemClock.elapsedRealtime()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = TemplateStore(this)

        adapter = AppAdapter(::launch, ::onAppFocused, onAllApps = ::showAllApps)
        appRow = findViewById<RecyclerView>(R.id.app_row).apply {
            setHasFixedSize(true)
            adapter = this@MainActivity.adapter
        }

        findViewById<View>(R.id.search_bar).apply {
            setOnClickListener { openSearch() }
            setOnLongClickListener { openTemplatePicker(); true }
        }

        findViewById<View>(R.id.top_search).apply {
            setOnClickListener { openSearch() }
            setOnLongClickListener { openTemplatePicker(); true }
        }
        findViewById<View>(R.id.top_network).setOnClickListener { openNetworkSettings() }
        findViewById<View>(R.id.top_settings).setOnClickListener { openSettingsMenu() }
        // The date follows the clock: refreshed whenever the minute changes.
        findViewById<TextClock>(R.id.top_clock).addTextChangedListener(
            object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) = updateDate()
            },
        )

        pickAdapter = PickAdapter(io, ::openPick, ::onPickFocused)
        pickRow = findViewById<RecyclerView>(R.id.picks_row).apply {
            setHasFixedSize(true)
            layoutManager = LinearLayoutManager(this@MainActivity, RecyclerView.HORIZONTAL, false)
            adapter = pickAdapter
        }

        content = findViewById(R.id.content)
        sidePanel = SidePanel(findViewById(R.id.side_panel), panelActions)
        customHome = CustomHome(
            activity = this,
            scroll = findViewById(R.id.custom_scroll),
            io = io,
            hint = findViewById(R.id.hint_templates),
            launch = ::launch,
            openCustomize = ::openCustomize,
            openSearch = ::openSearch,
        )

        ignoreBack()
        ContextCompat.registerReceiver(
            this,
            screenOnReceiver,
            IntentFilter(Intent.ACTION_SCREEN_ON),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        ContextCompat.registerReceiver(
            this,
            packagesReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED) // enabled/disabled (e.g. "Clean up TV")
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // Old cached pictures pile up on TVs with little storage; trim once per start.
        val cache = cacheDir
        io.execute { Net.pruneCache(cache) }
        if (store.selected == null) {
            openTemplatePicker()
        } else {
            // First start (usually at boot): greet with the landscapes.
            introRequested = savedInstanceState == null
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_AMBIENT, false)) introRequested = true
    }

    override fun onResume() {
        super.onResume()
        val before = applied
        applyTemplate(store.current)
        // Same design as before: refresh its recommendations (free while the cache is fresh).
        applied?.takeIf { it === before && it.tile != TileStyle.BANNER }?.let(::loadDesignedPicks)
        if (applied?.layout == AppLayout.CUSTOM) applyCustomLook()
        if (applied?.tile != TileStyle.BANNER) {
            updateDate()
            updateNetworkIcon()
        }
        refreshApps()
        // Google TV: the Home key needs HomeService; offer to switch it on (once per start).
        if (store.selected != null) HomeSetup.maybeAsk(this)
        // Also greet when coming back right after the TV woke from standby.
        val justWoke = SystemClock.elapsedRealtime() - screenOnAt < SCREEN_ON_WINDOW_MS
        if (introRequested || justWoke) {
            introRequested = false
            screenOnAt = 0L
            showIntro()
        }
    }

    override fun onStop() {
        // Leaving for an app: drop the intro and its photos right away.
        hideIntro(animate = false)
        if (customHome.isMoving) customHome.finishMove() // HOME/app opened mid-move: keep the spot
        if (allAppsShown) collapseAllApps(refocus = false) // back home = the short list again
        landscape = null // a fresh landscape is picked on the next visit
        heroEntry = null
        heroPick = null
        // Don't keep the backdrop (and its GPU texture) while the user watches
        // another app; it is reloaded for the focused card when we come back.
        ui.removeCallbacks(nextYouTube)
        findViewById<ImageView>(R.id.backdrop).apply {
            animate().cancel()
            setImageDrawable(null)
        }
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // In the background (or the system is short on RAM): drop rebuildable caches.
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            wallpaperImage = null
            ambientCache.clear()
            pickAdapter.trimImages()
            customHome.trimImages()
        }
    }

    private fun showIntro() {
        if (applied?.layout != AppLayout.HERO) return
        val view = introView ?: layoutInflater.inflate(R.layout.dream_ambient, findViewById(R.id.root), false).also {
            it.elevation = Styles.dp(this, 40).toFloat() // above the side panel
            findViewById<ViewGroup>(R.id.root).addView(it)
            introView = it
            intro = AmbientController(it)
        }
        if (sidePanel.isOpen) closePanel(restoreFocus = false)
        view.animate().cancel()
        view.alpha = 1f
        view.visibility = View.VISIBLE
        intro?.start()
    }

    private fun hideIntro(animate: Boolean = true) {
        val view = introView?.takeIf { it.visibility == View.VISIBLE } ?: return
        val done: () -> Unit = {
            view.visibility = View.GONE
            intro?.stop()
        }
        if (animate) view.animate().alpha(0f).setDuration(INTRO_FADE_MS).withEndAction(done).start() else done()
    }

    private val introShowing: Boolean
        get() = introView?.visibility == View.VISIBLE && introView?.alpha == 1f

    override fun onDestroy() {
        unregisterReceiver(screenOnReceiver)
        unregisterReceiver(packagesReceiver)
        hideIntro(animate = false)
        ui.removeCallbacksAndMessages(null)
        io.shutdownNow()
        appsIo.shutdownNow()
        super.onDestroy()
    }

    // API 33+ uses OnBackInvokedCallback (registered in onCreate); KEYCODE_BACK is
    // only the fallback for older TVs, which have no back gesture.
    @SuppressLint("GestureBackNavigation")
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_MENU -> {
                if (applied?.layout == AppLayout.CUSTOM) openCustomize() else openTemplatePicker()
                return true
            }
            // A launcher is the bottom of the stack: Back only drives the panel (API < 33).
            KeyEvent.KEYCODE_BACK -> {
                onBack()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun ignoreBack() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            ) { onBack() }
        }
    }

    /** HERO: Back opens the panel, folds its app list, or closes it. Elsewhere it does nothing. */
    private fun onBack() {
        if (applied?.layout == AppLayout.CUSTOM && customHome.isMoving) customHome.finishMove()
        if (allAppsShown) collapseAllApps(refocus = true)
        if (applied?.layout != AppLayout.HERO) return
        when {
            !sidePanel.isOpen -> openPanel()
            !sidePanel.handleBack() -> closePanel()
        }
    }

    // LEFT at the start of the shelf/grid (or on the search pill) opens the panel; RIGHT closes it.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Intro on screen: the first key press only reveals the apps.
        if (introShowing) {
            if (event.action == KeyEvent.ACTION_UP) hideIntro()
            return true
        }
        // "Your way": while moving an app the arrows carry it.
        if (applied?.layout == AppLayout.CUSTOM && customHome.handleKey(event)) return true
        if (applied?.layout == AppLayout.HERO && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> if (!sidePanel.isOpen && atLeftEdge()) {
                    openPanel()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (sidePanel.isOpen) {
                    closePanel()
                    return true
                }
                // Titles are hidden while browsing apps: DOWN from the apps reveals them.
                KeyEvent.KEYCODE_DPAD_DOWN -> if (!picksMode && hasPicks && currentFocus?.parent === appRow) {
                    setPicksMode(true)
                    pickRow.post {
                        val lm = pickRow.layoutManager as? LinearLayoutManager
                        val pos = lm?.findFirstCompletelyVisibleItemPosition()?.takeIf { it >= 0 } ?: 0
                        pickRow.findViewHolderForAdapterPosition(pos)?.itemView?.requestFocus()
                    }
                    return true
                }
                // The app shelf is hidden while browsing titles: UP brings it back.
                KeyEvent.KEYCODE_DPAD_UP -> if (picksMode && currentFocus?.parent === pickRow) {
                    setPicksMode(false)
                    appRow.post {
                        val lm = appRow.layoutManager as? LinearLayoutManager
                        val pos = lm?.findFirstCompletelyVisibleItemPosition()?.takeIf { it >= 0 } ?: 0
                        appRow.findViewHolderForAdapterPosition(pos)?.itemView?.requestFocus()
                    }
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun atLeftEdge(): Boolean {
        val focused = currentFocus ?: return true
        if (focused.id == R.id.search_bar) return true
        if (focused.parent === pickRow) return pickRow.getChildAdapterPosition(focused) == 0
        if (focused.parent !== appRow) return false
        val pos = appRow.getChildAdapterPosition(focused)
        val lm = appRow.layoutManager
        return if (lm is GridLayoutManager) pos % lm.spanCount == 0 else pos == 0
    }

    private fun openPanel() {
        focusBeforePanel = currentFocus
        content.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        content.animate().alpha(0.35f).setDuration(PANEL_DIM_MS).start()
        sidePanel.open()
    }

    private fun closePanel(restoreFocus: Boolean = true) {
        sidePanel.close()
        content.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        content.animate().alpha(1f).setDuration(PANEL_DIM_MS).start()
        if (restoreFocus) {
            val back = focusBeforePanel?.takeIf { it.isAttachedToWindow && it.isShown }
            if (back?.requestFocus() != true) appRow.getChildAt(0)?.requestFocus()
        }
    }

    private val panelActions = object : SidePanel.Actions {
        override fun onSearch() {
            closePanel()
            openSearch()
        }

        override fun onHome() {
            closePanel()
        }

        override fun onStyle() {
            closePanel()
            openTemplatePicker()
        }

        override fun onCleanup() {
            closePanel()
            startActivity(Intent(this@MainActivity, CleanupActivity::class.java))
        }

        override fun onTmdb() {
            closePanel()
            startActivity(Intent(this@MainActivity, TmdbKeyActivity::class.java))
        }

        override fun onPerformance() {
            closePanel()
            startActivity(Intent(this@MainActivity, PerformanceActivity::class.java))
        }

        override fun onYouTube() {
            closePanel()
            startActivity(Intent(this@MainActivity, YouTubeLoginActivity::class.java))
        }

        override fun onTvSettings() {
            closePanel()
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this@MainActivity, R.string.error_launch, Toast.LENGTH_SHORT).show()
            }
        }

        override fun onLaunch(entry: AppEntry) {
            closePanel()
            launch(entry)
        }
    }

    /** Focuses the first card once the (possibly new) layout manager has laid it out. */
    private fun focusFirstApp() {
        appRow.scrollToPosition(0)
        appRow.viewTreeObserver.addOnGlobalLayoutListener(
            object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    appRow.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    appRow.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
                }
            },
        )
        appRow.requestLayout()
    }

    private fun applyTemplate(t: Template) {
        if (t == applied) return
        applied = t
        if (t.layout != AppLayout.HERO && sidePanel.isOpen) closePanel(restoreFocus = false)
        sidePanel.bind(t, apps)

        findViewById<View>(R.id.root).background = Styles.background(t)
        findViewById<View>(R.id.search_bar).background = Styles.focusable(this, t, cornerDp = 28, strokeDp = 2)
        findViewById<ImageView>(R.id.search_icon).setColorFilter(t.textDim)
        findViewById<TextView>(R.id.search_hint).setTextColor(t.textDim)
        findViewById<TextView>(R.id.row_title).setTextColor(t.text)
        findViewById<TextView>(R.id.hint_templates).setTextColor(t.textDim)
        findViewById<TextClock>(R.id.clock).apply {
            setTextColor(t.text)
            textSize = t.clockSp
        }

        val grid = t.layout == AppLayout.GRID
        appRow.layoutManager =
            if (grid) GridLayoutManager(this, gridColumns(t))
            else LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        // A vertical grid scrolls: keep its cards from painting over the title above it.
        // A single row stays unclipped so the focused card can grow past the edges.
        appRow.clipChildren = grid
        appRow.clipToPadding = grid
        applyHeroLayout(t)
        adapter.setTemplate(t)

        val custom = t.layout == AppLayout.CUSTOM
        findViewById<View>(R.id.custom_scroll).visibility = if (custom) View.VISIBLE else View.GONE
        findViewById<View>(R.id.row_title).visibility = if (custom) View.GONE else View.VISIBLE
        appRow.visibility = if (custom) View.GONE else View.VISIBLE
        // "Your way" places the clock and the search bar itself, as blocks.
        (findViewById<View>(R.id.search_bar).parent as View).visibility = if (custom) View.GONE else View.VISIBLE
        if (!custom) findViewById<TextView>(R.id.hint_templates).setText(R.string.hint_templates)
        applyDesignedLayout(t)
    }

    /**
     * Classic / Modern / Gamer: painted background, clock + date and round
     * buttons on top, square icons or cards, and a short list of apps that ends
     * in an "All apps" tile.
     */
    private fun applyDesignedLayout(t: Template) {
        val designed = t.tile != TileStyle.BANNER
        findViewById<View>(R.id.top_bar).visibility = if (designed) View.VISIBLE else View.GONE
        allAppsShown = false
        val lp = appRow.layoutParams as LinearLayout.LayoutParams
        if (!designed) {
            lp.marginStart = 0
            lp.topMargin = Styles.dp(this, 12)
            appRow.setPadding(0, appRow.paddingTop, 0, appRow.paddingBottom)
            appRow.layoutParams = lp
            adapter.setLimit(Int.MAX_VALUE)
            return
        }
        (findViewById<View>(R.id.search_bar).parent as View).visibility = View.GONE
        findViewById<View>(R.id.row_title).visibility = View.GONE
        findViewById<View>(R.id.hint_templates).visibility = View.GONE
        findViewById<TextClock>(R.id.top_clock).apply {
            setTextColor(t.text)
            textSize = t.clockSp
        }
        findViewById<TextView>(R.id.top_date).setTextColor(t.textDim)
        for (id in intArrayOf(R.id.top_search, R.id.top_network, R.id.top_settings)) {
            findViewById<ImageView>(id).apply {
                background = Styles.headerButton(this@MainActivity, t)
                setColorFilter(t.text)
            }
        }
        // Room around the edge tiles so their glow and zoom are not cut off.
        val edge = Styles.dp(this, 14)
        lp.marginStart = -edge
        lp.topMargin = (resources.displayMetrics.heightPixels * t.topGap).toInt()
        appRow.layoutParams = lp
        appRow.setPadding(edge, Styles.dp(this, 14), edge, Styles.dp(this, 14))
        adapter.setLimit(shortListSize(t))
        updateDate()
        updateNetworkIcon()
        designedPicks = emptyList()
        loadDesignedPicks(t)
    }

    // Classic / Modern / Gamer: every app shown (after "All apps"), until Back or leaving home.
    private var allAppsShown = false

    private fun shortListSize(t: Template): Int =
        if (t.rows <= 0) Int.MAX_VALUE else (gridColumns(t) * t.rows - 1).coerceAtLeast(1)

    private fun showAllApps() {
        val first = shortListSize(applied ?: return)
        allAppsShown = true
        adapter.setLimit(Int.MAX_VALUE)
        showDesignedPicks()
        // Land on the first app that was hidden.
        appRow.post {
            appRow.scrollToPosition(first)
            appRow.post { appRow.findViewHolderForAdapterPosition(first)?.itemView?.requestFocus() }
        }
    }

    private fun collapseAllApps(refocus: Boolean) {
        allAppsShown = false
        applied?.let { adapter.setLimit(shortListSize(it)) }
        showDesignedPicks()
        if (refocus) focusFirstApp() else appRow.scrollToPosition(0)
    }

    // Classic / Modern / Gamer: recommendations under the apps (TMDB titles, or games on Gamer).
    private var designedPicks: List<Pick> = emptyList()

    private fun loadDesignedPicks(t: Template) {
        val ctx = applicationContext
        io.execute {
            val list = try {
                if (t.scene == Scene.NEON) Games.cached(ctx) else Picks.cached(ctx)
            } catch (_: Exception) {
                emptyList()
            }
            runOnUiThread {
                if (isDestroyed || applied != t) return@runOnUiThread
                if (list == designedPicks) return@runOnUiThread // unchanged: keep focus and scroll
                designedPicks = list
                pickAdapter.submit(list, t)
                showDesignedPicks()
            }
        }
    }

    /** Shows the row when there is something in it and the full app list is not open. */
    private fun showDesignedPicks() {
        val t = applied ?: return
        if (t.tile == TileStyle.BANNER) return
        val show = designedPicks.isNotEmpty() && !allAppsShown
        val vis = if (show) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.picks_title).apply {
            visibility = vis
            setText(if (t.scene == Scene.NEON) R.string.games_title else R.string.picks_title)
            setTextColor(t.text)
            textSize = 18f
            setShadowLayer(6f, 0f, 0f, 0x80000000.toInt())
        }
        pickRow.visibility = vis
        pickRow.setPadding(Styles.dp(this, 2), Styles.dp(this, 12), 0, Styles.dp(this, 22))
        // With the row underneath, the apps move up to leave it room.
        val gap = if (show) t.topGapWithPicks else t.topGap
        appRow.layoutParams = (appRow.layoutParams as LinearLayout.LayoutParams).apply {
            topMargin = (resources.displayMetrics.heightPixels * gap).toInt()
        }
    }

    /** Popular streaming apps first (like the picture on the box), then A-Z. */
    private fun favouritesFirst(list: List<AppEntry>): List<AppEntry> =
        list.sortedBy { e ->
            FAVOURITES.indexOfFirst { e.component.packageName.startsWith(it) }.let { if (it < 0) Int.MAX_VALUE else it }
        }

    /** "Lun, 13 Dic": the locale's short date, each word capitalized, no abbreviation dots. */
    private fun updateDate() {
        val locale = java.util.Locale.getDefault()
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEdMMM")
        val text = java.text.SimpleDateFormat(pattern, locale).format(java.util.Date())
            .replace(".", "")
            .split(" ")
            .joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(locale) } }
        findViewById<TextView>(R.id.top_date).text = text
    }

    private fun updateNetworkIcon() {
        val cm = getSystemService(android.net.ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val icon = when {
            caps == null -> R.drawable.ic_wifi_off
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> R.drawable.ic_ethernet
            else -> R.drawable.ic_wifi
        }
        findViewById<ImageView>(R.id.top_network).setImageResource(icon)
    }

    private fun openNetworkSettings() {
        for (action in listOf(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS)) {
            try {
                startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
                // Try the next one.
            }
        }
        Toast.makeText(this, R.string.error_launch, Toast.LENGTH_SHORT).show()
    }

    /** The gear: style, clean-up, performance and the TV's own settings. */
    private fun openSettingsMenu() {
        TvMenu.show(
            this,
            getString(R.string.nav_settings),
            listOf(
                TvMenuItem(getString(R.string.nav_style), R.drawable.ic_style) { openTemplatePicker() },
                TvMenuItem(getString(R.string.nav_cleanup), R.drawable.ic_clean) {
                    startActivity(Intent(this, CleanupActivity::class.java))
                },
                TvMenuItem(getString(R.string.nav_performance), R.drawable.ic_speed) {
                    startActivity(Intent(this, PerformanceActivity::class.java))
                },
                TvMenuItem(getString(R.string.nav_tv_settings), R.drawable.ic_gear) {
                    try {
                        startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(this, R.string.error_launch, Toast.LENGTH_SHORT).show()
                    }
                },
            ),
        )
    }

    /** "Your way": the background color is the user's choice. */
    /** "Your way": the user's background - a color, a gradient or a picture under a dark veil. */
    private fun applyCustomLook() {
        val layout = HomeLayout.load(this)
        findViewById<View>(R.id.root).background = Wallpapers.base(layout)
        val backdrop = findViewById<ImageView>(R.id.backdrop)
        val scrim = findViewById<View>(R.id.scrim)
        if (!Wallpapers.isImage(layout.wallpaper)) {
            backdrop.visibility = View.GONE
            scrim.visibility = View.GONE
            wallpaperImage = null
            return
        }
        backdrop.visibility = View.VISIBLE
        backdrop.alpha = 1f
        backdrop.scaleType = ImageView.ScaleType.CENTER_CROP
        scrim.visibility = View.VISIBLE
        scrim.background = Styles.wallpaperVeil()
        val key = layout.wallpaper + "@" + Wallpapers.customFile(this).lastModified() + "@" + (System.currentTimeMillis() / 86_400_000L)
        wallpaperImage?.takeIf { it.first == key }?.let {
            backdrop.setImageDrawable(it.second)
            return
        }
        val m = resources.displayMetrics
        io.execute {
            val bmp = Wallpapers.imageFile(applicationContext, layout)?.let {
                Net.decode(it, m.widthPixels * BACKDROP_RES / 3, m.heightPixels * BACKDROP_RES / 3)
            }
            ui.post {
                if (isDestroyed || applied?.layout != AppLayout.CUSTOM || bmp == null) return@post
                val d = BitmapDrawable(resources, bmp)
                wallpaperImage = key to d
                backdrop.alpha = 0f
                backdrop.setImageDrawable(d)
                backdrop.animate().alpha(1f).setDuration(FADE_MS * 3).start()
            }
        }
    }

    // "Your way" picture wallpaper, kept while the home is visible (dropped when hidden).
    private var wallpaperImage: Pair<String, BitmapDrawable>? = null

    private fun openCustomize() {
        startActivity(Intent(this, CustomizeActivity::class.java))
    }

    /** Switches the screen between the cinematic HERO arrangement and the plain one. */
    private fun applyHeroLayout(t: Template) {
        val cinematic = t.layout == AppLayout.HERO
        // "All apps" keeps the cinematic look but swaps the featured block for a full grid.
        val hero = cinematic
        val visibleIfCinematic = if (cinematic) View.VISIBLE else View.GONE
        findViewById<View>(R.id.backdrop).visibility = visibleIfCinematic
        findViewById<View>(R.id.scrim).apply {
            visibility = visibleIfCinematic
            background = if (cinematic) Styles.heroScrim(t) else null
        }
        findViewById<View>(R.id.hero).visibility = if (hero) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.hero_title).setTextColor(t.text)
        findViewById<TextView>(R.id.hero_subtitle).setTextColor(t.textDim)
        findViewById<View>(R.id.hint_templates).visibility = if (cinematic) View.GONE else View.VISIBLE

        // Compact glass search pill on the left, clock pushed to the right.
        findViewById<View>(R.id.search_bar).layoutParams =
            (findViewById<View>(R.id.search_bar).layoutParams as LinearLayout.LayoutParams).apply {
                width = if (cinematic) Styles.dp(this@MainActivity, 340) else 0
                weight = if (cinematic) 0f else 1f
                height = Styles.dp(this@MainActivity, if (cinematic) 48 else 56)
            }
        findViewById<View>(R.id.header_spacer).layoutParams =
            (findViewById<View>(R.id.header_spacer).layoutParams as LinearLayout.LayoutParams).apply {
                weight = if (cinematic) 1f else 0f
            }

        // The shelf hugs the bottom; the featured block takes the free space.
        appRow.layoutParams = (appRow.layoutParams as LinearLayout.LayoutParams).apply {
            height = if (hero) LinearLayout.LayoutParams.WRAP_CONTENT else 0
            weight = if (hero) 0f else 1f
        }
        findViewById<TextView>(R.id.row_title).apply {
            setText(
                when {
                    hero -> R.string.row_your_apps
                    else -> R.string.row_apps
                },
            )
            setTextColor(if (hero) t.textDim else t.text)
            textSize = if (hero) 16f else 20f
            (layoutParams as LinearLayout.LayoutParams).topMargin = Styles.dp(this@MainActivity, if (hero) 0 else 36)
        }
        appRow.setPadding(
            appRow.paddingLeft,
            Styles.dp(this, 12),
            appRow.paddingRight,
            Styles.dp(this, if (hero) 4 else 12),
        )
        // The featured block uses the full-screen backdrop instead of a side image.
        findViewById<View>(R.id.hero_art).visibility = View.GONE
        if (!hero) {
            findViewById<View>(R.id.picks_title).visibility = View.GONE
            pickRow.visibility = View.GONE
        }
        heroEntry = null
        heroPick = null
        if (cinematic) adapter.firstItem?.let(::showHero)
    }

    private fun onAppFocused(entry: AppEntry) {
        if (applied?.layout != AppLayout.HERO) return
        pendingHero = entry
        setPicksMode(false)
        ui.removeCallbacks(showPendingHero)
        ui.removeCallbacks(showPendingPick)
        // Wait until fast scrolling settles so we don't redraw the backdrop per step.
        ui.postDelayed(showPendingHero, HERO_DELAY_MS)
    }

    private fun showHero(entry: AppEntry) {
        if (entry == heroEntry) return
        heroEntry = entry
        val t = applied ?: return

        heroPick = null
        findViewById<TextView>(R.id.hero_title).text = entry.label
        findViewById<TextView>(R.id.hero_subtitle).setText(R.string.hero_open)
        animateHeroText()

        val pkg = entry.component.packageName
        ui.removeCallbacks(nextYouTube)
        ytShown = null
        if (pkg == YouTubeFeed.PACKAGE && YouTubeFeed(this).isConnected) {
            // YouTube: newest uploads from your subscriptions, rotating.
            loadYouTube(entry)
        } else if (Picks.isStreaming(pkg)) {
            // Netflix, Prime...: what is most popular on that service right now.
            io.execute {
                // Scrolled past this tile while earlier downloads ran: don't fetch for it.
                if (heroEntry != entry) return@execute
                val top = Picks.topFor(applicationContext, pkg)
                val bmp = top?.let(::heroImage)
                ui.post {
                    if (isDestroyed || heroEntry != entry) return@post
                    if (top != null && bmp != null) {
                        findViewById<TextView>(R.id.hero_subtitle).text = getString(R.string.hero_popular_now, top.title)
                        swapBackdrop(BitmapDrawable(resources, bmp), ImageView.ScaleType.CENTER_CROP)
                    } else {
                        swapBackdrop(appColors(entry), ImageView.ScaleType.FIT_XY) // offline / no key
                    }
                }
            }
        } else {
            // Every other app: the screensaver's landscape, so the home stays calm and photographic.
            val photo = landscape
            if (photo != null) swapBackdrop(photo, ImageView.ScaleType.CENTER_CROP) else loadLandscape(entry)
        }
    }

    private fun loadYouTube(entry: AppEntry) {
        io.execute {
            if (heroEntry != entry) return@execute
            val videos = try {
                YouTubeFeed(applicationContext).latest()
            } catch (_: Exception) {
                emptyList()
            }
            ui.post {
                if (isDestroyed || heroEntry != entry) return@post
                ytVideos = videos
                if (videos.isEmpty()) {
                    val photo = landscape
                    if (photo != null) swapBackdrop(photo, ImageView.ScaleType.CENTER_CROP) else loadLandscape(entry)
                } else {
                    showYouTube(entry, 0)
                }
            }
        }
    }

    /** Shows video [index] behind the YouTube tile, then moves on to the next one. */
    private fun showYouTube(entry: AppEntry, index: Int) {
        val video = ytVideos.getOrNull(index % ytVideos.size.coerceAtLeast(1)) ?: return
        val cacheDir = cacheDir
        val m = resources.displayMetrics
        io.execute {
            if (heroEntry != entry) return@execute
            val bmp = listOf(video.thumbHd, video.thumbSd).firstNotNullOfOrNull { url ->
                try {
                    val file = File(cacheDir, "yt_" + Integer.toHexString(url.hashCode()) + ".jpg")
                    Net.decode(Net.cached(url, file), m.widthPixels * BACKDROP_RES / 3, m.heightPixels * BACKDROP_RES / 3)
                } catch (_: Exception) {
                    null
                }
            }
            ui.post {
                if (isDestroyed || heroEntry != entry || bmp == null) return@post
                ytShown = video
                findViewById<TextView>(R.id.hero_subtitle).text = getString(R.string.yt_new_from, video.channel, video.title)
                swapBackdrop(BitmapDrawable(resources, bmp), ImageView.ScaleType.CENTER_CROP)
                ytIndex = index + 1
                ui.removeCallbacks(nextYouTube)
                ui.postDelayed(nextYouTube, YT_ROTATE_MS)
            }
        }
    }

    /** The app's own icon colors, blurred (a tiny bitmap stretched). Fallback backdrop. */
    private fun appColors(entry: AppEntry): Drawable? {
        val key = entry.component.flattenToShortString()
        return ambientCache[key] ?: Styles.ambient(entry.icon)?.let { bmp ->
            BitmapDrawable(resources, bmp).apply { isFilterBitmap = true }.also { ambientCache[key] = it }
        }
    }

    /** Downloads (or reuses) one landscape for this visit; shows it if [entry] is still focused. */
    private fun loadLandscape(entry: AppEntry) {
        swapBackdrop(appColors(entry), ImageView.ScaleType.FIT_XY)
        if (landscapeLoading) return
        landscapeLoading = true
        val m = resources.displayMetrics
        io.execute {
            val bmp = try {
                Landscapes(applicationContext).next()?.let { (_, file) -> Net.decode(file, m.widthPixels * BACKDROP_RES / 3, m.heightPixels * BACKDROP_RES / 3) }
            } catch (_: Exception) {
                null
            }
            ui.post {
                landscapeLoading = false
                if (isDestroyed || bmp == null) return@post
                val photo = BitmapDrawable(resources, bmp)
                landscape = photo
                val current = heroEntry
                if (current != null && !Picks.isStreaming(current.component.packageName)) {
                    swapBackdrop(photo, ImageView.ScaleType.CENTER_CROP)
                }
            }
        }
    }

    /** Full-screen artwork for a title (w1280, cached on disk). Blocking. */
    private fun heroImage(pick: Pick): Bitmap? = try {
        val m = resources.displayMetrics
        val url = Picks.imageUrl(pick, "w1280")
        val file = File(cacheDir, "hero_" + Integer.toHexString(url.hashCode()) + ".jpg")
        Net.decode(Net.cached(url, file), m.widthPixels * BACKDROP_RES / 3, m.heightPixels * BACKDROP_RES / 3)
    } catch (_: Exception) {
        null
    }

    private fun onPickFocused(pick: Pick) {
        if (applied?.layout != AppLayout.HERO) return
        pendingPick = pick
        setPicksMode(true)
        ui.removeCallbacks(showPendingHero)
        ui.removeCallbacks(showPendingPick)
        ui.postDelayed(showPendingPick, HERO_DELAY_MS)
    }

    /**
     * Browsing trending titles: hide the app shelf so the featured block has room
     * for the synopsis and where to watch. UP from the titles brings the apps back.
     */
    private fun setPicksMode(on: Boolean) {
        if (on == picksMode) return
        picksMode = on
        // One shelf at a time: apps OR titles, so the backdrop keeps most of the screen.
        val apps = if (on) View.GONE else View.VISIBLE
        val titles = if (on && hasPicks) View.VISIBLE else View.GONE
        findViewById<View>(R.id.row_title).visibility = apps
        appRow.visibility = apps
        findViewById<View>(R.id.picks_title).visibility = titles
        pickRow.visibility = titles
        // Slide the incoming shelf in from the direction we moved.
        val shift = Styles.dp(this, 48).toFloat() * if (on) 1 else -1
        listOf(findViewById<View>(R.id.row_title), appRow, findViewById(R.id.picks_title), pickRow)
            .filter { it.visibility == View.VISIBLE }
            .forEach {
                it.translationY = shift
                it.alpha = 0f
                it.animate().translationY(0f).alpha(1f).setDuration(SHELF_ANIM_MS).start()
            }
        val extra = if (on) View.VISIBLE else View.GONE
        findViewById<View>(R.id.hero_overview).visibility = extra
        findViewById<View>(R.id.hero_where).visibility = extra
        if (!on) {
            findViewById<TextView>(R.id.hero_overview).text = null
            findViewById<TextView>(R.id.hero_where).text = null
        }
    }

    /** Movies/shows: their artwork sharp and full screen behind the title. */
    private fun showPickHero(pick: Pick) {
        if (pick == heroPick) return
        heroPick = pick
        heroEntry = null
        findViewById<TextView>(R.id.hero_title).text = pick.title
        findViewById<TextView>(R.id.hero_subtitle).text = listOfNotNull(
            pick.providerName?.let { getString(R.string.picks_on, it) },
            pick.year.takeIf { it.isNotBlank() },
        ).joinToString("  ·  ")
        findViewById<TextView>(R.id.hero_overview).apply {
            text = pick.overview
            setTextColor(applied?.text ?: 0xFFFFFFFF.toInt())
        }
        // "Press OK to watch on Netflix" pill, only when that app is installed.
        findViewById<TextView>(R.id.hero_where).apply {
            val name = pick.providerName
            visibility = if (picksMode && name != null && pick.providerPackage != null) View.VISIBLE else View.GONE
            text = name?.let { getString(R.string.picks_open_in, it) }
            setTextColor(0xFF111114.toInt())
            background = GradientDrawable().apply {
                cornerRadius = Styles.dp(this@MainActivity, 20).toFloat()
                setColor(0xF2F4F4F6.toInt())
            }
        }
        animateHeroText()

        io.execute {
            if (heroPick != pick) return@execute
            val bmp = heroImage(pick)
            ui.post {
                if (isDestroyed || heroPick != pick || bmp == null) return@post
                swapBackdrop(BitmapDrawable(resources, bmp), ImageView.ScaleType.CENTER_CROP)
            }
        }
    }

    private fun swapBackdrop(image: Drawable?, scale: ImageView.ScaleType) {
        val backdrop = findViewById<ImageView>(R.id.backdrop)
        backdrop.animate().cancel()
        backdrop.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
            backdrop.scaleType = scale
            backdrop.setImageDrawable(image)
            backdrop.animate().alpha(BACKDROP_ALPHA).setDuration(FADE_MS * 2).start()
        }.start()
    }

    private fun animateHeroText() {
        listOf(R.id.hero_title, R.id.hero_subtitle, R.id.hero_overview, R.id.hero_where).forEach { id ->
            findViewById<View>(id).apply {
                alpha = 0f
                translationX = Styles.dp(this@MainActivity, 12).toFloat()
                animate().alpha(1f).translationX(0f).setDuration(FADE_MS * 2).start()
            }
        }
    }

    /** Columns that fit the screen width for the template's tile size. */
    private fun gridColumns(t: Template): Int {
        val metrics = resources.displayMetrics
        val usable = metrics.widthPixels - Styles.dp(this, 96)
        val gap = if (t.tile == TileStyle.CARD) 16 else 20 // the tile layouts' end margins
        val cell = Styles.dp(this, t.tileWidthDp + gap)
        return (usable / cell).coerceAtLeast(1)
    }

    private fun refreshApps() {
        // Classic / Modern / Gamer show square icons, the others TV banners.
        val square = applied?.let { it.tile != TileStyle.BANNER } ?: false
        if (square != appsSquare) appsDirty = true
        if (!appsDirty && apps.isNotEmpty()) {
            // Nothing installed or removed since last time: skip reloading every
            // banner and icon (the slowest part of coming back home).
            onAppsLoaded(apps)
            return
        }
        appsDirty = false
        appsIo.execute {
            val loaded = try {
                AppRepository(applicationContext).loadApps(squareIcons = square)
            } catch (_: RuntimeException) {
                appsDirty = true // package manager hiccup: try again next time
                return@execute
            }
            runOnUiThread {
                appsSquare = square
                onAppsLoaded(loaded)
            }
        }
    }

    private fun onAppsLoaded(apps: List<AppEntry>) {
        if (isDestroyed) return
        this.apps = apps
        val designed = applied?.let { it.tile != TileStyle.BANNER } == true
        adapter.submit(if (designed) favouritesFirst(apps) else apps)
        if (designed && !appRow.hasFocus() && currentFocus == null) focusFirstApp()
        applied?.let { sidePanel.bind(it, apps) }
        applied?.takeIf { it.layout == AppLayout.CUSTOM }?.let { t ->
            customHome.bind(t, apps)
            customHome.focusFirst()
        }
        if (applied?.layout == AppLayout.HERO) {
            loadPicks()
            // Start on the first card so the featured block is never empty.
            if (heroEntry == null) apps.firstOrNull()?.let(::showHero)
            if (!appRow.hasFocus() && !sidePanel.isOpen) {
                focusFirstApp()
            }
        }
    }

    /** HERO: fills the "trending this week" shelf (hidden when there is no TMDB key/data). */
    private fun loadPicks() {
        io.execute {
            val list = try {
                Picks.cached(applicationContext)
            } catch (_: Exception) {
                emptyList()
            }
            runOnUiThread {
                val t = applied
                if (isDestroyed || t?.layout != AppLayout.HERO) return@runOnUiThread
                pickAdapter.submit(list, t)
                hasPicks = list.isNotEmpty()
                // Titles stay hidden while browsing apps; DOWN from the apps reveals them.
                val vis = if (hasPicks && picksMode) View.VISIBLE else View.GONE
                findViewById<TextView>(R.id.picks_title).apply {
                    visibility = vis
                    setTextColor(t.textDim)
                }
                pickRow.visibility = vis
            }
        }
    }

    private fun openPick(pick: Pick) {
        // Games open nothing: the note says where to get them.
        if (pick.image != null) {
            Toast.makeText(this, pick.overview, Toast.LENGTH_LONG).show()
        } else if (!Picks.open(this, pick)) {
            Toast.makeText(this, R.string.error_launch, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openTemplatePicker() {
        startActivity(Intent(this, TemplatePickerActivity::class.java))
    }

    private fun launch(entry: AppEntry) {
        // YouTube tile showing one of your videos: OK plays that video directly.
        val video = ytShown
        if (video != null && heroEntry == entry && entry.component.packageName == YouTubeFeed.PACKAGE &&
            YouTubeFeed.open(this, video)
        ) {
            return
        }
        val intent = Intent(Intent.ACTION_MAIN)
            .setComponent(entry.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.error_launch, Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            Toast.makeText(this, R.string.error_launch, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSearch() {
        val intents = listOf(
            Intent(Intent.ACTION_ASSIST),
            Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH),
        )
        for (intent in intents) {
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
                // Try the next option.
            } catch (_: SecurityException) {
                // Try the next option.
            }
        }
        Toast.makeText(this, R.string.error_search, Toast.LENGTH_SHORT).show()
    }

    companion object {
        /** Boolean extra: open with the landscape intro (set at boot by [HomeService]). */
        const val EXTRA_AMBIENT = "dev.swifthome.launcher.extra.AMBIENT"

        /** Package prefixes shown first by Classic / Modern / Gamer, in this order. */
        private val FAVOURITES = listOf(
            "com.google.android.youtube.tv",
            "com.netflix.",
            "com.disney.disneyplus",
            "com.amazon.amazonvideo",
            "com.wbd.stream",
            "com.hbo.",
            "com.spotify.",
            "tv.twitch.",
            "com.zhiliaoapp.",
            "com.tiktok.",
            "com.android.vending",
        )

        private const val HERO_DELAY_MS = 180L
        private const val FADE_MS = 120L
        private const val BACKDROP_ALPHA = 0.85f

        // Backdrops sit dimmed under a scrim: 2/3 of the screen resolution looks the
        // same and needs ~half the memory (1280x720 RGB_565 = 1.8 MB on a 1080p UI).
        private const val BACKDROP_RES = 2
        private const val PANEL_DIM_MS = 180L
        private const val INTRO_FADE_MS = 450L
        private const val SHELF_ANIM_MS = 220L
        private const val YT_ROTATE_MS = 7_000L
        private const val SCREEN_ON_WINDOW_MS = 15_000L
    }
}
