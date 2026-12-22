package com.fernwallet.ui.logo

import android.content.Context
import coil.Coil
import coil.ImageLoader
import okhttp3.Call
import okhttp3.Request
import java.io.IOException

/**
 * Fern's one image loader. INTERNET is granted for the one-time logo import only, and Coil would otherwise fetch any
 * http(s) address it is handed. This loader's HTTP client refuses every call, so account images load from files
 * and nothing else, whatever a future change passes to `AsyncImage`.
 */
object OfflineImages {
    /** Makes the loader the app-wide default; call once, before the first image is shown. */
    fun install(context: Context) {
        Coil.setImageLoader(ImageLoader.Builder(context).callFactory(RefusedCalls).build())
    }

    /** Every attempt to open a connection ends here. */
    internal object RefusedCalls : Call.Factory {
        var attempts: Int = 0
            private set

        override fun newCall(request: Request): Call {
            attempts++
            throw IOException("Fern's image loader never uses the network")
        }
    }
}
