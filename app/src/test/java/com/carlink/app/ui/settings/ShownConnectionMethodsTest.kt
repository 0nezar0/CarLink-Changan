package com.carlink.app.ui.settings

import com.carlink.core.settings.ConnectionMethod
import org.junit.Assert.assertEquals
import org.junit.Test

class ShownConnectionMethodsTest {
    private val visibleWhenDirectSupported = listOf(
        ConnectionMethod.AUTOMATIC,
        ConnectionMethod.SAME_WIFI,
        ConnectionMethod.CAR_HOTSPOT,
        ConnectionMethod.WIFI_DIRECT,
    )

    @Test fun allShownWhenSupported() =
        assertEquals(visibleWhenDirectSupported, shownConnectionMethods(true, ConnectionMethod.AUTOMATIC))

    @Test fun directHiddenWhenUnsupported() = assertEquals(
        listOf(ConnectionMethod.AUTOMATIC, ConnectionMethod.SAME_WIFI, ConnectionMethod.CAR_HOTSPOT),
        shownConnectionMethods(false, ConnectionMethod.AUTOMATIC),
    )

    @Test fun directKeptWhenItIsTheCurrentChoice() =
        assertEquals(visibleWhenDirectSupported, shownConnectionMethods(false, ConnectionMethod.WIFI_DIRECT))

    @Test fun directHiddenWhenNoCurrentChoice() = assertEquals(
        listOf(ConnectionMethod.AUTOMATIC, ConnectionMethod.SAME_WIFI, ConnectionMethod.CAR_HOTSPOT),
        shownConnectionMethods(false, null),
    )
}
