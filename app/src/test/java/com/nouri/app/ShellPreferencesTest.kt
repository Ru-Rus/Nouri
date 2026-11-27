package com.nouri.app

import org.junit.Assert.*
import org.junit.Test

class ShellPreferencesTest {

    @Test
    fun encodesDecodesAndSwapsCustomizableTabsWithoutDuplicates() {
        val defaults = ShellPreferences.decodeCustomTabs(null)
        assertEquals(NouriDestination.defaultCustomSlots, defaults)

        val swapped = ShellPreferences.replaceSlot(defaults, 0, NouriDestination.PLACES)
        assertEquals(listOf(NouriDestination.PLACES, defaults[1], defaults[2]), swapped)

        // Assigning an already-present destination swaps positions rather than duplicating
        val swappedExisting = ShellPreferences.replaceSlot(swapped, 0, defaults[2])
        assertEquals(listOf(defaults[2], defaults[1], NouriDestination.PLACES), swappedExisting)

        val encoded = ShellPreferences.encodeDestinations(swappedExisting)
        assertEquals(swappedExisting, ShellPreferences.decodeCustomTabs(encoded))
    }

    @Test
    fun reordersKitchenRailTicketsAndPreservesMissingDefaults() {
        val initial = ShellPreferences.decodeRailOrder("places,search")
        assertEquals(NouriDestination.PLACES, initial[0])
        assertEquals(NouriDestination.SEARCH, initial[1])
        assertEquals(NouriDestination.defaultRailOrder.size, initial.size)

        val moved = ShellPreferences.moveTicket(initial, fromIndex = 0, delta = 1)
        assertEquals(NouriDestination.SEARCH, moved[0])
        assertEquals(NouriDestination.PLACES, moved[1])
    }
}
