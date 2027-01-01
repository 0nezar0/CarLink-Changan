package com.carlink.legacy.autokit

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.*
import android.os.Build
import android.view.Surface
import androidx.core.content.ContextCompat
import com.carlink.legacy.autokit.LegacyBoxLog as EventLog

interface BoxVideoSink {
    fun format(width: Int, height: Int, codecType: AutoKitVideoCodec)
    fun resetPicture()
    fun decode(buf: ByteArray, off: Int, len: Int)
    fun hookKeyframeRequests(request: (String) -> Unit)
    fun unhookKeyframeRequests()
    fun stop(reason: String)
}
interface BoxAudioSink {
    fun open()
    fun configure(channel: Int, format: CarPlayBoxAudioFormat.Format)
    /** Bytes the speaker took; negative when nothing was played (CarLink 10177: counted in the call report). */
    fun write(channel: Int, buf: ByteArray, off: Int, len: Int): Int
    fun close()
}
interface BoxMic {
    fun start(onData: (ByteArray, Int) -> Unit)
    fun stop()
}

/** Uses a separate Android codec; doesn't publish or alter DiAuto/DiPlay decoder state. */
class AutoKitVideo(
    private var surface: Surface?,
    /** CarLink 10186: true for CarPlay, whose frames wait for a full frame after a start or a drop. */
    private val holdUntilFullFrame: () -> Boolean = { false },
    private val onPicture: () -> Unit,
) : BoxVideoSink {
    companion object {
        /** CarLink 10176: 10 x 5 ms = 50 ms, longer than one frame at 30 fps (33 ms), before a frame is dropped. */
        const val INPUT_WAIT_TRIES = 10
        const val INPUT_WAIT_US = 5_000L
    }
    /**
     * CarLink 10166: the session runs on while the AutoKit screen is hidden. Without a surface the frames
     * are dropped (audio, touch and the link continue); a new surface gets a fresh decoder and a keyframe.
     */
    @Synchronized fun detachSurface() { release(); surface = null }
    /** True when the picture moved to [target] (false when it already draws there). */
    @Synchronized fun attachSurface(target: Surface?): Boolean {
        if (target == null) { detachSurface(); return false }
        if (ended || surface === target) return false
        release(); surface = target; first = true; lastAsk = 0L
        warmUp() // CarLink 10190
        ask("screen shown")
        return true
    }
    private var streamCodec = AutoKitVideoCodec.AVC
    private var width = 0
    private var height = 0
    @Synchronized override fun format(width: Int, height: Int, codecType: AutoKitVideoCodec) {
        if (ended || (this.width == width && this.height == height && streamCodec == codecType)) return
        release()
        this.width = width; this.height = height; streamCodec = codecType; first = true
        EventLog.add("AutoKit", "decoder configured for source ${width}x$height codec=$streamCodec")
        warmUp() // CarLink 10190
    }

    /**
     * CarLink 10190: the decoder as the direct CarPlay engine sets it up (DiPlay AndroidMediaSink.buildFormat,
     * proven in the car): an input size from the picture and real-time priority. Started as soon as the
     * picture's size and a surface are known, not on the first frame: started then, the car's decoder was
     * still busy and the first frame was dropped at every connection (car logs, `input busy, dropped 1`).
     */
    private fun openCodec(target: Surface): MediaCodec =
        MediaCodec.createDecoderByType(streamCodec.mime).also {
            EventLog.add("AutoKit", "decoder name=" + it.name) // CarLink 10196: the log's box summary names it, as for the direct engines
            try {
                val format = MediaFormat.createVideoFormat(streamCodec.mime, width, height).apply {
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, inputSize(width, height))
                    setInteger(MediaFormat.KEY_PRIORITY, 0)
                }
                it.configure(format, target, null, 0)
                it.start()
                codec = it
            } catch (e: Exception) { runCatching { it.release() }; throw e }
        }

    private fun warmUp() {
        val target = surface
        if (ended || codec != null || target == null || !target.isValid || width <= 0 || height <= 0) return
        runCatching { openCodec(target) }.onFailure { EventLog.add("AutoKit", "decoder not started early: " + it.javaClass.simpleName) }
    }

    /** DiPlay's videoInputSize: half a 4:2:0 picture, 256 KB to 8 MB. */
    private fun inputSize(width: Int, height: Int): Int {
        val w = (width + 15) / 16 * 16L
        val h = (height + 15) / 16 * 16L
        return (w * h * 3 / 2 / 2).coerceIn(256L * 1024, 8L * 1024 * 1024).toInt()
    }
    private var codec: MediaCodec? = null
    private var ended = false
    private var keyframe: ((String) -> Unit)? = null
    private var lastAsk = 0L
    private var first = true
    private val info = MediaCodec.BufferInfo()
    override fun hookKeyframeRequests(request: (String) -> Unit) { keyframe = request }
    override fun unhookKeyframeRequests() { keyframe = null }
    @Synchronized override fun resetPicture() { if (!ended) { release(); first = true } }
    @Synchronized override fun decode(buf: ByteArray, off: Int, len: Int) {
        val surface = surface
        if (ended) return
        // CarLink 10203: the 5 s picture count (AutoKitVideoMeter), written while frames come.
        meter.take(android.os.SystemClock.elapsedRealtime())?.let { EventLog.add("AutoKit", it) }
        meter.received()
        if (surface == null || !surface.isValid || width <= 0 || height <= 0) { meter.hidden(); return }
        // CarLink 10186: for CarPlay, no change-only frames into a fresh decoder or after a dropped one:
        // they draw green and broken blocks. The picture waits (keyframe asked) until a full frame.
        if (waitFullFrame && holdUntilFullFrame()) {
            if (AutoKitKeyframeGate.startsPicture(buf, off, len, streamCodec)) {
                if (held > 0) EventLog.add("AutoKit", "picture resumed on a full frame after $held held")
                held = 0
                waitFullFrame = false
            } else if (!AutoKitKeyframeGate.carriesSetup(buf, off, len, streamCodec)) {
                held++; meter.held(); ask("waiting for a full frame, held $held"); return
            } // CarLink 10190: the setup alone goes to the decoder, and the wait goes on
        } else waitFullFrame = false
        try {
            val c = codec ?: openCodec(surface)
            refreshOnFullFrame(c, buf, off, len) // CarLink 10190
            // CarLink 10176: wait up to INPUT_WAIT_TRIES x 5 ms for an input buffer, draining the output between
            // tries, before dropping the frame. A dropped frame breaks the ones after it until the next keyframe:
            // the owner saw the map pixelate for a moment after each connection (car log 2026-12-21: two
            // `keyframe requested (input busy)` right after every connection, more during the drive).
            var index = -1
            for (attempt in 0 until INPUT_WAIT_TRIES) {
                drain(c)
                index = c.dequeueInputBuffer(INPUT_WAIT_US)
                if (index >= 0) break
            }
            if (index < 0) { dropped++; meter.dropped(); waitFullFrame = true; ask("input busy, dropped $dropped"); return }
            @Suppress("DEPRECATION")
            val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) c.getInputBuffer(index) else c.inputBuffers[index]
            if (b == null || len > b.capacity()) {
                c.queueInputBuffer(index, 0, 0, 0, 0); meter.dropped(); waitFullFrame = true; ask("input too large"); return // CarLink 10190: a frame left out, as a drop
            }
            b.clear(); b.put(buf, off, len)
            c.queueInputBuffer(index, 0, len, System.nanoTime() / 1000, 0)
            drain(c)
        } catch (e: Exception) {
            EventLog.add("AutoKit", "decoder error: "+e.javaClass.simpleName)
            release(); ask("decoder error")
        }
    }
    private fun drain(c: MediaCodec) {
        repeat(8) {
            val n = c.dequeueOutputBuffer(info, 0)
            if (n >= 0) {
                c.releaseOutputBuffer(n, true)
                meter.shown() // CarLink 10203
                if (first) { first = false; EventLog.add("AutoKit", "first video frame rendered"); onPicture() }
            } else if (n != MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) return
        }
    }
    /**
     * CarLink 10190: the car's H.264 decoder (Allwinner T7) breaks the iPhone's picture now and then, through the
     * box and in direct CarPlay alike, and only HEVC (which the box does not offer) avoids it (owner, in the car);
     * the broken blocks stay until that part of the screen is redrawn. The box's documentation: reset the decoder
     * rather than wait for it to heal. At each full frame of a running CarPlay picture (one comes every 5 s, as asked)
     * the decoder is flushed just before it: what it holds is dropped, the screen keeps the last picture (no
     * blank, no flash: flush keeps the decoder and its surface) and the full frame draws a clean one. At most once a
     * second, so the setup and the full frame that follows it are one reset.
     */
    private fun refreshOnFullFrame(c: MediaCodec, buf: ByteArray, off: Int, len: Int) {
        if (first || !holdUntilFullFrame()) return
        if (!AutoKitKeyframeGate.startsPicture(buf, off, len, streamCodec) &&
            !AutoKitKeyframeGate.carriesSetup(buf, off, len, streamCodec)) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastRefresh < 1000) return
        lastRefresh = now
        c.flush()
        if (refreshes++ == 0) EventLog.add("AutoKit", "decoder refreshed at a full frame (then at each, not logged)")
    }
    private var lastRefresh = 0L
    private var refreshes = 0
    private var dropped = 0
    private var held = 0
    private val meter = AutoKitVideoMeter() // CarLink 10203
    private var waitFullFrame = true
    private fun ask(reason: String) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastAsk > 1000) { lastAsk = now; keyframe?.invoke(reason) }
    }
    private fun release() {
        codec?.let { runCatching { it.stop() }; runCatching { it.release() } }; codec = null
        waitFullFrame = true // CarLink 10186
    }
    @Synchronized override fun stop(reason: String) { ended = true; release() }
}

class AutoKitAudio(context: Context) : BoxAudioSink {
    private val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val listener = AudioManager.OnAudioFocusChangeListener { }
    private val tracks = mutableMapOf<Int, AudioTrack>()
    private var ended = false
    override fun open() { runCatching { manager?.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) } }
    @Synchronized override fun configure(channel: Int, format: CarPlayBoxAudioFormat.Format) {
        if (ended) return
        tracks.remove(channel)?.let { runCatching { it.release() } }
        val mask = if (format.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val minimum = AudioTrack.getMinBufferSize(format.sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT)
        if (minimum <= 0) return
        runCatching {
            val a = AudioTrack(AudioManager.STREAM_MUSIC, format.sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT,
                minimum * 2, AudioTrack.MODE_STREAM)
            try { a.play(); tracks[channel] = a } catch (e: Exception) { a.release(); throw e }
        }.onFailure { EventLog.add("AutoKit", "audio setup failed: "+it.javaClass.simpleName) }
    }
    @Synchronized override fun write(channel: Int, buf: ByteArray, off: Int, len: Int): Int {
        if (ended) return -1
        val track = tracks[channel] ?: return -1
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                track.write(buf, off, len, AudioTrack.WRITE_NON_BLOCKING)
            } else {
                track.write(buf, off, len)
            }
        }.getOrDefault(-1)
    }
    @Synchronized override fun close() {
        ended = true
        tracks.values.forEach { runCatching { it.release() } }; tracks.clear()
        runCatching { manager?.abandonAudioFocus(listener) }
    }
}

class AutoKitMic(private val context: Context) : BoxMic {
    @Volatile private var record: AudioRecord? = null
    @Synchronized override fun start(onData: (ByteArray, Int) -> Unit) {
        if (record != null || ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            EventLog.add("AutoKit", "microphone unavailable or permission missing"); return
        }
        runCatching {
            val n = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (n <= 0) return
            val a = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(n * 2, 3200))
            try { a.startRecording() } catch (e: Exception) { a.release(); throw e }
            record = a
            Thread({
                val b = ByteArray(640)
                try { while (record === a) { val count = a.read(b, 0, b.size); if (count <= 0) break; onData(b, count) } }
                catch (_: Exception) {} finally { synchronized(this) { if (record === a) stop() } }
            }, "autokit-mic").apply { isDaemon = true; start() }
        }.onFailure { EventLog.add("AutoKit", "microphone setup failed: "+it.javaClass.simpleName) }
    }
    @Synchronized override fun stop() {
        val a = record ?: return
        record = null
        runCatching { a.stop() }; runCatching { a.release() }
    }
}
