package com.swordfish.lemuroid.app.mobile.feature.game.cheats

import com.swordfish.lemuroid.app.mobile.feature.main.backups.GbaPortableBackup
import org.junit.Assert.*
import org.junit.Test

class GbaCheatCatalogTest {
    @Test fun normalizesCodeBreakerAndActionReplay() {
        assertEquals("82000568+423F", GbaCheatCatalog.normalize("82000568 423f"))
        assertEquals("D8BAE4D9+4864DCE5", GbaCheatCatalog.normalize("D8BAE4D94864DCE5"))
        assertNull(GbaCheatCatalog.normalize("invalid"))
        assertNull(GbaCheatCatalog.normalize("82000568"))
    }
    @Test fun exactIdentityRequired() {
        val id = GbaPortableBackup.Identity("unused", "1f1c08fb", "f3ae088181bf583e55daf962a92bb46f4f1d07b7", 16777216)
        val dat = """rom ( name "Pokemon - Emerald Version (USA, Europe).gba" size 16777216 crc 1F1C08FB md5 605B89B67018ABCEA91E693A4DD25BE3 sha1 F3AE088181BF583E55DAF962A92BB46F4F1D07B7 )"""
        assertEquals("Pokemon - Emerald Version (USA, Europe)", GbaCheatCatalog.findExactTitle(dat, id))
        assertNull(GbaCheatCatalog.findExactTitle(dat, id.copy(crc32 = "00000000")))
    }
    @Test fun importedCodesAreNeverEnabled() {
        val entries = GbaCheatCatalog.parseCht("cheat0_desc = \"Test\"\ncheat0_code = \"82000568+423F\"\ncheat0_enable = true")
        assertEquals(1, entries.size)
        assertFalse(entries.single().active)
    }
}
