package cc.jagger.lotgd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmReserveTest {
    @Test fun healCostMatchesObservedLevel13Range() {
        // a full heal at level 13 (135 max HP) cost roughly 215-290 gold
        assertTrue(healCost(13, 75) in 215..290)
        assertEquals(0, healCost(1, 100)) // ln(1) = 0
    }

    @Test fun reserveGrowsWithLevelAndNeedsStats() {
        assertEquals(healCost(13, 102), healReserve(13, 135))
        assertTrue(healReserve(5, 60)!! < healReserve(10, 100)!!)
        assertNull(healReserve(null, 135))
    }
}
