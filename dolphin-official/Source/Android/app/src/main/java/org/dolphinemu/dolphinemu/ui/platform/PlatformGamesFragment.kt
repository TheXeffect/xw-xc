// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.ui.platform

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout.OnRefreshListener
import coil.request.ImageRequest
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.launch
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.adapters.GameAdapter
import org.dolphinemu.dolphinemu.databinding.FragmentGridBinding
import org.dolphinemu.dolphinemu.features.settings.model.IntSetting
import org.dolphinemu.dolphinemu.layout.AutofitGridLayoutManager
import org.dolphinemu.dolphinemu.model.GameFile
import org.dolphinemu.dolphinemu.services.GameFileCacheManager
import org.dolphinemu.dolphinemu.ui.dualscreen.DualScreenPanel
import org.dolphinemu.dolphinemu.utils.CoilUtils
import org.dolphinemu.dolphinemu.utils.CustomArt
import org.dolphinemu.dolphinemu.utils.UiSounds

class PlatformGamesFragment : Fragment(), PlatformGamesView {
    private var swipeRefresh: SwipeRefreshLayout? = null
    private var onRefreshListener: OnRefreshListener? = null

    private var _binding: FragmentGridBinding? = null
    private val binding: FragmentGridBinding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentGridBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        swipeRefresh = binding.swipeRefresh
        val gameAdapter = GameAdapter()
        gameAdapter.stateRestorationPolicy =
            RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        // X-Wii / X-Cube Stage 3: hero header follows the focused game.
        // Stage 7: grid focus also counts as the user's selection, so a
        // later library refresh doesn't reset the hero away from it.
        // Stage 9.3 (item 6): moving the selection on the top grid
        // plays the move sound too (single-screen use; on the Thor
        // the bottom browser drives the selection and plays it
        // from the panel instead).
        gameAdapter.onGameFocused = { game ->
            UiSounds.playMove()
            selectedGamePath = game.getPath()
            updateHero(game)
        }

        binding.gridGames.apply {
            adapter = gameAdapter
            layoutManager = AutofitGridLayoutManager(
                requireContext(),
                resources.getDimensionPixelSize(R.dimen.card_width)
            )
        }

        // X-Wii / X-Cube Stage 6: dual-screen showcase mode. When a
        // second (presentation) display exists - the AYN Thor's bottom
        // screen - the top screen no longer shows the cover grid at
        // all: the hero becomes a full-screen showcase of the selected
        // game, and games are picked on the bottom screen's cover
        // browser instead. With no second display the grid stays and
        // the library works exactly as before.
        if (DualScreenPanel.hasPresentationDisplay(requireContext())) {
            binding.swipeRefresh.visibility = View.GONE
        }

        // Set theme color to the refresh animation's background
        binding.swipeRefresh.apply {
            setProgressBackgroundColorSchemeColor(
                MaterialColors.getColor(swipeRefresh!!, R.attr.colorPrimary)
            )
            setColorSchemeColors(MaterialColors.getColor(swipeRefresh!!, R.attr.colorOnPrimary))
            setOnRefreshListener(onRefreshListener)
        }

        setInsets()
        setRefreshing(GameFileCacheManager.isLoadingOrRescanning())
        showGames()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    override fun onResume() {
        super.onResume()
        // Stage 9.3 (item 9): returning from Settings re-applies the
        // hero-art mode to the game already on screen, so Show /
        // Hide take effect without moving the selection first.
        val game = lastHeroGame ?: return
        if (_binding != null) {
            updateHero(game)
        }
    }

    // X-Wii / X-Cube Stage 5: the latest game list for this tab, kept so
    // the bottom-screen cover browser (companion) can mirror it.
    private var currentGames: List<GameFile> = emptyList()

    // X-Wii / X-Cube Stage 7 (sync bug): the game the user explicitly
    // picked - on the bottom-screen browser (tap or controller focus)
    // or by focusing the top grid. Before Stage 7, every showGames()
    // reset the hero to the most recently played game, so the top
    // showcase kept snapping away from the game picked on the bottom
    // screen ("wrong game on top"). The default below now re-shows
    // this selection (matched by path = game identity) whenever it is
    // still in the list.
    private var selectedGamePath: String? = null

    // X-Wii / X-Cube Stage 9.3 (item 9): the game most recently put
    // in the hero, kept so onResume can re-apply the hero-art mode
    // (Show / Hide) after a Settings trip without waiting for the
    // selection to move.
    private var lastHeroGame: GameFile? = null

    override fun showGames() {
        if (_binding == null)
            return

        if (binding.gridGames.adapter != null) {
            val platformTab = requireArguments().getSerializable(ARG_PLATFORM_TAB) as PlatformTab
            val games = GameFileCacheManager.getGameFilesForPlatformTab(platformTab)
            currentGames = games
            (binding.gridGames.adapter as GameAdapter?)!!.swapDataSet(games)
            updateHeroDefault(games)
        }
    }

    /** Stage 5: games shown by the bottom-screen cover browser. */
    fun companionGames(): List<GameFile> = currentGames

    /**
     * Stage 9.8 HOTFIX (v26): puts Android view focus on the
     * first cover of the top-screen grid so D-pad navigation
     * works from launch. Only used on single-screen devices -
     * on the Thor the grid is hidden in showcase mode (see
     * onViewCreated) and the companion's launch auto-engage
     * holds controller focus instead. Posted because the grid's
     * first child may not be laid out yet when this is called.
     */
    fun focusFirstGame() {
        val grid = _binding?.gridGames ?: return
        grid.post {
            if (_binding == null) return@post
            val first = grid.layoutManager?.findViewByPosition(0)
            (first ?: grid).requestFocus()
        }
    }

    /** Stage 5: a cover tapped on the bottom screen becomes the hero. */
    fun showGameInHero(game: GameFile) {
        // Stage 7: remember the pick (by identity) so library refreshes
        // keep the hero on it instead of resetting to most-recent.
        selectedGamePath = game.getPath()
        if (_binding != null) {
            updateHero(game)
        }
    }

    /**
     * X-Wii / X-Cube Stage 3: hero header. Defaults to the most recently
     * played game in this tab (falling back to the first game, or to the
     * global launcher background when the library is empty); after that it
     * follows grid focus via GameAdapter.onGameFocused.
     */
    private fun updateHeroDefault(games: List<GameFile>) {
        if (games.isEmpty()) {
            binding.heroHeader.visibility = View.GONE
            return
        }
        binding.heroHeader.visibility = View.VISIBLE
        // Stage 7 (sync bug): an explicit user selection wins over the
        // most-recently-played default. Matched by path so it is the
        // same game identity the bottom browser picked, whatever
        // position it sits at in this list.
        val selected = selectedGamePath?.let { path ->
            games.firstOrNull { it.getPath() == path }
        }
        if (selected != null) {
            updateHero(selected)
            return
        }
        selectedGamePath = null
        viewLifecycleOwner.lifecycleScope.launch {
            var hero = games[0]
            var bestTime = 0L
            for (game in games) {
                val played = game.getTimePlayedMs()
                if (played > bestTime) {
                    bestTime = played
                    hero = game
                }
            }
            // Stage 7: if the user picked a game while this was
            // running, their pick wins - don't stomp the hero.
            if (_binding != null && selectedGamePath == null) {
                updateHero(hero, recentlyPlayed = bestTime > 0)
            }
        }
    }

    private fun updateHero(game: GameFile, recentlyPlayed: Boolean = false) {
        if (_binding == null) return
        lastHeroGame = game
        binding.heroHeader.visibility = View.VISIBLE
        val title = game.getTitle(GameFileCacheManager.getTitleDatabase())
        binding.heroTitle.text = title
        val company = game.getCompany()
        binding.heroSubtitle.text = if (recentlyPlayed) {
            getString(R.string.hero_recently_played) +
                if (company.isNotEmpty()) "  ·  $company" else ""
        } else {
            company
        }

        CoilUtils.loadGameCover(null, binding.heroCover, game)

        // Background: per-game CustomArt background if the user set one,
        // otherwise the game's own cover, blurred (API 31+) and darkened by
        // the scrim in the layout. Last resort: the global launcher
        // background from CustomArt.
        val backgroundData: Any = try {
            CustomArt.findBackground(game) ?: CustomArt.findLauncherBackground() ?: game
        } catch (e: IllegalStateException) {
            game
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            binding.heroBackground.setRenderEffect(
                RenderEffect.createBlurEffect(24f, 24f, Shader.TileMode.CLAMP)
            )
        }
        CoilUtils.imageLoader.enqueue(
            ImageRequest.Builder(requireContext())
                .data(backgroundData)
                .target(binding.heroBackground)
                .build()
        )

        applyHeroArtMode()
    }

    /**
     * X-Wii / X-Cube Stage 9.3 (item 9): the hero-art visibility mode
     * from Settings -> Interface (MAIN_HERO_ART_MODE). The hero cover
     * + hero background fill ~98% of the top screen, so a picked
     * library wallpaper barely showed (Xue's v19 test). Modes:
     * - SHOW: as before (cover + blurred background + scrim).
     * - HIDE: cover, background and scrim go INVISIBLE - the title
     *   stays - and the library wallpaper behind the header shows
     *   fully.
     * Stage 9.4 (item 3): the BLUR mode (value 1) is removed per
     * Xue's v20 test - the picker no longer offers it, and a stored
     * 1 lands in the else branch (SHOW), which also clears any
     * render effect a Stage 9.3 Blur pick left on the cover.
     */
    private fun applyHeroArtMode() {
        if (_binding == null) return
        when (IntSetting.MAIN_HERO_ART_MODE.int) {
            2 -> {
                binding.heroCover.visibility = View.INVISIBLE
                binding.heroBackground.visibility = View.INVISIBLE
                binding.heroScrim.visibility = View.INVISIBLE
            }

            else -> {
                binding.heroCover.visibility = View.VISIBLE
                binding.heroBackground.visibility = View.VISIBLE
                binding.heroScrim.visibility = View.VISIBLE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    binding.heroCover.setRenderEffect(null)
                }
            }
        }
    }

    override fun refetchMetadata() {
        (binding.gridGames.adapter as GameAdapter).refetchMetadata()
    }

    fun setOnRefreshListener(listener: OnRefreshListener?) {
        onRefreshListener = listener
        swipeRefresh?.setOnRefreshListener(listener)
    }

    override fun setRefreshing(refreshing: Boolean) {
        binding.swipeRefresh.isRefreshing = refreshing
    }

    private fun setInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.gridGames) { v: View, windowInsets: WindowInsetsCompat ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            // Stage 5: the spacing_fab term is gone - Stage 4 removed
            // the Add Games FAB, so its 72dp of reserved bottom space was
            // pure dead room pushing the last row of covers up.
            v.setPadding(
                0,
                0,
                0,
                insets.bottom + resources.getDimensionPixelSize(R.dimen.spacing_list)
            )
            windowInsets
        }
    }

    companion object {
        private const val ARG_PLATFORM_TAB = "platform_tab"

        @JvmStatic
        fun newInstance(platformTab: PlatformTab?): PlatformGamesFragment {
            val fragment = PlatformGamesFragment()
            val args = Bundle()
            args.putSerializable(ARG_PLATFORM_TAB, platformTab)
            fragment.arguments = args
            return fragment
        }
    }
}
