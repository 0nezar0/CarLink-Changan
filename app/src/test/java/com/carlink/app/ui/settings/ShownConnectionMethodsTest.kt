package com.carlink.app.ui.settings

import com.carlink.core.settings.ConnectionMethod
import org.junit.Assert.assertEquals
import org.junit.Test

class ShownConnectionMethodsTest {
    @Test fun allShownWhenSupported() =
        assertEquals(ConnectionMethod.entries, shownConnectionMethods(true, ConnectionMethod.AUTOMATIC))

    @Test fun directHiddenWhenUnsupported() = assertEquals(
        listOf(ConnectionMethod.AUTOMATIC, ConnectionMethod.SAME_WIFI, ConnectionMethod.CAR_HOTSPOT),
        shownConnectionMethods(false, ConnectionMethod.AUTOMATIC),
    )

    @Test fun directKeptWhenItIsTheCurrentChoice() =
        assertEquals(ConnectionMethod.entries, shownConnectionMethods(false, ConnectionMethod.WIFI_DIRECT))

    @Test fun directHiddenWhenNoCurrentChoice() = assertEquals(
        listOf(ConnectionMethod.AUTOMATIC, ConnectionMethod.SAME_WIFI, ConnectionMethod.CAR_HOTSPOT),
        shownConnectionMethods(false, null),
    )
}
