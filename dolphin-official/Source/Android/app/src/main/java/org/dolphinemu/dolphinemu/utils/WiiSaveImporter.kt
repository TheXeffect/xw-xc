// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.app.Activity
import android.content.DialogInterface
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.dolphinemu.dolphinemu.R
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference

/**
 * X-Wii / X-Cube Stage 9.1: the one Wii-save import implementation.
 *
 * Through Stage 9 this lived in MainPresenter and ran when the
 * library's (later the companion's) "Import Wii Save" entry was
 * picked. Stage 9.1 moved the entry into Settings (Xue's standing
 * rule: features removed from the bottom companion move to
 * Settings), and Settings is a different activity with its own
 * presenters - so the implementation moved here verbatim, and both
 * MainPresenter (the library menu path) and the Settings entry run
 * exactly this code: progress dialog, overwrite prompt, native
 * import, result message.
 */
object WiiSaveImporter {
    fun importWiiSave(activity: Activity, path: String?) {
        ThreadUtil.runOnThreadAndShowResult(
            activity, R.string.import_in_progress, 0, {
                val canOverwrite = BooleanSupplier {
                    val latch = CountDownLatch(1)
                    val decision = AtomicReference<Boolean>()
                    activity.runOnUiThread {
                        MaterialAlertDialogBuilder(activity).setMessage(R.string.wii_save_exists)
                            .setCancelable(false)
                            .setPositiveButton(R.string.yes) { _: DialogInterface?, _: Int ->
                                decision.set(true)
                                latch.countDown()
                            }.setNegativeButton(R.string.no) { _: DialogInterface?, _: Int ->
                                decision.set(false)
                                latch.countDown()
                            }.show()
                    }
                    try {
                        latch.await()
                    } catch (e: InterruptedException) {
                        throw RuntimeException(e)
                    }
                    decision.get() ?: false
                }

                val message: Int = when (WiiUtils.importWiiSave(path!!, canOverwrite)) {
                    WiiUtils.RESULT_SUCCESS -> R.string.wii_save_import_success
                    WiiUtils.RESULT_CORRUPTED_SOURCE -> R.string.wii_save_import_corruped_source
                    WiiUtils.RESULT_TITLE_MISSING -> R.string.wii_save_import_title_missing
                    WiiUtils.RESULT_CANCELLED -> return@runOnThreadAndShowResult null
                    else -> R.string.wii_save_import_error
                }
                activity.resources.getString(message)
            })
    }
}
