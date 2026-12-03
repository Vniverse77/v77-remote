package dev.ccpocket.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle

private var appContext: Context? = null

/** Called from MainActivity.onCreate (same seam as initSecureStore/initVoice). */
fun initUrlOpener(context: Context) { appContext = context.applicationContext }

/** Custom Tab via the raw extra (no androidx.browser dependency), falling back to a plain ACTION_VIEW
 *  intent if a device's browser/handler rejects the Custom Tabs bundle. */
actual fun openWebUrl(url: String) {
    val ctx = appContext ?: return
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
    val openedCustomTab = runCatching {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, uri).apply {
                putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) // launched from application context
            },
        )
    }.isSuccess
    if (!openedCustomTab) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
