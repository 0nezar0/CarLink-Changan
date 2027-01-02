package com.carlink.core.detect

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
// import …REASON_CONNECTED لو مو top-level في نفس الباكج

// نسخة 9: SDK 33 عشان hasPermission() ترجّع false بدون صلاحية، فـ start() ما تنادي getProfileProxy
@Config(sdk = [33], application = Application::class) // a plain Application, like the repo's other Robolectric tests
@RunWith(RobolectricTestRunner::class)
class PhonesRepositoryListenerTest {

    private val app: Application = RuntimeEnvironment.getApplication()
    private val A2DP = BluetoothProfile.A2DP
    private val closed = mutableListOf<BluetoothProfile>()
    private lateinit var repo: PhonesRepository

    /** بروكسي وهمي. المقارنة بالهوية، فكل نداء يرجّع كائن جديد. */
    private fun fakeProxy(): BluetoothProfile = object : BluetoothProfile {
        override fun getConnectedDevices(): List<BluetoothDevice> = emptyList()
        override fun getDevicesMatchingConnectionStates(states: IntArray?): List<BluetoothDevice> = emptyList()
        override fun getConnectionState(device: BluetoothDevice?): Int = BluetoothProfile.STATE_DISCONNECTED
    }

    @Before fun setUp() {
        // نسخة 10: الرفض صريح بدل الاعتماد على افتراضي Robolectric
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        BluetoothProfileSupport.resetForTest()
        BluetoothProfileSupport.computeForTest = { emptyMap() } // بعد reset لأنها تصفّره
        repo = PhonesRepository(app, viaModule = { _, _ -> false }) // نسخة 9: معزول عن بيئة الشاشة
        repo.closeProxy = { _, proxy -> closed += proxy }
    }

    @After fun tearDown() {
        runCatching { repo.stop() }
        BluetoothProfileSupport.resetForTest()
    }

    @Test fun lateCallback_afterStop_isClosedAndIgnored() {
        repo.start()
        val first = repo.listenerForTest!!
        repo.stop()

        val late = fakeProxy()
        first.onServiceConnected(A2DP, late)

        assertTrue("البروكسي المتأخر ما انقفل", closed.any { it === late })
        assertFalse(A2DP in repo.proxiesForTest())
        assertNotEquals(REASON_CONNECTED, BluetoothProfileSupport.verdict(A2DP).reason)
    }

    @Test fun lateCallback_fromOldSession_afterRestart_isClosedAndIgnored() {
        repo.start()
        val first = repo.listenerForTest!!
        repo.stop()
        repo.start()
        assertNotSame("start() ما سوّت listener جديد", first, repo.listenerForTest)

        val late = fakeProxy()
        first.onServiceConnected(A2DP, late)

        assertTrue("البروكسي المتأخر ما انقفل", closed.any { it === late })
        assertFalse(A2DP in repo.proxiesForTest())
        assertNotEquals(REASON_CONNECTED, BluetoothProfileSupport.verdict(A2DP).reason)

        // نسخة 9: onServiceDisconnected من الجلسة القديمة ما يشيل بروكسي الجلسة الحالية
        val current = repo.listenerForTest!!
        val live = fakeProxy()
        current.onServiceConnected(A2DP, live)

        first.onServiceDisconnected(A2DP)

        assertSame(live, repo.proxiesForTest()[A2DP])
        assertFalse("الانقطاع القديم قفل البروكسي الحي", closed.any { it === live }) // نسخة 10
        assertEquals(REASON_CONNECTED, BluetoothProfileSupport.verdict(A2DP).reason)
    }

    @Test fun replacingProxy_closesOld_butNotSameObject() {
        repo.start()
        val l = repo.listenerForTest!!
        val p1 = fakeProxy()
        val p2 = fakeProxy()

        l.onServiceConnected(A2DP, p1)
        l.onServiceConnected(A2DP, p1) // نفس الكائن بعد إعادة الربط: ما ينقفل
        assertTrue("انقفل بروكسي ما لازم ينقفل", closed.isEmpty())

        l.onServiceConnected(A2DP, p2) // كائن جديد: القديم ينقفل
        assertEquals(1, closed.size)
        assertSame(p1, closed[0])
        assertSame(p2, repo.proxiesForTest()[A2DP])
        assertEquals(REASON_CONNECTED, BluetoothProfileSupport.verdict(A2DP).reason)

        repo.stop() // stop تقفل الموجود
        assertTrue(closed.any { it === p2 })
        assertTrue(repo.proxiesForTest().isEmpty())
    }
}
