package uz.lokmago.restaurant.update

import org.junit.Assert.*
import org.junit.Test

class SideloadUpdateTest {
    private val base = "https://apilokma.poppolizol.uz/"
    private val path = "/api/app/lgo-business.apk"

    @Test fun playInstall_neverOffersApk() {
        assertNull(SideloadUpdate.offer("com.android.vending", 1, 5, "1.0.4", path, base))
    }

    @Test fun botInstall_newerVersion_offersHttpsUrl() {
        val o = SideloadUpdate.offer("org.telegram.messenger", 1, 2, "1.0.1", path, base, "Signal tezroq")
        assertNotNull(o)
        assertEquals("https://apilokma.poppolizol.uz/api/app/lgo-business.apk", o!!.url)
        assertEquals("1.0.1", o.versionName)
        assertEquals(2, o.versionCode)
    }

    @Test fun unknownInstaller_treatedAsSideload() {
        assertNotNull(SideloadUpdate.offer(null, 1, 2, "1.0.1", path, base))
    }

    @Test fun sameOrOlderVersion_noOffer() {
        assertNull(SideloadUpdate.offer(null, 2, 2, "1.0.1", path, base))
        assertNull(SideloadUpdate.offer(null, 3, 2, "1.0.1", path, base))
    }

    @Test fun emptyOrInsecureUrl_noOffer() {
        assertNull(SideloadUpdate.offer(null, 1, 2, "1.0.1", "", base))
        assertNull(SideloadUpdate.offer(null, 1, 2, "1.0.1", path, "http://apilokma.poppolizol.uz/"))
        assertNull(SideloadUpdate.offer(null, 1, 2, "1.0.1", "http://evil.example/x.apk", base))
    }
}
