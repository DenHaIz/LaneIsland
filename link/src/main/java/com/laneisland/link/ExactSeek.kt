package com.laneisland.link

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors

/**
 * Точная перемотка через media3-сессию плеера. Старый `transportControls.seekTo` плееры на media3
 * (SkLane) от посторонних игнорируют, а к их `MediaSessionService` можно подключиться как
 * полноценный пульт — если плеер пустит, `seekTo` попадает ровно в позицию одним прыжком.
 * Не пустил или сервиса нет — [seekTo] вернёт false, и останется перемотка клавишами.
 */
class ExactSeek(private val context: Context, private val looper: Looper) {

    private var pkg: String? = null
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    /**
     * Подключиться к плееру [packageName] (или отключиться, если `null`). Повторный вызов с тем же
     * пакетом ничего не делает, пока связь жива или устанавливается: плеер перезапустился — переподключаемся.
     */
    fun attach(packageName: String?) {
        val alive = controller?.isConnected == true || future?.isDone == false
        if (packageName == pkg && (packageName == null || alive)) return
        release()
        pkg = packageName
        packageName ?: return
        val service = context.packageManager
            .queryIntentServices(Intent(SERVICE_ACTION).setPackage(packageName), 0)
            .firstOrNull()?.serviceInfo ?: return
        val token = SessionToken(context, ComponentName(service.packageName, service.name))
        val f = MediaController.Builder(context, token).setApplicationLooper(looper).buildAsync()
        future = f
        f.addListener({
            if (future !== f) return@addListener
            controller = runCatching { f.get() }
                .onFailure { Log.i(TAG, "media3 session of $packageName refused: ${it.message}") }
                .getOrNull()
                ?.also { Log.i(TAG, "media3 session of $packageName: exact seek ${it.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)}") }
        }, MoreExecutors.directExecutor())
    }

    /** `false` — точная перемотка недоступна. */
    fun seekTo(positionMs: Long): Boolean {
        val c = controller ?: return false
        if (!c.isConnected) {
            // Плеер перезапускался — к следующей перемотке связь уже будет.
            attach(pkg)
            return false
        }
        if (!c.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) return false
        c.seekTo(positionMs)
        return true
    }

    fun release() {
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
        pkg = null
    }

    private companion object {
        const val SERVICE_ACTION = "androidx.media3.session.MediaSessionService"
        const val TAG = "ExactSeek"
    }
}
