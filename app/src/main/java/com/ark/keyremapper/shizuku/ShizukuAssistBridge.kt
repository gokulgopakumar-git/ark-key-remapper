package com.ark.keyremapper.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import com.ark.keyremapper.BuildConfig
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

/**
 * Optional Shizuku integration allowing non-rooted Android 14+ devices to dispatch
 * KEYCODE_ASSIST (219) so the system opens the active Digital Assistant floating overlay.
 * Gracefully degrades to false when Shizuku is not installed, stopped, or unauthorized.
 */
object ShizukuAssistBridge {

    private const val TAG = "ShizukuAssistBridge"
    private const val SHIZUKU_MANAGER_PKG = "moe.shizuku.privileged.api"
    const val REQUEST_CODE_SHIZUKU = 4102

    private val lock = Any()
    private val assistExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ark-shizuku-assist").apply { isDaemon = true }
    }

    @Volatile
    private var shellService: IArkShellService? = null

    @Volatile
    private var bindingInProgress = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            synchronized(lock) {
                shellService = if (service != null && service.pingBinder()) {
                    IArkShellService.Stub.asInterface(service)
                } else {
                    null
                }
                bindingInProgress = false
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            synchronized(lock) {
                shellService = null
                bindingInProgress = false
            }
        }
    }

    fun isShizukuInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(
                SHIZUKU_MANAGER_PKG,
                PackageManager.PackageInfoFlags.of(0L)
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun isShizukuRunning(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (_: Exception) {
            false
        }
    }

    fun hasPermission(): Boolean {
        return try {
            isShizukuRunning() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }

    fun requestPermission(requestCode: Int = REQUEST_CODE_SHIZUKU) {
        try {
            if (isShizukuRunning() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(requestCode)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to request Shizuku permission", e)
        }
    }

    fun ensureBound(context: Context) {
        if (!hasPermission()) return
        synchronized(lock) {
            val current = shellService
            if (current != null && current.asBinder().pingBinder()) return
            if (bindingInProgress) return
            bindingInProgress = true
        }
        try {
            Shizuku.bindUserService(buildArgs(context), serviceConnection)
        } catch (e: Exception) {
            synchronized(lock) { bindingInProgress = false }
            Log.w(TAG, "Failed to bind ArkShizukuUserService", e)
        }
    }

    fun unbind(context: Context) {
        synchronized(lock) {
            bindingInProgress = false
            shellService = null
        }
        try {
            if (isShizukuRunning()) {
                Shizuku.unbindUserService(buildArgs(context), serviceConnection, true)
            }
        } catch (_: Exception) {
            // Safe ignore during teardown
        }
    }

    /**
     * Dispatches KEYCODE_ASSIST (219) asynchronously via the bound Shizuku UserService.
     * Returns true if Shizuku is ready and the assist key dispatch was accepted,
     * false if unavailable (caller should fall back to standard Android intents).
     */
    fun triggerAssistOverlay(context: Context, onFallback: (() -> Unit)? = null): Boolean {
        if (!hasPermission()) return false

        val service = synchronized(lock) {
            shellService?.takeIf { it.asBinder().pingBinder() }
        }
        if (service == null) {
            ensureBound(context)
            return false
        }

        assistExecutor.execute {
            val ok = try {
                service.triggerAssistKey()
            } catch (e: Exception) {
                Log.w(TAG, "Shizuku assist dispatch failed", e)
                synchronized(lock) { shellService = null }
                false
            }
            if (!ok) {
                onFallback?.invoke()
            }
        }
        return true
    }

    private fun buildArgs(context: Context): Shizuku.UserServiceArgs {
        return Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ArkShizukuUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku_assist")
            .tag("ArkShizukuUserService")
            .version(BuildConfig.VERSION_CODE)
            .debuggable(BuildConfig.DEBUG)
    }
}
