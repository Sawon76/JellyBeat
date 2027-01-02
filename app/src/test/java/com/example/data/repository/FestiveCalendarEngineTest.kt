package com.example.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FestiveCalendarEngineTest {

    @Test
    fun detectsPohelaBoishakh() {
        val event = FestiveCalendarEngine.getActiveFestival(LocalDate.of(2027, 4, 14))
        assertNotNull(event)
        assertEquals("pohela_boishakh", event!!.id)
        assertTrue(event.queries.isNotEmpty())
    }

    @Test
    fun detectsDurgaPujaDuringWindowAndLeadUp() {
        // 2027 Shashthi = Oct 6, Dashami = Oct 10 (lead-up starts Oct 3)
        val leadUp = FestiveCalendarEngine.getActiveFestival(LocalDate.of(2027, 10, 4))
        val ashtami = FestiveCalendarEngine.getActiveFestival(LocalDate.of(2027, 10, 8))
        assertEquals("durga_puja", leadUp?.id)
        assertEquals("durga_puja", ashtami?.id)
    }

    @Test
    fun detectsDiwaliAndHoli() {
        assertEquals("diwali_kali_puja", FestiveCalendarEngine.getActiveFestival(LocalDate.of(2027, 10, 29))?.id)
        assertEquals("holi_dol", FestiveCalendarEngine.getActiveFestival(LocalDate.of(2027, 3, 22))?.id)
    }

    @Test
    fun detectsEidAndRamadan() {
        // 2027 Eid-ul-Fitr = Mar 9
        assertEquals("eid_ul_fitr", FestiveCalendarEngine.getActiveFestival(LocalDate.of(2027, 3, 9))?.id)
        assertEquals("ramadan", FestiveCalendarEngine.getActiveFestival(LocalDate.of(2027, 2, 25))?.id)
        // 2027 Eid-ul-Adha = May 16
        assertEquals("eid_ul_adha", FestiveCalendarEngine.getActiveFestival(LocalDate.of(2027, 5, 16))?.id)
    }

    @Test
    fun detectsChristmasAndNewYear() {
        assertEquals("christmas", FestiveCalendarEngine.getActiveFestival(LocalDate.of(2027, 12, 25))?.id)
        assertEquals("new_year", FestiveCalendarEngine.getActiveFestival(LocalDate.of(2027, 1, 1))?.id)
    }

    @Test
    fun returnsNullOnRegularNonFestivalDay() {
        assertNull(FestiveCalendarEngine.getActiveFestival(LocalDate.of(2027, 7, 15)))
    }
}
