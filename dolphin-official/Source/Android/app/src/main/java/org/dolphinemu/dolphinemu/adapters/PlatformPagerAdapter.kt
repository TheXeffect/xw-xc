// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.adapters

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentPagerAdapter
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout.OnRefreshListener
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.ui.platform.AppVariant
import org.dolphinemu.dolphinemu.ui.platform.PlatformGamesFragment
import org.dolphinemu.dolphinemu.ui.platform.PlatformTab

class PlatformPagerAdapter(
    fm: FragmentManager,
    private val onRefreshListener: OnRefreshListener
) : FragmentPagerAdapter(fm, BEHAVIOR_RESUME_ONLY_CURRENT_FRAGMENT) {
    // X-Wii / X-Cube fork: only this app's platform tabs exist.
    // Stage 9 (item 1): the pager uses getPagerPlatformTabs() - X-Wii
    // has ONE page now (the blank WiiWare "folder" page is removed).
    private val tabs: List<PlatformTab> = AppVariant.getPagerPlatformTabs()

    override fun getItem(position: Int): Fragment {
        val fragment = PlatformGamesFragment.newInstance(tabs[position])
        fragment.setOnRefreshListener(onRefreshListener)
        return fragment
    }

    override fun getCount(): Int = tabs.size

    // Keep fragment tags stable (MainActivity looks fragments up by
    // PlatformTab.toInt()), even though tab positions differ per flavor.
    override fun getItemId(position: Int): Long = tabs[position].toInt().toLong()

    fun getTabIcon(position: Int): Int = TAB_ICONS.getValue(tabs[position])

    companion object {
        @JvmField
        val TAB_ICONS = mapOf(
            PlatformTab.GAMECUBE to R.drawable.ic_gamecube,
            PlatformTab.WII to R.drawable.ic_wii,
            PlatformTab.WIIWARE to R.drawable.ic_folder
        )
    }
}
