package com.nouri.app

import org.junit.Assert.*
import org.junit.Test

class LandingAnimationSpecsTest {

    @Test
    fun exposesAllSevenConcreteAnimationsPlusSurpriseMe() {
        assertEquals(7, LandingAnimationSpecs.concreteAnimations.size)
        assertEquals(8, LandingAnimationSpecs.options.size)
        assertTrue(LandingAnimation.SURPRISE_ME !in LandingAnimationSpecs.concreteAnimations)
    }

    @Test
    fun resolvesSurpriseMeAndFallsBackOnUnknownId() {
        val resolved = LandingAnimationSpecs.resolveEffectiveAnimation(LandingAnimation.SURPRISE_ME, randomIndex = 5)
        assertEquals(LandingAnimation.PANCAKE_FLIP, resolved)

        assertEquals(
            LandingAnimation.LAZY_SUSAN,
            LandingAnimationSpecs.resolveEffectiveAnimation(LandingAnimation.LAZY_SUSAN)
        )
        assertEquals(
            LandingAnimation.CLASSIC_SNAP,
            LandingAnimationSpecs.resolveEffectiveAnimation("NON_EXISTENT")
        )
    }
}
