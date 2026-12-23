package uz.lokmago.restaurant

import org.junit.Assert.*
import org.junit.Test
import uz.lokmago.restaurant.domain.AppUpdateRules

class AppUpdateRulesTest {
    private fun show(installed: Long, latest: Long, mandatory: Boolean = false, url: Boolean = true, dismissed: Long = 0) =
        AppUpdateRules.shouldShow(installed, latest, mandatory, url, dismissed)

    @Test fun `no announcement or an old one shows nothing`() {
        assertFalse(show(100, 0)); assertFalse(show(100, 100)); assertFalse(show(100, 99))
    }
    @Test fun `newer build shows the dialog`() = assertTrue(show(100, 101))
    @Test fun `later hides that version only`() {
        assertFalse(show(100, 101, dismissed = 101))
        assertTrue(show(100, 102, dismissed = 101))
    }
    @Test fun `mandatory ignores later`() = assertTrue(show(100, 101, mandatory = true, dismissed = 101))
    @Test fun `no link means nothing to open - no dialog`() = assertFalse(show(100, 101, url = false))
}
