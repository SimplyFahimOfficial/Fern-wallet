package com.fernwallet.base

import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes
import com.fernwallet.base.resource.ResourceProvider
import com.fernwallet.base.threading.DispatchersProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** A message for the user; [isError] is for a failure that must not vanish by itself. */
data class ToastRequest(val message: String, val isError: Boolean)

/**
 * Tells the user something from anywhere in the app. While the app's notice host is on screen (it collects
 * [requests]) the message appears there, where it can be styled, kept and read by a screen reader. Without it
 * (the lock screen, the app in the background) it is a system toast, so nothing is lost.
 */
@Singleton
class Toaster @Inject constructor(
    @ApplicationContext
    private val context: Context,
    private val resourceProvider: ResourceProvider,
    private val dispatchers: DispatchersProvider,
) {
    private val _requests = MutableSharedFlow<ToastRequest>(extraBufferCapacity = BufferedRequests)
    val requests: SharedFlow<ToastRequest> = _requests.asSharedFlow()

    suspend fun show(@StringRes messageId: Int, duration: Int = Toast.LENGTH_LONG) {
        show(resourceProvider.getString(messageId), duration)
    }

    suspend fun show(message: String, duration: Int = Toast.LENGTH_LONG) {
        send(ToastRequest(message, isError = false), duration)
    }

    /** Something failed (a save, a delete, an export): stays on screen until dismissed. */
    suspend fun error(@StringRes messageId: Int) {
        error(resourceProvider.getString(messageId))
    }

    suspend fun error(@StringRes messageId: Int, vararg args: Any) {
        error(resourceProvider.getString(messageId, *args))
    }

    suspend fun error(message: String) {
        send(ToastRequest(message, isError = true), Toast.LENGTH_LONG)
    }

    private suspend fun send(request: ToastRequest, duration: Int) {
        if (_requests.subscriptionCount.value > 0 && _requests.tryEmit(request)) return
        withContext(dispatchers.main) {
            Toast.makeText(context, request.message, duration).show()
        }
    }

    private companion object {
        const val BufferedRequests = 8
    }
}