package com.carlink.core.settings

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.carlink.core.connection.aa.AaSessionSettings
import com.carlink.core.engine.AndroidAutoSettings
import com.carlink.core.engine.AndroidAutoSettingsProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = android.app.Application::class)
class AiBoxEngineRestoreTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()
    private val mic = "mic-input-source"
    private val size = AaSessionSettings.SIZE_PERCENT_KEY

    @Before fun clear() {
        ctx.getSharedPreferences("carlink_aibox_aa", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun provider() {
        Robolectric.setupContentProvider(AndroidAutoSettingsProvider::class.java, AndroidAutoSettingsProvider.authority(ctx))
    }
    private fun ints(vararg v: Pair<String, Int>) = Bundle().apply { v.forEach { putInt(it.first, it.second) } }
    private fun engine(key: String) = AndroidAutoSettings.readEngine(ctx, listOf(key))!!.getInt(key, -1)
    private fun direct(key: String) = AndroidAutoSettings.read(ctx, listOf(key)).getInt(key, -1)

    private fun boxSession() {
        AndroidAutoSettings.write(ctx, ints(mic to 1, size to 135))
        assertTrue(AiBoxEngineRestore.saveDirect(ctx))
        AndroidAutoSettings.writeEngine(ctx, ints(mic to 3, size to 75))
    }

    @Test fun afterABoxSessionSettingsStillShowDirectsValues() {
        provider(); boxSession()
        assertEquals(3, engine(mic))
        assertEquals(1, direct(mic))
        assertEquals(135, direct(size))
        assertEquals(1, AndroidAutoSettings.read(ctx).getInt(mic, -1))
    }

    @Test fun aChangeAfterABoxSessionIsKeptForDirect() {
        provider(); boxSession()
        AndroidAutoSettings.write(ctx, ints(mic to 2, "fps-limit" to 30))
        assertEquals(3, engine(mic))
        assertEquals(30, engine("fps-limit"))
        assertEquals(2, direct(mic))
        AiBoxEngineRestore.restoreDirect(ctx)
        assertEquals(2, engine(mic))
        assertEquals(135, engine(size))
    }

    @Test fun aSecondBoxSessionDoesNotTakeTheBoxsValuesAsDirects() {
        provider(); boxSession()
        AiBoxEngineRestore.restoreDirect(ctx)
        assertTrue(AiBoxEngineRestore.saveDirect(ctx))
        AndroidAutoSettings.writeEngine(ctx, ints(mic to 4))
        AiBoxEngineRestore.restoreDirect(ctx)
        assertEquals(1, engine(mic))
    }

    @Test fun theBoxIsInUseFromItsSessionUntilTheNext() {
        provider()
        assertFalse(AiBoxEngineRestore.boxInUse(ctx))
        boxSession()
        assertTrue(AiBoxEngineRestore.boxInUse(ctx))
        AiBoxEngineRestore.restoreDirect(ctx)
        assertFalse(AiBoxEngineRestore.boxInUse(ctx))
    }

    /** The engine's process cannot answer. Robolectric starts the manifest's real provider, so this one takes its place. */
    class SilentProvider : ContentProvider() {
        override fun onCreate() = true
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = null
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                           selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }

    @Test fun withoutTheEngineTheBoxDoesNotWrite() {
        Robolectric.setupContentProvider(SilentProvider::class.java, AndroidAutoSettingsProvider.authority(ctx))
        assertFalse(AiBoxEngineRestore.saveDirect(ctx))
        assertFalse(AiBoxEngineRestore.boxInUse(ctx))
    }
}
