package app.trick0xc.wagifprofile

/**
 * What the app and the module share through LSPosed: one remote preferences group and one remote file.
 *
 * The app writes the picked GIF as a remote file named [FILE_PREFIX]`<hash>.gif` and its name under [KEY_FILE];
 * [KEY_ON] switches it on or off. The module reads both inside WhatsApp, live.
 */
object Settings {
    const val GROUP = "settings"
    const val KEY_ON = "on"
    const val KEY_FILE = "file"
    const val FILE_PREFIX = "gif_profile_"
}
