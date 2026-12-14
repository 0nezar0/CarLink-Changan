package com.carlink.app.ui.home

import com.carlink.core.settings.ConnectionMethod
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home's Network cell names the driver's choice; only Automatic names the path it resolved to. */
class NetworkCellTest {
    @Test fun automaticNamesThePathItResolvedTo() {
        assertTrue(networkCellShowsPath(ConnectionMethod.AUTOMATIC))
        // The network preview is not there yet: nothing was chosen, so it reads as Automatic.
        assertTrue(networkCellShowsPath(null))
    }

    @Test fun aChosenMethodIsNamedAsChosen() {
        ConnectionMethod.entries.filter { it != ConnectionMethod.AUTOMATIC }.forEach {
            assertFalse("$it", networkCellShowsPath(it))
        }
    }
}
