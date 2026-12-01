package org.teslasoft.assistant.ui.chat.parallel

import org.junit.Assert.assertEquals
import org.junit.Test

class ParallelCarouselGeometryTest {
    @Test fun clearsThePortraitOrNameWithoutChangingTheirPositions() {
        assertEquals(112, ParallelCarouselGeometry.clearance(40, 70, 144, 8))
        assertEquals(38, ParallelCarouselGeometry.clearance(40, 70, 40, 8))
        assertEquals(8, ParallelCarouselGeometry.clearance(70, 70, 40, 8))
        assertEquals(0, ParallelCarouselGeometry.clearance(160, 70, 144, 8))
    }
}
