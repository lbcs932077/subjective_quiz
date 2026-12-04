package com.yiqiu.subjectivequiz.model
import org.junit.Assert.*
import org.junit.Test
class BackExitGuardTest {
    @Test fun firstBackNeverExitsEvenAtTimeZero() { val g=BackExitGuard(); assertFalse(g.onBack(0)); assertTrue(g.onBack(100)) }
    @Test fun backMustRepeatWithinTwoSeconds() { val g=BackExitGuard(); assertFalse(g.onBack(10)); assertFalse(g.onBack(2011)); assertTrue(g.onBack(2200)) }
    @Test fun navigatingOrBackgroundingResetsWindow() { val g=BackExitGuard(); g.onBack(10);g.reset();assertFalse(g.onBack(20)) }
    @Test fun clockGoingBackDoesNotExitAndSuccessConsumesTheWindow() { val g=BackExitGuard();g.onBack(100);assertFalse(g.onBack(50));assertTrue(g.onBack(60));assertFalse(g.onBack(70)) }
}
