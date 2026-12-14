package com.missionremind.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PasteLocationTest {
    private fun near(p: Pair<Double, Double>?, la: Double, lo: Double) {
        requireNotNull(p); assertEquals(la, p.first, 1e-4); assertEquals(lo, p.second, 1e-4)
    }
    @Test fun decimalComma() = near(PasteLocation.coords("16.525944, 80.779222"), 16.525944, 80.779222)
    @Test fun decimalSpace() = near(PasteLocation.coords("16.5259 80.7792"), 16.5259, 80.7792)
    @Test fun brackets() = near(PasteLocation.coords("(17.385, 78.4867)"), 17.385, 78.4867)
    @Test fun negative() = near(PasteLocation.coords("-33.8688, 151.2093"), -33.8688, 151.2093)
    @Test fun dms() = near(PasteLocation.coords("16°31'33.4\"N 80°46'45.2\"E"), 16.525944, 80.779222)
    @Test fun dmsWest() = near(PasteLocation.coords("40°41'21.4\"N 74°02'40.2\"W"), 40.689278, -74.0445)
    @Test fun outOfRange() = assertNull(PasteLocation.coords("95.1, 80.2"))
    @Test fun address() = assertNull(PasteLocation.coords("Benz Circle, Vijayawada"))
}
