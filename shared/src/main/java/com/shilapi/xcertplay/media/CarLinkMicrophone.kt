package com.shilapi.xcertplay.media

/** CarLink: scales the 16-bit microphone PCM sent to the iPhone, in place; null leaves it as recorded. */
object CarLinkMicrophone {
    @Volatile var pcm: ((ByteArray, Int, Int) -> Unit)? = null
}
