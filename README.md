# WaGifProfile
## fork idêntico ao original mas compilado

An LSPosed module (libxposed API 102) that shows a GIF of your choice as **your own profile photo** in WhatsApp and WhatsApp Business, **on your phone only**. Nothing is uploaded. Other people keep seeing your normal photo.

> Português: um módulo LSPosed que mostra um GIF à sua escolha como **sua própria foto de perfil** no WhatsApp e no WhatsApp Business, **só no seu celular**. Nada é enviado, e os outros continuam vendo sua foto normal.

## Where the GIF shows

- Settings header and your Profile screen
- The chat with yourself ("Personal notes"): its header, its row in the chat list, your contact info and the quick contact card

## How it works

WhatsApp hands your photo to its screens as plain bitmaps through several loaders, and a bitmap cannot animate. The module therefore swaps the picture where it is put on screen. Every `ImageView.setImageBitmap` ends in `ImageView.setImageDrawable`; there, a view that shows your own photo gets an `AnimatedImageDrawable` of the GIF, clipped to a circle. The view is recognised by its resource name (`profile_info_photo`, `photo_btn`, `conversation_contact_photo`, …).

The chat with yourself is recognised from WhatsApp's own ids (`registration_jid` and `self_lid` in its preferences), compared with the user named in the screen's intent. Only two framework members are hooked: `ImageView.setImageDrawable` and `TextView.setText`. No WhatsApp code is hooked, so new WhatsApp versions usually keep working without changes.

The app writes the picked GIF to LSPosed as a module remote file, and the switch as remote preferences. The module reads both inside WhatsApp.

## Use

1. Install the APK and enable **WaGifProfile** in LSPosed, with WhatsApp and/or WhatsApp Business in its scope.
2. Open the app, tap **Pick a GIF** and leave the switch on.
3. Reopen WhatsApp.

Requires Android 9+ and an LSPosed build that supports the libxposed API 102 (for example LSPosed IT / Vector).

## Build

```
./gradlew :app:assembleRelease
```

## License

GPL-3.0. See `LICENSE`.

2 (coloquei chave errada)
