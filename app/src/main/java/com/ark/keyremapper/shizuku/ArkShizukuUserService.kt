package com.ark.keyremapper.shizuku

import android.util.Log
import androidx.annotation.Keep
import kotlin.system.exitProcess

/**
 * Privileged Shizuku UserService running in shell/root context when authorized by the user.
 * Strictly permits invoking KeyEvent.KEYCODE_ASSIST (219) with zero dynamic arguments.
 */
@Keep
class ArkShizukuUserService : IArkShellService.Stub() {

    override fun triggerAssistKey(): Boolean {
        return try {
            val process = ProcessBuilder("/system/bin/input", "keyevent", ASSIST_KEYCODE_ARG)
                .redirectErrorStream(true)
                .start()
            process.waitFor() == 0
        } catch (e: Exception) {
            Log.w(TAG, "Failed to inject KEYCODE_ASSIST via Shizuku UserService", e)
            false
        }
    }

    override fun destroy() {
        exitProcess(0)
    }

    companion object {
        private const val TAG = "ArkShizukuUserService"
        private const val ASSIST_KEYCODE_ARG = "219"
    }
}
