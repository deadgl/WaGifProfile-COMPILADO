package app.trick0xc.wagifprofile

import android.app.Activity
import android.content.Intent
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * The one screen: whether LSPosed answers, the GIF picked (playing), a button to pick another, and the switch.
 * The pick is copied to this app's files for the preview and written to LSPosed as a remote file the module reads.
 */
class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var preview: ImageView
    private lateinit var toggle: Switch
    private var service: XposedService? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val size = (200 * resources.displayMetrics.density).toInt()
        status = TextView(this)
        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            setBackgroundResource(R.drawable.circle)
        }
        val pick = Button(this).apply {
            text = getString(R.string.pick)
            setOnClickListener {
                startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/gif"),
                    PICK,
                )
            }
        }
        toggle = Switch(this).apply {
            text = getString(R.string.on)
            setOnCheckedChangeListener { _, on -> save { putBoolean(Settings.KEY_ON, on) } }
        }
        val hint = TextView(this).apply { text = getString(R.string.hint) }
        setContentView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(pad, pad, pad, pad)
                addView(TextView(context).apply { text = getString(R.string.app_name); textSize = 22f }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                addView(status, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = pad / 2 })
                addView(preview, LinearLayout.LayoutParams(size, size).apply { topMargin = pad })
                addView(pick, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = pad })
                addView(toggle, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = pad / 2 })
                addView(hint, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = pad })
            },
        )
        showPreview()
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(bound: XposedService) = runOnUiThread {
                service = bound
                refresh()
            }

            override fun onServiceDied(dead: XposedService) = runOnUiThread {
                service = null
                refresh()
            }
        })
        refresh()
    }

    private fun refresh() {
        val bound = service
        status.text = getString(if (bound != null) R.string.status_on else R.string.status_off)
        toggle.isEnabled = bound != null
        val on = bound?.let { runCatching { it.getRemotePreferences(Settings.GROUP).getBoolean(Settings.KEY_ON, false) }.getOrNull() } ?: false
        toggle.setOnCheckedChangeListener(null)
        toggle.isChecked = on
        toggle.setOnCheckedChangeListener { _, checked -> save { putBoolean(Settings.KEY_ON, checked) } }
    }

    @Deprecated("Activity result of the system picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != PICK || resultCode != RESULT_OK || uri == null) return
        Thread { take(uri) }.start()
    }

    /** Copies the GIF in, writes it to LSPosed and switches it on. */
    private fun take(uri: Uri) {
        val bound = service ?: return toast(R.string.status_off)
        val result = runCatching {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("unreadable")
            val head = String(bytes.copyOf(6), Charsets.US_ASCII)
            require(head == "GIF87a" || head == "GIF89a") { "not a GIF" }
            val name = Settings.FILE_PREFIX + MessageDigest.getInstance("SHA-256").digest(bytes).take(12).joinToString("") { "%02x".format(it) } + ".gif"
            bound.openRemoteFile(name).use { remote ->
                FileOutputStream(remote.fileDescriptor).use { out ->
                    out.write(bytes)
                    out.channel.truncate(out.channel.position())
                }
            }
            runCatching {
                bound.listRemoteFiles().filter { it.startsWith(Settings.FILE_PREFIX) && it != name }.forEach { bound.deleteRemoteFile(it) }
            }
            previewFile().writeBytes(bytes)
            bound.getRemotePreferences(Settings.GROUP).edit().putString(Settings.KEY_FILE, name).putBoolean(Settings.KEY_ON, true).apply()
        }
        runOnUiThread {
            if (result.isSuccess) {
                showPreview()
                refresh()
                toast(R.string.saved)
            } else {
                toast(R.string.not_gif)
            }
        }
    }

    private fun save(edit: android.content.SharedPreferences.Editor.() -> Unit) {
        val bound = service ?: return
        runCatching { bound.getRemotePreferences(Settings.GROUP).edit().apply(edit).apply() }
    }

    private fun previewFile() = File(filesDir, "preview.gif")

    private fun showPreview() {
        val file = previewFile()
        if (!file.isFile) return
        val gif = runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) }.getOrNull() ?: return
        preview.setImageDrawable(gif)
        (gif as? AnimatedImageDrawable)?.start()
    }

    private fun toast(text: Int) = runOnUiThread { Toast.makeText(this, text, Toast.LENGTH_SHORT).show() }

    private companion object {
        const val PICK = 1
    }
}
