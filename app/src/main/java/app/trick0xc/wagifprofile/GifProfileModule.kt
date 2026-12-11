package app.trick0xc.wagifprofile

import android.graphics.drawable.Drawable
import android.util.Log
import android.widget.ImageView
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

/**
 * The module's entry inside WhatsApp and WhatsApp Business (libxposed API 102).
 *
 * Two framework members are hooked, nothing of WhatsApp's own code, so no WhatsApp version needs its own mapping:
 * `ImageView.setImageDrawable` (every `setImageBitmap` ends there), where an own-photo view gets the GIF, and
 * `TextView.setText`, which learns the chat list row of the chat with yourself. See [GifSwap].
 */
class GifProfileModule : XposedModule() {

    private var processName: String? = null
    private val handles = mutableListOf<XposedInterface.HookHandle>()

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        processName = param.processName
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        if (!param.isFirstPackage) return
        // Only the app's main process draws its screens
        if (processName != param.packageName) return
        install()
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean = true

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        // The default unhooks every hook of the previous generation
        super.onHotReloaded(param)
        processName = param.processName
        install()
    }

    private fun install() {
        if (handles.isNotEmpty()) return
        val swap = GifSwap(this)
        val setImageDrawable = ImageView::class.java.getDeclaredMethod("setImageDrawable", Drawable::class.java)
        val setText = TextView::class.java.getDeclaredMethod("setText", CharSequence::class.java, TextView.BufferType::class.java)
        runCatching {
            handles += hook(setImageDrawable).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(swap)
            handles += hook(setText).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(swap.rowTitles)
            log(Log.INFO, TAG, "GIF profile hooks in")
        }.onFailure { log(Log.WARN, TAG, "Hooks failed: $it") }
    }

    companion object {
        const val TAG = "WaGifProfile"
    }
}
