// CarLink
package com.andrerinas.openheadunit.aap

/** What the phone says of its music and its assistant, for "Resume music". Heard on the receiver's own threads. */
object PhoneMusic {
    /** The phone's play state, repeated about every second. */
    @Volatile var playing: ((Boolean) -> Unit)? = null
    /** The voice assistant started or stopped listening. */
    @Volatile var voice: ((Boolean) -> Unit)? = null
    /** The session's first picture. */
    @Volatile var firstPicture: (() -> Unit)? = null
}
