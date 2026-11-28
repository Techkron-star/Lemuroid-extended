package com.swordfish.lemuroid.app.shared.coreoptions

import com.swordfish.lemuroid.lib.core.CoreVariable
import com.swordfish.lemuroid.lib.library.ExposedSetting
import com.swordfish.libretrodroid.Variable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreOptionsCompatibilityTest {
    @Test
    fun numericFrameskipUsesAdvertisedValues() {
        val raw = CoreOption(CoreVariable("mgba_frameskip", "0"), "Frameskip", (0..10).map { it.toString() })
        val option = LemuroidCoreOption(ExposedSetting("mgba_frameskip", 0), raw)
        assertEquals((0..10).map { it.toString() }, option.getEntriesValues())
        assertEquals(0, option.getCurrentIndex())
    }

    @Test
    fun mismatchedWhitelistIsEmptyAndCanBeOmitted() {
        val raw = CoreOption(CoreVariable("mgba_frameskip", "0"), "Frameskip", listOf("0", "1"))
        val setting = ExposedSetting("mgba_frameskip", 0, arrayListOf(ExposedSetting.Value("auto", 0)))
        assertTrue(LemuroidCoreOption(setting, raw).getEntriesValues().isEmpty())
    }

    @Test
    fun stalePreferenceFallsBackToFirstValidValue() {
        val raw = CoreOption(CoreVariable("mgba_gbax_cpu", "16"), "Compute", listOf("1", "2", "4", "8"))
        val option = LemuroidCoreOption(ExposedSetting("mgba_gbax_cpu", 0), raw)
        assertEquals("1", option.getEntriesValues()[option.getCurrentIndex()])
    }

    @Test
    fun malformedAndDuplicateDescriptionsAreSafe() {
        val malformed = Variable("example", "0", "No values")
        assertTrue(CoreOption.fromLibretroDroidVariable(malformed).optionValues.isEmpty())
        val duplicate = Variable("example", "0", "Options; 1 | 2 | | 2 ")
        assertEquals(listOf("1", "2"), CoreOption.fromLibretroDroidVariable(duplicate).optionValues)
    }
}
