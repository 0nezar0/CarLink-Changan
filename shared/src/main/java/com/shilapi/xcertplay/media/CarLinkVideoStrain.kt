package com.shilapi.xcertplay.media

/** CarLink: hears that the CarPlay video decoder fell behind (Lite mode's Automatic). */
object CarLinkVideoStrain {
    @Volatile var listener: (() -> Unit)? = null
}
