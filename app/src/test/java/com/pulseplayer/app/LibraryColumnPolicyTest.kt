package com.pulseplayer.app

import org.junit.Assert.*
import org.junit.Test

class LibraryColumnPolicyTest {
    @Test fun automaticModeUsesActualAvailableWidth() {
        assertEquals(1, LibraryColumnPolicy.columns(LibraryColumnPolicy.Mode.AUTO, 390, false, true))
        assertEquals(2, LibraryColumnPolicy.columns(LibraryColumnPolicy.Mode.AUTO, 520, true, true))
        assertEquals(1, LibraryColumnPolicy.columns(LibraryColumnPolicy.Mode.AUTO, 300, true, true))
    }
    @Test fun manualChoiceRespectsMinimumWidthAndRadio() {
        assertEquals(2, LibraryColumnPolicy.columns(LibraryColumnPolicy.Mode.DUAL, 390, false, true))
        assertEquals(1, LibraryColumnPolicy.columns(LibraryColumnPolicy.Mode.DUAL, 280, true, true))
        assertEquals(1, LibraryColumnPolicy.columns(LibraryColumnPolicy.Mode.DUAL, 520, true, false))
        assertEquals(1, LibraryColumnPolicy.columns(LibraryColumnPolicy.Mode.SINGLE, 520, true, true))
    }
    @Test fun savedModeIsRobust() {
        assertEquals(LibraryColumnPolicy.Mode.AUTO, LibraryColumnPolicy.mode(null))
        assertEquals(LibraryColumnPolicy.Mode.AUTO, LibraryColumnPolicy.mode("unknown"))
        assertEquals(LibraryColumnPolicy.Mode.DUAL, LibraryColumnPolicy.mode("DUAL"))
    }
}
