package com.example.data.repository

import android.icu.util.IslamicCalendar
import java.time.LocalDate
import java.time.Month
import java.util.Date

/**
 * Represents a calendar-driven festival or cultural observance with curated search queries
 * for JellyBeat's free music discovery pipeline.
 */
data class FestiveEvent(
    val id: String,
    val title: String,
    val subtitle: String,
    val badgeText: String,
    val priority: Int,
    val queries: List<Pair<String, String?>>
)

private data class DateWindow(
    val start: LocalDate,
    val end: LocalDate
) {
    operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)
}

/**
 * 100% free, offline-capable festival & cultural calendar engine tailored for Bangladesh,
 * India, and global celebrations.
 *
 * - Solar / Gregorian & Bangla calendar festivals work automatically for any year.
 * - Lunar / lunisolar festivals (Durga Puja, Saraswati Puja, Holi/Dol, Diwali/Kali Puja,
 *   Janmashtami, Maha Shivaratri, Eid-ul-Fitr, Eid-ul-Adha, Ramadan, Buddha Purnima) use
 *   an accurate multi-year date table (2025–2032) plus Android's built-in [IslamicCalendar]
 *   as an automatic fallback for Hijri dates beyond 2032.
 */
object FestiveCalendarEngine {

    /**
     * Returns the highest-priority active festival for [date] (defaults to today), or `null`
     * on regular non-festival days so the Home feed stays clean.
     */
    fun getActiveFestival(date: LocalDate = LocalDate.now(), daySeed: Int = date.dayOfYear): FestiveEvent? {
        val candidates = buildList {
            checkFixedSolarFestivals(date)?.let(::add)
            checkHinduFestivals(date)?.let(::add)
            checkIslamicFestivals(date)?.let(::add)
            checkBuddhistFestivals(date)?.let(::add)
        }
        val winner = candidates.maxByOrNull { it.priority } ?: return null
        return winner.copy(queries = rotateList(winner.queries, daySeed))
    }

    // -------------------------------------------------------------------------
    // 1. Fixed Solar / Bangla / National / Global Festivals (all years)
    // -------------------------------------------------------------------------

    private fun checkFixedSolarFestivals(date: LocalDate): FestiveEvent? {
        val y = date.year
        return when {
            // Pohela Boishakh — Bangla New Year (Apr 14, active Apr 11..16)
            date in DateWindow(LocalDate.of(y, Month.APRIL, 11), LocalDate.of(y, Month.APRIL, 16)) ->
                FestiveEvent(
                    id = "pohela_boishakh",
                    title = "Subho Noboborsho · Pohela Boishakh",
                    subtitle = "Esho He Boishakh, Bangla folk & timeless Boishakhi classics",
                    badgeText = "POHELA BOISHAKH",
                    priority = 100,
                    queries = listOf(
                        "Esho He Boishakh Bangla song" to "BD",
                        "Pohela Boishakh Bangla popular songs" to "BD",
                        "Boishakhi Mela Bangla folk songs" to "BD",
                        "Rabindra Sangeet Boishakh Bangla" to "BD",
                        "Bangla Noboborsho festive songs" to "BD"
                    )
                )

            // Pohela Falgun / Bosonto Utshob (Feb 14, active Feb 12..15)
            date in DateWindow(LocalDate.of(y, Month.FEBRUARY, 12), LocalDate.of(y, Month.FEBRUARY, 15)) ->
                FestiveEvent(
                    id = "pohela_falgun",
                    title = "Pohela Falgun & Bosonto Vibes",
                    subtitle = "Fagun Haway, spring melodies & romantic Bangla-Hindi hits",
                    badgeText = "BOSONTO UTSHOB",
                    priority = 85,
                    queries = listOf(
                        "Fagun Haway Haway Bangla song" to "BD",
                        "Pohela Falgun Bosonto Bangla songs" to "BD",
                        "Aha Aji E Bosonte Bangla song" to "BD",
                        "Romantic Bangla spring songs" to "BD",
                        "Valentine romantic Hindi Bangla songs" to "IN"
                    )
                )

            // Ekushey February — International Mother Language Day (Feb 20..21)
            date in DateWindow(LocalDate.of(y, Month.FEBRUARY, 20), LocalDate.of(y, Month.FEBRUARY, 21)) ->
                FestiveEvent(
                    id = "ekushey_february",
                    title = "Ekushey February · Language Day",
                    subtitle = "Timeless Bangla heritage & tribute classics",
                    badgeText = "EKUSHEY FEBRUARY",
                    priority = 92,
                    queries = listOf(
                        "Amar Bhaier Rokte Rangano Bangla song" to "BD",
                        "Ekushey February Bangla songs" to "BD",
                        "Deshattobodhok Bangla classic songs" to "BD",
                        "Bangla patriotic heritage songs" to "BD"
                    )
                )

            // Independence Day (Bangladesh) — Mar 25..26
            date in DateWindow(LocalDate.of(y, Month.MARCH, 25), LocalDate.of(y, Month.MARCH, 26)) ->
                FestiveEvent(
                    id = "independence_day_bd",
                    title = "Independence Day Classics",
                    subtitle = "Inspiring Bangla patriotic songs & timeless anthems",
                    badgeText = "26 MARCH SPECIAL",
                    priority = 82,
                    queries = listOf(
                        "Bangla patriotic songs Swadhinota Dibosh" to "BD",
                        "Joy Bangla Banglar Joy song" to "BD",
                        "Ek Shagor Rokter Binimoye Bangla song" to "BD",
                        "Deshattobodhok Bangla best songs" to "BD"
                    )
                )

            // Rabindra Jayanti — May 8..9
            date in DateWindow(LocalDate.of(y, Month.MAY, 8), LocalDate.of(y, Month.MAY, 9)) ->
                FestiveEvent(
                    id = "rabindra_jayanti",
                    title = "Rabindra Jayanti Tribute",
                    subtitle = "Soulful Rabindra Sangeet & timeless Tagore melodies",
                    badgeText = "RABINDRA JAYANTI",
                    priority = 78,
                    queries = listOf(
                        "Best Rabindra Sangeet popular songs" to "BD",
                        "Rabindra Sangeet acoustic Arnob Shreya Ghoshal" to "IN",
                        "Tagore timeless Bangla songs" to "BD",
                        "Rabindra Sangeet soulful playlist" to "IN"
                    )
                )

            // Nazrul Jayanti — May 24..25
            date in DateWindow(LocalDate.of(y, Month.MAY, 24), LocalDate.of(y, Month.MAY, 25)) ->
                FestiveEvent(
                    id = "nazrul_jayanti",
                    title = "Nazrul Jayanti Specials",
                    subtitle = "Iconic Nazrul Geeti, classical & poetic Bangla gems",
                    badgeText = "NAZRUL JAYANTI",
                    priority = 78,
                    queries = listOf(
                        "Best Nazrul Geeti popular Bangla songs" to "BD",
                        "Kazi Nazrul Islam timeless songs" to "BD",
                        "Nazrul Sangeet classical Bangla" to "IN",
                        "Mora Jhonjhar Moto Uddam Bangla song" to "BD"
                    )
                )

            // Victory Day (Bijoy Dibosh) — Dec 15..16
            date in DateWindow(LocalDate.of(y, Month.DECEMBER, 15), LocalDate.of(y, Month.DECEMBER, 16)) ->
                FestiveEvent(
                    id = "victory_day_bd",
                    title = "Bijoy Dibosh · Victory Day",
                    subtitle = "Celebrating with iconic Bangla patriotic classics",
                    badgeText = "VICTORY DAY",
                    priority = 88,
                    queries = listOf(
                        "Bijoy Dibosh Bangla patriotic songs" to "BD",
                        "Shono Ekti Mujiborer Theke Bangla song" to "BD",
                        "Mora Ekti Phulke Bachabo Bole song" to "BD",
                        "Deshattobodhok Bangla hits" to "BD"
                    )
                )

            // Christmas — Dec 23..26
            date in DateWindow(LocalDate.of(y, Month.DECEMBER, 23), LocalDate.of(y, Month.DECEMBER, 26)) ->
                FestiveEvent(
                    id = "christmas",
                    title = "Merry Christmas & Cozy Winter",
                    subtitle = "Warm holiday classics, acoustic carols & festive cheer",
                    badgeText = "CHRISTMAS SPECIAL",
                    priority = 86,
                    queries = listOf(
                        "Christmas popular holiday songs" to "US",
                        "Cozy Christmas acoustic pop hits" to "US",
                        "Festive winter chill songs" to "IN",
                        "Merry Christmas classics playlist" to "US"
                    )
                )

            // New Year's Eve & New Year's Day — Dec 30..Jan 2
            date in DateWindow(LocalDate.of(y, Month.DECEMBER, 30), LocalDate.of(y, Month.DECEMBER, 31)) ||
                date in DateWindow(LocalDate.of(y, Month.JANUARY, 1), LocalDate.of(y, Month.JANUARY, 2)) ->
                FestiveEvent(
                    id = "new_year",
                    title = "Happy New Year · Fresh Vibes",
                    subtitle = "Celebration anthems, party hits & feel-good favorites",
                    badgeText = "NEW YEAR SPECIAL",
                    priority = 84,
                    queries = listOf(
                        "New Year party hits Bollywood Bangla" to "IN",
                        "Top feel good celebration songs" to "IN",
                        "Bangla Hindi upbeat party hits" to "BD",
                        "Happy New Year trending music" to "IN"
                    )
                )

            else -> null
        }
    }

    // -------------------------------------------------------------------------
    // 2. Hindu Lunisolar Festivals (Exact Multi-Year Panchang Dates 2025–2032)
    // -------------------------------------------------------------------------

    // Durga Puja (Shashthi to Dashami; active from 3 days before Shashthi through Dashami)
    private val durgaPujaShashthiToDashami: Map<Int, Pair<LocalDate, LocalDate>> = mapOf(
        2025 to (LocalDate.of(2025, 9, 28) to LocalDate.of(2025, 10, 2)),
        2026 to (LocalDate.of(2026, 10, 17) to LocalDate.of(2026, 10, 21)),
        2027 to (LocalDate.of(2027, 10, 6) to LocalDate.of(2027, 10, 10)),
        2028 to (LocalDate.of(2028, 9, 24) to LocalDate.of(2028, 9, 28)),
        2029 to (LocalDate.of(2029, 10, 13) to LocalDate.of(2029, 10, 17)),
        2030 to (LocalDate.of(2030, 10, 2) to LocalDate.of(2030, 10, 6)),
        2031 to (LocalDate.of(2031, 10, 21) to LocalDate.of(2031, 10, 25)),
        2032 to (LocalDate.of(2032, 10, 10) to LocalDate.of(2032, 10, 14))
    )

    // Kali Puja / Diwali (Deepavali)
    private val diwaliDates: Map<Int, LocalDate> = mapOf(
        2025 to LocalDate.of(2025, 10, 20),
        2026 to LocalDate.of(2026, 11, 8),
        2027 to LocalDate.of(2027, 10, 29),
        2028 to LocalDate.of(2028, 10, 17),
        2029 to LocalDate.of(2029, 11, 5),
        2030 to LocalDate.of(2030, 10, 26),
        2031 to LocalDate.of(2031, 11, 14),
        2032 to LocalDate.of(2032, 11, 2)
    )

    // Holi / Dol Jatra
    private val holiDates: Map<Int, LocalDate> = mapOf(
        2025 to LocalDate.of(2025, 3, 14),
        2026 to LocalDate.of(2026, 3, 4),
        2027 to LocalDate.of(2027, 3, 22),
        2028 to LocalDate.of(2028, 3, 11),
        2029 to LocalDate.of(2029, 3, 1),
        2030 to LocalDate.of(2030, 3, 20),
        2031 to LocalDate.of(2031, 3, 9),
        2032 to LocalDate.of(2032, 3, 27)
    )

    // Saraswati Puja (Vasant Panchami)
    private val saraswatiPujaDates: Map<Int, LocalDate> = mapOf(
        2025 to LocalDate.of(2025, 2, 2),
        2026 to LocalDate.of(2026, 1, 23),
        2027 to LocalDate.of(2027, 2, 11),
        2028 to LocalDate.of(2028, 2, 1),
        2029 to LocalDate.of(2029, 1, 20),
        2030 to LocalDate.of(2030, 2, 8),
        2031 to LocalDate.of(2031, 1, 28),
        2032 to LocalDate.of(2032, 2, 16)
    )

    // Janmashtami
    private val janmashtamiDates: Map<Int, LocalDate> = mapOf(
        2025 to LocalDate.of(2025, 8, 16),
        2026 to LocalDate.of(2026, 9, 4),
        2027 to LocalDate.of(2027, 8, 25),
        2028 to LocalDate.of(2028, 8, 13),
        2029 to LocalDate.of(2029, 9, 1),
        2030 to LocalDate.of(2030, 8, 21),
        2031 to LocalDate.of(2031, 8, 10),
        2032 to LocalDate.of(2032, 8, 28)
    )

    // Maha Shivaratri
    private val shivaratriDates: Map<Int, LocalDate> = mapOf(
        2025 to LocalDate.of(2025, 2, 26),
        2026 to LocalDate.of(2026, 2, 15),
        2027 to LocalDate.of(2027, 3, 6),
        2028 to LocalDate.of(2028, 2, 23),
        2029 to LocalDate.of(2029, 2, 12),
        2030 to LocalDate.of(2030, 3, 2),
        2031 to LocalDate.of(2031, 2, 20),
        2032 to LocalDate.of(2032, 2, 9)
    )

    private fun checkHinduFestivals(date: LocalDate): FestiveEvent? {
        val y = date.year

        // Durga Puja (active from 3 days before Shashthi through Dashami)
        durgaPujaShashthiToDashami[y]?.let { (shashthi, dashami) ->
            if (date in DateWindow(shashthi.minusDays(3), dashami)) {
                return FestiveEvent(
                    id = "durga_puja",
                    title = "Sharodiya Durga Puja Special",
                    subtitle = "Agomoni, dhaker taale & iconic Bangla-Hindi Puja hits",
                    badgeText = "DURGA PUJA",
                    priority = 100,
                    queries = listOf(
                        "Durga Puja popular Bangla songs" to "IN",
                        "Dhaker Taale Komor Dole Durga Puja song" to "IN",
                        "Agomoni Durga Puja songs Bangla" to "BD",
                        "Ya Devi Sarvabhuteshu Mahishasura Mardini" to "IN",
                        "Bengali Pujo hits Arijit Singh Shreya Ghoshal" to "IN"
                    )
                )
            }
        }

        // Kali Puja / Diwali (2 days before through 1 day after)
        diwaliDates[y]?.let { diwali ->
            if (date in DateWindow(diwali.minusDays(2), diwali.plusDays(1))) {
                return FestiveEvent(
                    id = "diwali_kali_puja",
                    title = "Subho Dipaboli & Kali Puja",
                    subtitle = "Festive Diwali favorites, Shyama Sangeet & celebratory hits",
                    badgeText = "DIWALI · KALI PUJA",
                    priority = 96,
                    queries = listOf(
                        "Diwali festive popular Hindi songs" to "IN",
                        "Shyama Sangeet popular Bangla Kali Puja" to "IN",
                        "Subho Dipaboli Bangla festive songs" to "BD",
                        "Bollywood Diwali celebration songs" to "IN"
                    )
                )
            }
        }

        // Holi / Dol Jatra (2 days before through festival day)
        holiDates[y]?.let { holi ->
            if (date in DateWindow(holi.minusDays(2), holi.plusDays(1))) {
                return FestiveEvent(
                    id = "holi_dol",
                    title = "Happy Holi & Dol Jatra",
                    subtitle = "Colors, Rang Barse, Ore Grihobashi & high-energy dance hits",
                    badgeText = "HOLI · DOL JATRA",
                    priority = 96,
                    queries = listOf(
                        "Holi popular Bollywood songs Balam Pichkari Rang Barse" to "IN",
                        "Dol Jatra Bangla songs Ore Grihobashi" to "IN",
                        "Khelbo Holi Rong Debo Na Bangla song" to "BD",
                        "Best Holi party dance hits Hindi" to "IN"
                    )
                )
            }
        }

        // Saraswati Puja (1 day before through festival day)
        saraswatiPujaDates[y]?.let { puja ->
            if (date in DateWindow(puja.minusDays(1), puja)) {
                return FestiveEvent(
                    id = "saraswati_puja",
                    title = "Saraswati Puja & Spring Melodies",
                    subtitle = "Devotional Vandana, Rabindra Sangeet & breezy Bangla classics",
                    badgeText = "SARASWATI PUJA",
                    priority = 88,
                    queries = listOf(
                        "Saraswati Puja Bangla songs" to "IN",
                        "Saraswati Vandana devotional song" to "IN",
                        "Basant Panchami Bangla Hindi songs" to "IN",
                        "Bangla campus romantic spring songs" to "BD"
                    )
                )
            }
        }

        // Janmashtami (1 day before through festival day)
        janmashtamiDates[y]?.let { janma ->
            if (date in DateWindow(janma.minusDays(1), janma)) {
                return FestiveEvent(
                    id = "janmashtami",
                    title = "Subho Janmashtami Specials",
                    subtitle = "Soulful Krishna bhajans, flute & devotional melodies",
                    badgeText = "JANMASHTAMI",
                    priority = 86,
                    queries = listOf(
                        "Krishna bhajan popular Janmashtami songs" to "IN",
                        "Radha Krishna soulful Hindi Bangla songs" to "IN",
                        "Achyutam Keshavam Krishna devotional" to "IN",
                        "Krishna flute peaceful devotional" to "IN"
                    )
                )
            }
        }

        // Maha Shivaratri (1 day before through festival day)
        shivaratriDates[y]?.let { shiva ->
            if (date in DateWindow(shiva.minusDays(1), shiva)) {
                return FestiveEvent(
                    id = "maha_shivaratri",
                    title = "Maha Shivaratri Devotional",
                    subtitle = "Har Har Shambhu, Shiva Tandava & peaceful chants",
                    badgeText = "MAHA SHIVARATRI",
                    priority = 85,
                    queries = listOf(
                        "Maha Shivaratri popular Shiva songs" to "IN",
                        "Namo Namo Shankara Kedarnath song" to "IN",
                        "Shiv Tandav Stotram popular devotional" to "IN",
                        "Har Har Shambhu Shiva bhajan" to "IN"
                    )
                )
            }
        }

        return null
    }

    // -------------------------------------------------------------------------
    // 3. Islamic Hijri Festivals (Multi-Year Table 2025–2032 + IslamicCalendar Fallback)
    // -------------------------------------------------------------------------

    private val eidUlFitrDates: Map<Int, LocalDate> = mapOf(
        2025 to LocalDate.of(2025, 3, 31),
        2026 to LocalDate.of(2026, 3, 20),
        2027 to LocalDate.of(2027, 3, 9),
        2028 to LocalDate.of(2028, 2, 26),
        2029 to LocalDate.of(2029, 2, 14),
        2030 to LocalDate.of(2030, 2, 4),
        2031 to LocalDate.of(2031, 1, 24),
        2032 to LocalDate.of(2032, 1, 13)
    )

    private val eidUlAdhaDates: Map<Int, LocalDate> = mapOf(
        2025 to LocalDate.of(2025, 6, 7),
        2026 to LocalDate.of(2026, 5, 27),
        2027 to LocalDate.of(2027, 5, 16),
        2028 to LocalDate.of(2028, 5, 5),
        2029 to LocalDate.of(2029, 4, 24),
        2030 to LocalDate.of(2030, 4, 13),
        2031 to LocalDate.of(2031, 4, 2),
        2032 to LocalDate.of(2032, 3, 22)
    )

    private fun checkIslamicFestivals(date: LocalDate): FestiveEvent? {
        val y = date.year

        // Eid-ul-Fitr (2 days before Chand Raat through 3 days after Eid)
        eidUlFitrDates[y]?.let { eid ->
            if (date in DateWindow(eid.minusDays(2), eid.plusDays(3))) {
                return eidUlFitrEvent()
            }
            // Ramadan window (approx 29 days before Eid-ul-Fitr, up to 3 days before Eid)
            if (date in DateWindow(eid.minusDays(30), eid.minusDays(3))) {
                return ramadanEvent()
            }
        }

        // Eid-ul-Adha (2 days before through 3 days after Eid)
        eidUlAdhaDates[y]?.let { eidAdha ->
            if (date in DateWindow(eidAdha.minusDays(2), eidAdha.plusDays(3))) {
                return eidUlAdhaEvent()
            }
        }

        // Automatic Android ICU IslamicCalendar fallback for years beyond 2032
        if (y > 2032) {
            return checkIslamicCalendarFallback(date)
        }
        return null
    }

    private fun checkIslamicCalendarFallback(date: LocalDate): FestiveEvent? = runCatching {
        val cal = IslamicCalendar()
        val epochMs = date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        cal.time = Date(epochMs)
        val hijriMonth = cal.get(IslamicCalendar.MONTH) // 0-based: 8 = Ramadan, 9 = Shawwal, 11 = Dhu al-Hijjah
        val hijriDay = cal.get(IslamicCalendar.DAY_OF_MONTH)
        when {
            (hijriMonth == 8 && hijriDay >= 28) || (hijriMonth == 9 && hijriDay <= 4) -> eidUlFitrEvent()
            hijriMonth == 8 -> ramadanEvent()
            hijriMonth == 11 && hijriDay in 8..13 -> eidUlAdhaEvent()
            else -> null
        }
    }.getOrNull()

    private fun eidUlFitrEvent() = FestiveEvent(
        id = "eid_ul_fitr",
        title = "Eid Mubarak · Eid-ul-Fitr",
        subtitle = "O Mon Romzaner, festive Bangla-Hindi classics & joyful Qawwali",
        badgeText = "EID MUBARAK",
        priority = 100,
        queries = listOf(
            "O Mon Romzaner Oi Rojar Sheshe Bangla song" to "BD",
            "Eid Mubarak Bangla popular songs" to "BD",
            "Eid festive Coke Studio Bangla songs" to "BD",
            "Festive Qawwali Sufi Hindi Urdu hits" to "IN",
            "Joyful Bangla Eid celebration songs" to "BD"
        )
    )

    private fun eidUlAdhaEvent() = FestiveEvent(
        id = "eid_ul_adha",
        title = "Eid Mubarak · Eid-ul-Adha",
        subtitle = "Festive Bangla classics, Coke Studio & joyful celebration hits",
        badgeText = "EID-UL-ADHA",
        priority = 98,
        queries = listOf(
            "Eid Mubarak Bangla popular songs" to "BD",
            "Coke Studio Bangla festive popular songs" to "BD",
            "Soulful Qawwali Sufi celebration hits" to "IN",
            "Bangla Hindi festive feel good songs" to "BD"
        )
    )

    private fun ramadanEvent() = FestiveEvent(
        id = "ramadan",
        title = "Ramadan Kareem · Peaceful Vibes",
        subtitle = "Soulful Hamd, Naat, Nasheed & calm Sufi melodies",
        badgeText = "RAMADAN KAREEM",
        priority = 72, // Lower than major single-day festivals (e.g. Holi/Pohela Boishakh) if overlapping
        queries = listOf(
            "Ramadan Bangla Islamic Nasheed Hamd Naat" to "BD",
            "Maher Zain Atif Aslam Tajdar e Haram" to "IN",
            "Peaceful Islamic Nasheed Maher Zain Sami Yusuf" to "BD",
            "Soulful Sufi calm Ramadan songs" to "IN"
        )
    )

    // -------------------------------------------------------------------------
    // 4. Buddhist Festival (Buddha Purnima 2025–2032)
    // -------------------------------------------------------------------------

    private val buddhaPurnimaDates: Map<Int, LocalDate> = mapOf(
        2025 to LocalDate.of(2025, 5, 12),
        2026 to LocalDate.of(2026, 5, 1),
        2027 to LocalDate.of(2027, 5, 20),
        2028 to LocalDate.of(2028, 5, 8),
        2029 to LocalDate.of(2029, 5, 27),
        2030 to LocalDate.of(2030, 5, 17),
        2031 to LocalDate.of(2031, 5, 6),
        2032 to LocalDate.of(2032, 5, 24)
    )

    private fun checkBuddhistFestivals(date: LocalDate): FestiveEvent? {
        val bp = buddhaPurnimaDates[date.year] ?: return null
        if (date in DateWindow(bp.minusDays(1), bp)) {
            return FestiveEvent(
                id = "buddha_purnima",
                title = "Buddha Purnima · Calm & Serene",
                subtitle = "Peaceful flute, meditative instrumentals & acoustic calm",
                badgeText = "BUDDHA PURNIMA",
                priority = 84,
                queries = listOf(
                    "Peaceful flute meditation instrumental music" to "IN",
                    "Buddha Purnima peaceful calm music" to "BD",
                    "Relaxing Indian classical bansuri flute" to "IN",
                    "Calm acoustic instrumental peace" to "IN"
                )
            )
        }
        return null
    }

    private fun <T> rotateList(items: List<T>, offset: Int): List<T> {
        if (items.isEmpty()) return items
        val shift = ((offset % items.size) + items.size) % items.size
        return if (shift == 0) items else items.drop(shift) + items.take(shift)
    }
}
