package app.trick0xc.wagifprofile

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.ImageDecoder
import android.graphics.Outline
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.io.File
import java.io.FileInputStream
import java.util.WeakHashMap

/**
 * Your own profile photo shown as the GIF you picked, on this phone only: nothing WhatsApp keeps or sends changes.
 *
 * WhatsApp's own photo reaches its screens through several loaders as plain Bitmaps, and a Bitmap cannot move, so the
 * GIF goes in where the photo is put on screen. Every `ImageView.setImageBitmap` ends in `setImageDrawable`, and there
 * an own-photo view, known by its resource name, gets an animated drawable of the GIF, clipped round:
 *
 * - Settings header (`me_tab_profile_info_photo`, `profile_info_photo`) and the Profile screen (`photo_btn`);
 * - the chat with yourself: its header (`conversation_contact_photo`), your contact info (`wds_profile_picture`) and
 *   the quick card (`picture`), when the screen's intent names one of your own ids;
 * - its chat list row (`contact_photo`), found by the title that chat shows, learnt through [rowTitles].
 */
class GifSwap(private val xposed: XposedInterface) : XposedInterface.Hooker {

    private val prefs: SharedPreferences? by lazy {
        runCatching { xposed.getRemotePreferences(Settings.GROUP) }
            .onFailure { xposed.log(Log.WARN, GifProfileModule.TAG, "No settings: $it") }
            .getOrNull()
    }

    @Volatile private var ids: Ids? = null
    @Volatile private var ready: Pair<String, File>? = null
    @Volatile private var copying: String? = null

    override fun intercept(chain: XposedInterface.Chain): Any? {
        val view = chain.thisObject as? ImageView ?: return chain.proceed()
        val given = chain.getArg(0) as Drawable?
        if (given is GifDrawable) return chain.proceed()
        val id = view.id
        if (id == View.NO_ID) return chain.proceed()
        val settings = prefs ?: return chain.proceed()
        if (!settings.getBoolean(Settings.KEY_ON, false)) return chain.proceed()
        val name = settings.getString(Settings.KEY_FILE, null) ?: return chain.proceed()
        if (!isOwnPhoto(view, id)) return chain.proceed()
        val file = fileOf(view.context, name) ?: return chain.proceed()
        val gif = runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) }
            .getOrNull() as? AnimatedImageDrawable ?: return chain.proceed()
        round(view)
        val result = chain.proceed(arrayOf<Any?>(GifDrawable(gif)))
        gif.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        gif.start()
        return result
    }

    private fun isOwnPhoto(view: ImageView, id: Int): Boolean {
        val known = idsOf(view)
        return when (id) {
            in known.always -> true
            known.profile -> activityOf(view.context)?.javaClass?.name?.endsWith(PROFILE_SCREEN) == true
            known.chatHeader -> activityOf(view.context)?.let { it.javaClass.name.endsWith(CHAT_SCREEN) && isOwnChat(it) } == true
            known.rowPhoto -> synchronized(ownRows) { ownRows[view] } == true
            known.infoPhoto -> activityOf(view.context)?.let { it.javaClass.name.endsWith(INFO_SCREEN) && isOwnChat(it) } == true
            known.quickPhoto -> activityOf(view.context)?.let { it.javaClass.name.endsWith(QUICK_SCREEN) && isOwnChat(it) } == true
            else -> false
        }
    }

    /**
     * A title being written: in the chat with yourself, its title is the one the chat list shows for it, so it is
     * kept; in the chat list, a row with that title has its photo marked as yours. Every text passes as it came.
     */
    val rowTitles = object : XposedInterface.Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            val result = chain.proceed()
            val view = chain.thisObject as? TextView ?: return result
            if (view.id == View.NO_ID) return result
            val known = idsOf(view)
            val title = (chain.getArg(0) as CharSequence?)?.toString().orEmpty()
            when (view.id) {
                known.chatTitle -> activityOf(view.context)?.let { chat ->
                    if (title.isNotBlank() && chat.javaClass.name.endsWith(CHAT_SCREEN) && isOwnChat(chat)) learnTitle(chat, title)
                }
                known.rowTitle -> markRow(view, title)
            }
            return result
        }
    }

    /** [name]'s copy in the app's files, or null while it is being copied (the photo shows until it is drawn again). */
    private fun fileOf(context: Context, name: String): File? {
        ready?.let { (held, file) -> if (held == name && file.length() > 0) return file }
        val dir = File(context.applicationInfo.dataDir, "no_backup/wagifprofile")
        val file = File(dir, name)
        if (file.length() > 0) {
            ready = name to file
            return file
        }
        if (copying != name) {
            copying = name
            Thread({
                runCatching {
                    dir.mkdirs()
                    dir.listFiles().orEmpty().filter { it.name.startsWith(Settings.FILE_PREFIX) && it.name != name }.forEach { it.delete() }
                    val part = File(dir, "$name.part")
                    xposed.openRemoteFile(name).use { remote ->
                        FileInputStream(remote.fileDescriptor).use { input -> part.outputStream().use { input.copyTo(it) } }
                    }
                    check(part.length() > 0 && part.renameTo(file)) { "empty or not moved" }
                    ready = name to file
                }.onFailure { xposed.log(Log.WARN, GifProfileModule.TAG, "The GIF did not come over: $it") }
                copying = null
            }, "wagifprofile-copy").start()
        }
        return null
    }

    private fun idsOf(view: View): Ids = ids ?: view.resources.let { res ->
        val pkg = view.context.packageName
        fun id(name: String) = res.getIdentifier(name, "id", pkg)
        Ids(
            always = setOf(id("me_tab_profile_info_photo"), id("profile_info_photo")).filter { it != 0 }.toSet(),
            profile = id("photo_btn"),
            chatHeader = id("conversation_contact_photo"),
            chatTitle = id("conversation_contact_name"),
            rowTitle = id("conversations_row_contact_name"),
            rowPhoto = id("contact_photo"),
            infoPhoto = id("wds_profile_picture"),
            quickPhoto = id("picture"),
        )
    }.also { ids = it }

    // The chat list's photo views that show your own chat right now (rows are reused for other chats)
    private val ownRows = WeakHashMap<View, Boolean>()

    @Volatile private var ownTitle: String? = null
    @Volatile private var titleRead = false

    private fun learnTitle(context: Context, title: String) {
        if (title == ownTitle) return
        ownTitle = title
        runCatching { titleFile(context).apply { parentFile?.mkdirs() }.writeText(title) }
    }

    private fun titleOf(context: Context): String? {
        if (!titleRead) {
            titleRead = true
            if (ownTitle == null) ownTitle = runCatching { titleFile(context).readText().takeIf { it.isNotBlank() } }.getOrNull()
        }
        return ownTitle
    }

    private fun titleFile(context: Context) = File(context.applicationInfo.dataDir, "no_backup/wagifprofile/own_title.txt")

    private fun markRow(title: TextView, text: String) {
        val photoId = idsOf(title).rowPhoto
        if (photoId == 0) return
        var parent = title.parent as? ViewGroup
        var photo: View? = null
        while (parent != null && photo == null) {
            photo = parent.findViewById(photoId)
            parent = parent.parent as? ViewGroup
        }
        val image = photo as? ImageView ?: return
        val own = titleOf(title.context)?.let { it == text } == true
        val was = synchronized(ownRows) { ownRows.put(image, own) } == true
        if (own && !was) image.setImageDrawable(image.drawable)
    }

    // Whether each chat screen is the chat with yourself, asked once per screen
    private val ownChats = WeakHashMap<Activity, Boolean>()

    /**
     * Whether [chat] is the chat with yourself: one of its intent's extras names a user (`<user>@s.whatsapp.net`,
     * `<user>@lid`) that is one of yours, as WhatsApp keeps them in its preferences (`registration_jid`, `self_lid`).
     */
    private fun isOwnChat(chat: Activity): Boolean = synchronized(ownChats) {
        ownChats.getOrPut(chat) {
            val own = ownUsers(chat)
            val extras = chat.intent?.extras ?: return@getOrPut false
            own.isNotEmpty() && extras.keySet().any { key ->
                @Suppress("DEPRECATION")
                val value = runCatching { extras.get(key) }.getOrNull()?.toString() ?: return@any false
                value.contains('@') && userOf(value) in own
            }
        }
    }

    @Volatile private var own: Set<String>? = null

    private fun ownUsers(context: Context): Set<String> = own ?: runCatching {
        val prefs = context.getSharedPreferences("${context.packageName}_preferences_light", Context.MODE_PRIVATE)
        listOfNotNull(prefs.getString("registration_jid", null), prefs.getString("self_lid", null))
            .map(::userOf).filter { it.isNotEmpty() }.toSet()
    }.getOrDefault(emptySet()).also { if (it.isNotEmpty()) own = it }

    private fun userOf(id: String): String = id.substringBefore('@').substringBefore(':').filter { it.isDigit() }

    private class Ids(
        val always: Set<Int>,
        val profile: Int,
        val chatHeader: Int,
        val chatTitle: Int,
        val rowTitle: Int,
        val rowPhoto: Int,
        val infoPhoto: Int,
        val quickPhoto: Int,
    )

    /** The GIF as the module hands it over, so a second pass through the hook knows it for its own. */
    private class GifDrawable(gif: AnimatedImageDrawable) : DrawableWrapper(gif)

    // The photo view keeps a padding inside its bounds: the GIF fills the padded box, and the circle is that box's
    private fun round(view: ImageView) {
        view.scaleType = ImageView.ScaleType.CENTER_CROP
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setOval(
                view.paddingLeft, view.paddingTop, view.width - view.paddingRight, view.height - view.paddingBottom,
            )
        }
        view.clipToOutline = true
    }

    private fun activityOf(context: Context): Activity? {
        var at: Context? = context
        while (at != null) {
            if (at is Activity) return at
            at = (at as? ContextWrapper)?.baseContext
        }
        return null
    }

    private companion object {
        const val PROFILE_SCREEN = ".ProfileInfoActivity"
        const val CHAT_SCREEN = ".Conversation"
        const val INFO_SCREEN = ".ContactInfoActivity"
        const val QUICK_SCREEN = ".QuickContactActivity"
    }
}
