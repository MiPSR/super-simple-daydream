package org.supersimpledaydream.app.runtime

import android.app.Service
import android.content.Intent
import android.os.IBinder

/**
 * Metadata-only service that lets the OpenXR loader discover this app as an
 * OpenXR runtime. The actual runtime is libopenxr_monado.so.
 */
class RuntimeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}
