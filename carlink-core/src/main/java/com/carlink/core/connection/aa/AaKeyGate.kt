package com.carlink.core.connection.aa

/**
 * Wheel keys reach the Android Auto engine only from the process that owns the session: with two
 * main processes each listening to the wheel, a press must still go to the phone once. The owner's
 * token is kept in memory ([ownerToken], read from the shared owner record when the engine starts
 * and when another process announces a change), so a press never waits on the record's file lock.
 *
 * A press is one command: its key-down and key-up go out together after one decision, so a change
 * of owner between them can never leave a key held on the phone.
 */
internal class AaKeyGate(
    /** The owner token from the shared record, read again only when a press carries another one. */
    private val reload: () -> String?,
) {
    @Volatile var ownerToken: String? = null

    fun load() {
        ownerToken = runCatching { reload() }.getOrNull()
    }

    /**
     * Sends [send] down then up when [sentBy] may press: no token (another CarLink sender, such as the
     * projection's own keys) or the owner's. Returns why the press was refused, or null when sent.
     */
    fun press(sentBy: String?, send: (down: Boolean) -> Unit): String? {
        if (sentBy != null && ownerToken != null && sentBy != ownerToken) {
            // The record may have changed before this process was told: look once before refusing.
            load()
            if (ownerToken != null && sentBy != ownerToken) return "sent by a process that does not own the session"
        }
        send(true)
        send(false)
        return null
    }

    companion object {
        /** The ":aa" process's gate, filled by AaEngineHooks. */
        @Volatile var shared: AaKeyGate? = null
    }
}
