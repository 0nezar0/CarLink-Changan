package com.shilapi.xcertplay.media

/** CarLink: the iPhone's play state at each change it reports, for "Resume music"; null when the session ended. */
object CarLinkPhoneMusic {
    @Volatile var listener: ((Boolean?) -> Unit)? = null
}
