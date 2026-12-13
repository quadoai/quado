package com.quadrant.core.data

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import com.quadrant.core.time.*

/**
 * Generated calendars: public holidays and observances computed on this phone for any
 * year, so nothing has to be downloaded or stored. Enabling one in Preferences just
 * records its key; the events are produced on the fly for whatever is on screen.
 */
object Holidays {

    /** A calendar someone can switch on, and the group it is listed under. */
    data class Region(val key: String, val label: String, val description: String, val group: String)

    /** The groups, in the order Settings shows them. */
    val groups: List<String> = listOf("Faiths", "Observances", "Americas", "Europe", "Africa & Middle East", "Asia & Pacific")

    val regions: List<Region> = listOf(
        // ---- faiths ----
        Region("christian", "Christian", "Easter cycle, Advent, Christmas", "Faiths"),
        Region("orthodox", "Orthodox Christian", "Julian Easter cycle, Christmas on 7 January", "Faiths"),
        Region("islamic", "Islamic", "Ramadan, both Eids, Hijri new year, Ashura, Mawlid", "Faiths"),
        Region("jewish", "Jewish", "Rosh Hashanah, Yom Kippur, Sukkot, Hanukkah, Purim, Passover, Shavuot", "Faiths"),
        Region("hindu", "Hindu", "Diwali, Holi, Navratri, Ganesh Chaturthi, Raksha Bandhan", "Faiths"),
        Region("sikh", "Sikh", "Vaisakhi, Guru Nanak Gurpurab, Bandi Chhor Divas", "Faiths"),
        Region("buddhist", "Buddhist", "Vesak, Magha Puja, Asalha Puja", "Faiths"),
        // ---- everyday observances ----
        Region("intl", "Observances", "Valentine's, Mother's & Father's Day, Halloween, Earth Day…", "Observances"),
        // ---- the Americas ----
        Region("us", "United States", "Federal holidays", "Americas"),
        Region("ca", "Canada", "National statutory holidays", "Americas"),
        Region("mx", "Mexico", "Días feriados", "Americas"),
        Region("br", "Brazil", "Feriados nacionais", "Americas"),
        // ---- Europe ----
        Region("uk", "United Kingdom", "Bank holidays (England & Wales)", "Europe"),
        Region("ie", "Ireland", "Public holidays", "Europe"),
        Region("de", "Germany", "Nationwide public holidays", "Europe"),
        Region("fr", "France", "Jours fériés", "Europe"),
        Region("es", "Spain", "Fiestas nacionales", "Europe"),
        Region("it", "Italy", "Festività nazionali", "Europe"),
        Region("nl", "Netherlands", "Nationale feestdagen", "Europe"),
        Region("pl", "Poland", "Dni wolne od pracy", "Europe"),
        Region("tr", "Türkiye", "Resmî tatiller, including both Eids", "Europe"),
        // ---- Africa & the Middle East ----
        Region("ng", "Nigeria", "Public holidays, including both Eids", "Africa & Middle East"),
        Region("za", "South Africa", "Public holidays", "Africa & Middle East"),
        Region("ke", "Kenya", "Public holidays", "Africa & Middle East"),
        Region("eg", "Egypt", "National and Islamic holidays", "Africa & Middle East"),
        Region("sa", "Saudi Arabia", "National Day, Founding Day, both Eids", "Africa & Middle East"),
        Region("ae", "United Arab Emirates", "National Day, both Eids", "Africa & Middle East"),
        // ---- Asia & the Pacific ----
        Region("in", "India", "Gazetted holidays", "Asia & Pacific"),
        Region("pk", "Pakistan", "Public holidays, including both Eids", "Asia & Pacific"),
        Region("bd", "Bangladesh", "Public holidays", "Asia & Pacific"),
        Region("id", "Indonesia", "Hari libur nasional", "Asia & Pacific"),
        Region("my", "Malaysia", "Public holidays", "Asia & Pacific"),
        Region("ph", "Philippines", "Regular holidays", "Asia & Pacific"),
        Region("jp", "Japan", "National holidays", "Asia & Pacific"),
        Region("kr", "South Korea", "Public holidays", "Asia & Pacific"),
        Region("au", "Australia", "National public holidays", "Asia & Pacific"),
        Region("nz", "New Zealand", "Public holidays", "Asia & Pacific"),
    )

    fun label(key: String): String = regions.firstOrNull { it.key == key }?.label ?: key

    /** All generated events for [year] across the enabled [keys]. */
    fun forYear(keys: Set<String>, year: Int): List<Event> =
        keys.flatMap { key -> generate(key, year) }

    /** Generated events overlapping [from]..[to]. */
    fun between(keys: Set<String>, from: LocalDate, to: LocalDate): List<Event> {
        if (keys.isEmpty()) return emptyList()
        return (from.year..to.year).flatMap { forYear(keys, it) }
            .filter { ev -> val d = LocalDate.parse(ev.date); !d.isBefore(from) && !d.isAfter(to) }
    }

    private fun generate(key: String, y: Int): List<Event> = when (key) {
        "us" -> listOf(
            h(key, y, Month.JANUARY, 1, "New Year's Day"),
            h(key, nth(y, Month.JANUARY, DayOfWeek.MONDAY, 3), "Martin Luther King Jr. Day"),
            h(key, nth(y, Month.FEBRUARY, DayOfWeek.MONDAY, 3), "Presidents' Day"),
            h(key, last(y, Month.MAY, DayOfWeek.MONDAY), "Memorial Day"),
            h(key, y, Month.JUNE, 19, "Juneteenth"),
            h(key, y, Month.JULY, 4, "Independence Day"),
            h(key, nth(y, Month.SEPTEMBER, DayOfWeek.MONDAY, 1), "Labor Day"),
            h(key, nth(y, Month.OCTOBER, DayOfWeek.MONDAY, 2), "Columbus Day"),
            h(key, y, Month.NOVEMBER, 11, "Veterans Day"),
            h(key, nth(y, Month.NOVEMBER, DayOfWeek.THURSDAY, 4), "Thanksgiving"),
            h(key, y, Month.DECEMBER, 25, "Christmas Day"),
        )
        "uk" -> {
            val easter = easter(y)
            listOf(
                h(key, observedUk(LocalDate.of(y, Month.JANUARY, 1)), "New Year's Day"),
                h(key, easter.minusDays(2), "Good Friday"),
                h(key, easter.plusDays(1), "Easter Monday"),
                h(key, nth(y, Month.MAY, DayOfWeek.MONDAY, 1), "Early May bank holiday"),
                h(key, last(y, Month.MAY, DayOfWeek.MONDAY), "Spring bank holiday"),
                h(key, last(y, Month.AUGUST, DayOfWeek.MONDAY), "Summer bank holiday"),
            ) + christmasUk(y).let { (c, b) -> listOf(h(key, c, "Christmas Day"), h(key, b, "Boxing Day")) }
        }
        "ca" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "New Year's Day"),
                h(key, easter.minusDays(2), "Good Friday"),
                h(key, LocalDate.of(y, Month.MAY, 25).previous(DayOfWeek.MONDAY), "Victoria Day"),
                h(key, y, Month.JULY, 1, "Canada Day"),
                h(key, nth(y, Month.SEPTEMBER, DayOfWeek.MONDAY, 1), "Labour Day"),
                h(key, y, Month.SEPTEMBER, 30, "National Day for Truth and Reconciliation"),
                h(key, nth(y, Month.OCTOBER, DayOfWeek.MONDAY, 2), "Thanksgiving"),
                h(key, y, Month.NOVEMBER, 11, "Remembrance Day"),
                h(key, y, Month.DECEMBER, 25, "Christmas Day"),
                h(key, y, Month.DECEMBER, 26, "Boxing Day"),
            )
        }
        "au" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "New Year's Day"),
                h(key, y, Month.JANUARY, 26, "Australia Day"),
                h(key, easter.minusDays(2), "Good Friday"),
                h(key, easter.minusDays(1), "Easter Saturday"),
                h(key, easter.plusDays(1), "Easter Monday"),
                h(key, y, Month.APRIL, 25, "Anzac Day"),
                h(key, nth(y, Month.JUNE, DayOfWeek.MONDAY, 2), "King's Birthday"),
                h(key, y, Month.DECEMBER, 25, "Christmas Day"),
                h(key, y, Month.DECEMBER, 26, "Boxing Day"),
            )
        }
        "de" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "Neujahr"),
                h(key, easter.minusDays(2), "Karfreitag"),
                h(key, easter.plusDays(1), "Ostermontag"),
                h(key, y, Month.MAY, 1, "Tag der Arbeit"),
                h(key, easter.plusDays(39), "Christi Himmelfahrt"),
                h(key, easter.plusDays(50), "Pfingstmontag"),
                h(key, y, Month.OCTOBER, 3, "Tag der Deutschen Einheit"),
                h(key, y, Month.DECEMBER, 25, "1. Weihnachtstag"),
                h(key, y, Month.DECEMBER, 26, "2. Weihnachtstag"),
            )
        }
        "fr" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "Jour de l'an"),
                h(key, easter.plusDays(1), "Lundi de Pâques"),
                h(key, y, Month.MAY, 1, "Fête du Travail"),
                h(key, y, Month.MAY, 8, "Victoire 1945"),
                h(key, easter.plusDays(39), "Ascension"),
                h(key, easter.plusDays(50), "Lundi de Pentecôte"),
                h(key, y, Month.JULY, 14, "Fête nationale"),
                h(key, y, Month.AUGUST, 15, "Assomption"),
                h(key, y, Month.NOVEMBER, 1, "Toussaint"),
                h(key, y, Month.NOVEMBER, 11, "Armistice 1918"),
                h(key, y, Month.DECEMBER, 25, "Noël"),
            )
        }
        // ---- the moon-led calendars ----
        //
        // Islamic dates come from the civil (Umm al-Qura) reckoning the JVM carries. Real
        // observance follows the sighting of the moon and can differ by a day either way,
        // which is why these are named as dates rather than promised as them.
        "islamic" -> hijriYearsIn(y).flatMap { hy ->
            listOfNotNull(
                hijri(key, hy, 1, 1, "Islamic New Year", y),
                hijri(key, hy, 1, 10, "Ashura", y),
                hijri(key, hy, 3, 12, "Mawlid al-Nabi", y),
                hijri(key, hy, 7, 27, "Isra and Mi'raj", y),
                hijri(key, hy, 9, 1, "First day of Ramadan", y),
                hijri(key, hy, 9, 27, "Laylat al-Qadr", y),
                hijri(key, hy, 10, 1, "Eid al-Fitr", y),
                hijri(key, hy, 10, 2, "Eid al-Fitr (second day)", y),
                hijri(key, hy, 12, 9, "Day of Arafah", y),
                hijri(key, hy, 12, 10, "Eid al-Adha", y),
                hijri(key, hy, 12, 11, "Eid al-Adha (second day)", y),
            )
        }
        "jewish" -> hebrewYearsIn(y).flatMap { hy -> jewishHolidays(key, hy) }.filter { it.date.startsWith("$y-") }
        "hindu" -> table(key, y, HINDU)
        "sikh" -> listOf(
            h(key, y, Month.APRIL, 14, "Vaisakhi"),
        ) + table(key, y, SIKH)
        "buddhist" -> table(key, y, BUDDHIST)
        "orthodox" -> {
            val pascha = orthodoxEaster(y)
            listOf(
                h(key, y, Month.JANUARY, 7, "Orthodox Christmas"),
                h(key, y, Month.JANUARY, 19, "Theophany"),
                h(key, pascha.minusDays(48), "Clean Monday"),
                h(key, pascha.minusDays(2), "Great Friday"),
                h(key, pascha, "Orthodox Easter"),
                h(key, pascha.plusDays(1), "Bright Monday"),
                h(key, pascha.plusDays(39), "Ascension"),
                h(key, pascha.plusDays(49), "Pentecost"),
                h(key, y, Month.AUGUST, 28, "Dormition of the Theotokos"),
            )
        }
        "ie" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "New Year's Day"),
                h(key, nth(y, Month.FEBRUARY, DayOfWeek.MONDAY, 1), "St Brigid's Day"),
                h(key, y, Month.MARCH, 17, "St Patrick's Day"),
                h(key, easter.plusDays(1), "Easter Monday"),
                h(key, nth(y, Month.MAY, DayOfWeek.MONDAY, 1), "May Day"),
                h(key, nth(y, Month.JUNE, DayOfWeek.MONDAY, 1), "June bank holiday"),
                h(key, nth(y, Month.AUGUST, DayOfWeek.MONDAY, 1), "August bank holiday"),
                h(key, last(y, Month.OCTOBER, DayOfWeek.MONDAY), "October bank holiday"),
                h(key, y, Month.DECEMBER, 25, "Christmas Day"),
                h(key, y, Month.DECEMBER, 26, "St Stephen's Day"),
            )
        }
        "nz" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "New Year's Day"),
                h(key, y, Month.JANUARY, 2, "Day after New Year's Day"),
                h(key, y, Month.FEBRUARY, 6, "Waitangi Day"),
                h(key, easter.minusDays(2), "Good Friday"),
                h(key, easter.plusDays(1), "Easter Monday"),
                h(key, y, Month.APRIL, 25, "Anzac Day"),
                h(key, nth(y, Month.JUNE, DayOfWeek.MONDAY, 1), "King's Birthday"),
                h(key, last(y, Month.OCTOBER, DayOfWeek.MONDAY), "Labour Day"),
                h(key, y, Month.DECEMBER, 25, "Christmas Day"),
                h(key, y, Month.DECEMBER, 26, "Boxing Day"),
            )
        }
        "es" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "Año Nuevo"),
                h(key, y, Month.JANUARY, 6, "Reyes"),
                h(key, easter.minusDays(2), "Viernes Santo"),
                h(key, y, Month.MAY, 1, "Día del Trabajador"),
                h(key, y, Month.AUGUST, 15, "Asunción"),
                h(key, y, Month.OCTOBER, 12, "Fiesta Nacional"),
                h(key, y, Month.NOVEMBER, 1, "Todos los Santos"),
                h(key, y, Month.DECEMBER, 6, "Día de la Constitución"),
                h(key, y, Month.DECEMBER, 8, "Inmaculada Concepción"),
                h(key, y, Month.DECEMBER, 25, "Navidad"),
            )
        }
        "it" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "Capodanno"),
                h(key, y, Month.JANUARY, 6, "Epifania"),
                h(key, easter.plusDays(1), "Lunedì dell'Angelo"),
                h(key, y, Month.APRIL, 25, "Festa della Liberazione"),
                h(key, y, Month.MAY, 1, "Festa del Lavoro"),
                h(key, y, Month.JUNE, 2, "Festa della Repubblica"),
                h(key, y, Month.AUGUST, 15, "Ferragosto"),
                h(key, y, Month.NOVEMBER, 1, "Ognissanti"),
                h(key, y, Month.DECEMBER, 8, "Immacolata"),
                h(key, y, Month.DECEMBER, 25, "Natale"),
                h(key, y, Month.DECEMBER, 26, "Santo Stefano"),
            )
        }
        "nl" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "Nieuwjaarsdag"),
                h(key, easter.minusDays(2), "Goede Vrijdag"),
                h(key, easter.plusDays(1), "Tweede Paasdag"),
                h(key, y, Month.APRIL, 27, "Koningsdag"),
                h(key, y, Month.MAY, 5, "Bevrijdingsdag"),
                h(key, easter.plusDays(39), "Hemelvaartsdag"),
                h(key, easter.plusDays(50), "Tweede Pinksterdag"),
                h(key, y, Month.DECEMBER, 25, "Eerste Kerstdag"),
                h(key, y, Month.DECEMBER, 26, "Tweede Kerstdag"),
            )
        }
        "pl" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "Nowy Rok"),
                h(key, y, Month.JANUARY, 6, "Trzech Króli"),
                h(key, easter.plusDays(1), "Poniedziałek Wielkanocny"),
                h(key, y, Month.MAY, 1, "Święto Pracy"),
                h(key, y, Month.MAY, 3, "Święto Konstytucji"),
                h(key, easter.plusDays(60), "Boże Ciało"),
                h(key, y, Month.AUGUST, 15, "Wniebowzięcie"),
                h(key, y, Month.NOVEMBER, 1, "Wszystkich Świętych"),
                h(key, y, Month.NOVEMBER, 11, "Święto Niepodległości"),
                h(key, y, Month.DECEMBER, 25, "Boże Narodzenie"),
            )
        }
        "mx" -> listOf(
            h(key, y, Month.JANUARY, 1, "Año Nuevo"),
            h(key, nth(y, Month.FEBRUARY, DayOfWeek.MONDAY, 1), "Día de la Constitución"),
            h(key, nth(y, Month.MARCH, DayOfWeek.MONDAY, 3), "Natalicio de Benito Juárez"),
            h(key, y, Month.MAY, 1, "Día del Trabajo"),
            h(key, y, Month.SEPTEMBER, 16, "Día de la Independencia"),
            h(key, y, Month.NOVEMBER, 2, "Día de Muertos"),
            h(key, nth(y, Month.NOVEMBER, DayOfWeek.MONDAY, 3), "Día de la Revolución"),
            h(key, y, Month.DECEMBER, 12, "Día de la Virgen de Guadalupe"),
            h(key, y, Month.DECEMBER, 25, "Navidad"),
        )
        "br" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "Ano Novo"),
                h(key, easter.minusDays(47), "Carnaval"),
                h(key, easter.minusDays(2), "Sexta-feira Santa"),
                h(key, y, Month.APRIL, 21, "Tiradentes"),
                h(key, y, Month.MAY, 1, "Dia do Trabalhador"),
                h(key, y, Month.SEPTEMBER, 7, "Independência"),
                h(key, y, Month.OCTOBER, 12, "Nossa Senhora Aparecida"),
                h(key, y, Month.NOVEMBER, 2, "Finados"),
                h(key, y, Month.NOVEMBER, 15, "Proclamação da República"),
                h(key, y, Month.DECEMBER, 25, "Natal"),
            )
        }
        "za" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "New Year's Day"),
                h(key, y, Month.MARCH, 21, "Human Rights Day"),
                h(key, easter.minusDays(2), "Good Friday"),
                h(key, easter.plusDays(1), "Family Day"),
                h(key, y, Month.APRIL, 27, "Freedom Day"),
                h(key, y, Month.MAY, 1, "Workers' Day"),
                h(key, y, Month.JUNE, 16, "Youth Day"),
                h(key, y, Month.AUGUST, 9, "National Women's Day"),
                h(key, y, Month.SEPTEMBER, 24, "Heritage Day"),
                h(key, y, Month.DECEMBER, 16, "Day of Reconciliation"),
                h(key, y, Month.DECEMBER, 25, "Christmas Day"),
                h(key, y, Month.DECEMBER, 26, "Day of Goodwill"),
            )
        }
        "ke" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "New Year's Day"),
                h(key, easter.minusDays(2), "Good Friday"),
                h(key, easter.plusDays(1), "Easter Monday"),
                h(key, y, Month.MAY, 1, "Labour Day"),
                h(key, y, Month.JUNE, 1, "Madaraka Day"),
                h(key, y, Month.OCTOBER, 10, "Huduma Day"),
                h(key, y, Month.OCTOBER, 20, "Mashujaa Day"),
                h(key, y, Month.DECEMBER, 12, "Jamhuri Day"),
                h(key, y, Month.DECEMBER, 25, "Christmas Day"),
                h(key, y, Month.DECEMBER, 26, "Boxing Day"),
            ) + eids(key, y)
        }
        "ng" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "New Year's Day"),
                h(key, easter.minusDays(2), "Good Friday"),
                h(key, easter.plusDays(1), "Easter Monday"),
                h(key, y, Month.MAY, 1, "Workers' Day"),
                h(key, y, Month.JUNE, 12, "Democracy Day"),
                h(key, y, Month.OCTOBER, 1, "Independence Day"),
                h(key, y, Month.DECEMBER, 25, "Christmas Day"),
                h(key, y, Month.DECEMBER, 26, "Boxing Day"),
            ) + eids(key, y)
        }
        "eg" -> listOf(
            h(key, y, Month.JANUARY, 7, "Coptic Christmas"),
            h(key, y, Month.JANUARY, 25, "Revolution Day"),
            h(key, y, Month.APRIL, 25, "Sinai Liberation Day"),
            h(key, y, Month.MAY, 1, "Labour Day"),
            h(key, y, Month.JULY, 23, "Revolution Day"),
            h(key, y, Month.OCTOBER, 6, "Armed Forces Day"),
        ) + eids(key, y)
        "sa" -> listOf(
            h(key, y, Month.FEBRUARY, 22, "Founding Day"),
            h(key, y, Month.SEPTEMBER, 23, "Saudi National Day"),
        ) + eids(key, y)
        "ae" -> listOf(
            h(key, y, Month.JANUARY, 1, "New Year's Day"),
            h(key, y, Month.DECEMBER, 1, "Commemoration Day"),
            h(key, y, Month.DECEMBER, 2, "National Day"),
            h(key, y, Month.DECEMBER, 3, "National Day holiday"),
        ) + eids(key, y)
        "in" -> listOf(
            h(key, y, Month.JANUARY, 26, "Republic Day"),
            h(key, y, Month.AUGUST, 15, "Independence Day"),
            h(key, y, Month.OCTOBER, 2, "Gandhi Jayanti"),
            h(key, y, Month.DECEMBER, 25, "Christmas Day"),
        ) + table(key, y, HINDU) + eids(key, y)
        "pk" -> listOf(
            h(key, y, Month.FEBRUARY, 5, "Kashmir Day"),
            h(key, y, Month.MARCH, 23, "Pakistan Day"),
            h(key, y, Month.MAY, 1, "Labour Day"),
            h(key, y, Month.AUGUST, 14, "Independence Day"),
            h(key, y, Month.DECEMBER, 25, "Quaid-e-Azam Day"),
        ) + eids(key, y)
        "bd" -> listOf(
            h(key, y, Month.FEBRUARY, 21, "Language Martyrs' Day"),
            h(key, y, Month.MARCH, 26, "Independence Day"),
            h(key, y, Month.APRIL, 14, "Pohela Boishakh"),
            h(key, y, Month.MAY, 1, "May Day"),
            h(key, y, Month.DECEMBER, 16, "Victory Day"),
        ) + eids(key, y)
        "id" -> listOf(
            h(key, y, Month.JANUARY, 1, "Tahun Baru"),
            h(key, y, Month.MAY, 1, "Hari Buruh"),
            h(key, y, Month.JUNE, 1, "Hari Lahir Pancasila"),
            h(key, y, Month.AUGUST, 17, "Hari Kemerdekaan"),
            h(key, y, Month.DECEMBER, 25, "Natal"),
        ) + eids(key, y)
        "my" -> listOf(
            h(key, y, Month.JANUARY, 1, "New Year's Day"),
            h(key, y, Month.MAY, 1, "Labour Day"),
            h(key, y, Month.AUGUST, 31, "Merdeka Day"),
            h(key, y, Month.SEPTEMBER, 16, "Malaysia Day"),
            h(key, y, Month.DECEMBER, 25, "Christmas Day"),
        ) + eids(key, y) + table(key, y, HINDU).filter { it.title.startsWith("Deepavali") || it.title.startsWith("Diwali") }
        "ph" -> {
            val easter = easter(y)
            listOf(
                h(key, y, Month.JANUARY, 1, "New Year's Day"),
                h(key, easter.minusDays(3), "Maundy Thursday"),
                h(key, easter.minusDays(2), "Good Friday"),
                h(key, y, Month.APRIL, 9, "Araw ng Kagitingan"),
                h(key, y, Month.MAY, 1, "Labor Day"),
                h(key, y, Month.JUNE, 12, "Independence Day"),
                h(key, last(y, Month.AUGUST, DayOfWeek.MONDAY), "National Heroes Day"),
                h(key, y, Month.NOVEMBER, 30, "Bonifacio Day"),
                h(key, y, Month.DECEMBER, 25, "Christmas Day"),
                h(key, y, Month.DECEMBER, 30, "Rizal Day"),
            )
        }
        "jp" -> listOf(
            h(key, y, Month.JANUARY, 1, "New Year's Day"),
            h(key, nth(y, Month.JANUARY, DayOfWeek.MONDAY, 2), "Coming of Age Day"),
            h(key, y, Month.FEBRUARY, 11, "National Foundation Day"),
            h(key, y, Month.FEBRUARY, 23, "Emperor's Birthday"),
            h(key, y, Month.APRIL, 29, "Shōwa Day"),
            h(key, y, Month.MAY, 3, "Constitution Memorial Day"),
            h(key, y, Month.MAY, 4, "Greenery Day"),
            h(key, y, Month.MAY, 5, "Children's Day"),
            h(key, nth(y, Month.JULY, DayOfWeek.MONDAY, 3), "Marine Day"),
            h(key, y, Month.AUGUST, 11, "Mountain Day"),
            h(key, nth(y, Month.SEPTEMBER, DayOfWeek.MONDAY, 3), "Respect for the Aged Day"),
            h(key, nth(y, Month.OCTOBER, DayOfWeek.MONDAY, 2), "Sports Day"),
            h(key, y, Month.NOVEMBER, 3, "Culture Day"),
            h(key, y, Month.NOVEMBER, 23, "Labour Thanksgiving Day"),
        )
        "kr" -> listOf(
            h(key, y, Month.JANUARY, 1, "New Year's Day"),
            h(key, y, Month.MARCH, 1, "Independence Movement Day"),
            h(key, y, Month.MAY, 5, "Children's Day"),
            h(key, y, Month.JUNE, 6, "Memorial Day"),
            h(key, y, Month.AUGUST, 15, "Liberation Day"),
            h(key, y, Month.OCTOBER, 3, "National Foundation Day"),
            h(key, y, Month.OCTOBER, 9, "Hangul Day"),
            h(key, y, Month.DECEMBER, 25, "Christmas Day"),
        )
        "tr" -> listOf(
            h(key, y, Month.JANUARY, 1, "Yılbaşı"),
            h(key, y, Month.APRIL, 23, "Ulusal Egemenlik ve Çocuk Bayramı"),
            h(key, y, Month.MAY, 1, "Emek ve Dayanışma Günü"),
            h(key, y, Month.MAY, 19, "Atatürk'ü Anma, Gençlik ve Spor Bayramı"),
            h(key, y, Month.JULY, 15, "Demokrasi ve Millî Birlik Günü"),
            h(key, y, Month.AUGUST, 30, "Zafer Bayramı"),
            h(key, y, Month.OCTOBER, 29, "Cumhuriyet Bayramı"),
        ) + eids(key, y)
        "christian" -> {
            val easter = easter(y)
            val christmas = LocalDate.of(y, Month.DECEMBER, 25)
            val advent = christmas.previous(DayOfWeek.SUNDAY).minusWeeks(3)
            listOf(
                h(key, y, Month.JANUARY, 6, "Epiphany"),
                h(key, easter.minusDays(47), "Shrove Tuesday"),
                h(key, easter.minusDays(46), "Ash Wednesday"),
                h(key, easter.minusDays(7), "Palm Sunday"),
                h(key, easter.minusDays(3), "Maundy Thursday"),
                h(key, easter.minusDays(2), "Good Friday"),
                h(key, easter, "Easter Sunday"),
                h(key, easter.plusDays(1), "Easter Monday"),
                h(key, easter.plusDays(39), "Ascension Day"),
                h(key, easter.plusDays(49), "Pentecost"),
                h(key, easter.plusDays(56), "Trinity Sunday"),
                h(key, y, Month.NOVEMBER, 1, "All Saints' Day"),
                h(key, advent, "First Sunday of Advent"),
                h(key, y, Month.DECEMBER, 24, "Christmas Eve"),
                h(key, christmas, "Christmas Day"),
            )
        }
        "intl" -> listOf(
            h(key, y, Month.JANUARY, 1, "New Year's Day"),
            h(key, y, Month.FEBRUARY, 14, "Valentine's Day"),
            h(key, y, Month.MARCH, 8, "International Women's Day"),
            h(key, y, Month.MARCH, 17, "St Patrick's Day"),
            h(key, y, Month.APRIL, 1, "April Fools' Day"),
            h(key, y, Month.APRIL, 22, "Earth Day"),
            h(key, nth(y, Month.MAY, DayOfWeek.SUNDAY, 2), "Mother's Day"),
            h(key, nth(y, Month.JUNE, DayOfWeek.SUNDAY, 3), "Father's Day"),
            h(key, y, Month.OCTOBER, 31, "Halloween"),
            h(key, y, Month.DECEMBER, 24, "Christmas Eve"),
            h(key, y, Month.DECEMBER, 25, "Christmas Day"),
            h(key, y, Month.DECEMBER, 31, "New Year's Eve"),
        )
        else -> emptyList()
    }


    // ---- the moon-led calendars ----

    /** The Hijri years that touch Gregorian year [y]. */
    private fun hijriYearsIn(y: Int): List<Int> = runCatching {
        val start = hijriYearOf(LocalDate.of(y, 1, 1))
        val end = hijriYearOf(LocalDate.of(y, 12, 31))
        (start..end).toList()
    }.getOrDefault(emptyList())

    /** One Hijri date as a Gregorian event, dropped when it falls outside [gregorianYear]. */
    private fun hijri(key: String, hYear: Int, month: Int, day: Int, title: String, gregorianYear: Int): Event? = runCatching {
        val date = hijriToGregorian(hYear, month, day) ?: return@runCatching null
        if (date.year != gregorianYear) null else h(key, date, title)
    }.getOrNull()

    /** The two Eids on their own, for the countries that keep them as public holidays. */
    private fun eids(key: String, y: Int): List<Event> = hijriYearsIn(y).flatMap { hy ->
        listOfNotNull(
            hijri(key, hy, 9, 1, "First day of Ramadan", y),
            hijri(key, hy, 10, 1, "Eid al-Fitr", y),
            hijri(key, hy, 10, 2, "Eid al-Fitr (second day)", y),
            hijri(key, hy, 12, 10, "Eid al-Adha", y),
            hijri(key, hy, 12, 11, "Eid al-Adha (second day)", y),
        )
    }

    // ---- the Hebrew calendar ----
    //
    // Rosh Hashanah is found from the molad (the reckoned new moon) with the four postponement
    // rules, then anchored to a known pair — 1 Tishri 5785 fell on 2 October 2024 — so every
    // other festival is simply an offset inside the year.

    private const val ANCHOR_HEBREW_YEAR = 5785
    private val ANCHOR_GREGORIAN = LocalDate.of(2024, 10, 2)

    private fun hebrewLeap(year: Int): Boolean = ((7 * year + 1) % 19) < 7

    /** Days from the start of the Hebrew count to 1 Tishri of [year], after the postponements. */
    private fun elapsedDays(year: Int): Long {
        val monthsElapsed = 235L * ((year - 1) / 19) + 12L * ((year - 1) % 19) + (7L * ((year - 1) % 19) + 1) / 19
        val partsElapsed = 204 + 793 * (monthsElapsed % 1080)
        val hoursElapsed = 5 + 12 * monthsElapsed + 793 * (monthsElapsed / 1080) + partsElapsed / 1080
        var day = 1 + 29 * monthsElapsed + hoursElapsed / 24
        val parts = (hoursElapsed % 24) * 1080 + partsElapsed % 1080
        if (parts >= 19440 ||
            (day % 7 == 2L && parts >= 9924 && !hebrewLeap(year)) ||
            (day % 7 == 1L && parts >= 16789 && hebrewLeap(year - 1))
        ) day += 1
        // A new year may not begin on a Sunday, Wednesday or Friday.
        return if (day % 7 == 0L || day % 7 == 3L || day % 7 == 5L) day + 1 else day
    }

    /** 1 Tishri of [hebrewYear] as a Gregorian date. */
    private fun roshHashanah(hebrewYear: Int): LocalDate =
        ANCHOR_GREGORIAN.plusDays(elapsedDays(hebrewYear) - elapsedDays(ANCHOR_HEBREW_YEAR))

    /** The Hebrew years whose festivals can land in Gregorian year [y]. */
    private fun hebrewYearsIn(y: Int): List<Int> = listOf(y + 3760, y + 3761)

    private fun jewishHolidays(key: String, hebrewYear: Int): List<Event> {
        val rosh = roshHashanah(hebrewYear)
        val next = roshHashanah(hebrewYear + 1)
        val length = daysBetween(rosh, next)
        // A "complete" year has a thirty-day Cheshvan, which is the only thing that moves
        // Hanukkah within the year.
        val complete = length == 355L || length == 385L
        val passover = next.minusDays(163)
        return listOf(
            h(key, rosh, "Rosh Hashanah"),
            h(key, rosh.plusDays(1), "Rosh Hashanah (second day)"),
            h(key, rosh.plusDays(9), "Yom Kippur"),
            h(key, rosh.plusDays(14), "Sukkot"),
            h(key, rosh.plusDays(21), "Shemini Atzeret"),
            h(key, rosh.plusDays(22), "Simchat Torah"),
            h(key, rosh.plusDays(if (complete) 84 else 83), "Hanukkah begins"),
            h(key, passover.minusDays(30), "Purim"),
            h(key, passover, "Passover begins"),
            h(key, passover.plusDays(7), "Passover ends"),
            h(key, passover.plusDays(50), "Shavuot"),
        )
    }

    /** Orthodox Easter: the Julian computus, then shifted onto the Gregorian calendar. */
    fun orthodoxEaster(y: Int): LocalDate {
        val a = y % 4
        val b = y % 7
        val c = y % 19
        val d = (19 * c + 15) % 30
        val e = (2 * a + 4 * b - d + 34) % 7
        val month = (d + e + 114) / 31
        val day = ((d + e + 114) % 31) + 1
        // Julian → Gregorian: thirteen days this century and next.
        val julian = LocalDate.of(y, month, day)
        val shift = (y / 100) - (y / 400) - 2
        return julian.plusDays(shift.toLong())
    }

    /**
     * The festivals that follow lunisolar reckonings this app does not compute. They are
     * listed by date so they are right rather than approximately right; years beyond the
     * table simply have no entry, which is honest.
     */
    private fun table(key: String, y: Int, source: Map<Int, List<Pair<String, String>>>): List<Event> =
        source[y].orEmpty().map { (date, title) -> h(key, LocalDate.parse(date), title) }

    private val HINDU: Map<Int, List<Pair<String, String>>> = mapOf(
        2025 to listOf("2025-02-26" to "Maha Shivaratri", "2025-03-14" to "Holi", "2025-03-30" to "Ugadi / Gudi Padwa", "2025-04-06" to "Ram Navami", "2025-08-09" to "Raksha Bandhan", "2025-08-16" to "Janmashtami", "2025-08-27" to "Ganesh Chaturthi", "2025-09-22" to "Navratri begins", "2025-10-02" to "Dussehra", "2025-10-20" to "Diwali"),
        2026 to listOf("2026-02-15" to "Maha Shivaratri", "2026-03-03" to "Holi", "2026-03-19" to "Ugadi / Gudi Padwa", "2026-03-26" to "Ram Navami", "2026-08-28" to "Raksha Bandhan", "2026-09-04" to "Janmashtami", "2026-09-14" to "Ganesh Chaturthi", "2026-10-11" to "Navratri begins", "2026-10-20" to "Dussehra", "2026-11-08" to "Diwali"),
        2027 to listOf("2027-03-06" to "Maha Shivaratri", "2027-03-22" to "Holi", "2027-04-07" to "Ugadi / Gudi Padwa", "2027-04-15" to "Ram Navami", "2027-08-17" to "Raksha Bandhan", "2027-08-25" to "Janmashtami", "2027-09-03" to "Ganesh Chaturthi", "2027-09-30" to "Navratri begins", "2027-10-09" to "Dussehra", "2027-10-29" to "Diwali"),
        2028 to listOf("2028-02-23" to "Maha Shivaratri", "2028-03-11" to "Holi", "2028-03-27" to "Ugadi / Gudi Padwa", "2028-04-02" to "Ram Navami", "2028-08-05" to "Raksha Bandhan", "2028-08-13" to "Janmashtami", "2028-08-23" to "Ganesh Chaturthi", "2028-09-19" to "Navratri begins", "2028-09-27" to "Dussehra", "2028-10-17" to "Diwali"),
        2029 to listOf("2029-02-11" to "Maha Shivaratri", "2029-03-01" to "Holi", "2029-03-16" to "Ugadi / Gudi Padwa", "2029-03-23" to "Ram Navami", "2029-08-24" to "Raksha Bandhan", "2029-09-01" to "Janmashtami", "2029-09-11" to "Ganesh Chaturthi", "2029-10-08" to "Navratri begins", "2029-10-16" to "Dussehra", "2029-11-05" to "Diwali"),
        2030 to listOf("2030-03-02" to "Maha Shivaratri", "2030-03-20" to "Holi", "2030-04-04" to "Ugadi / Gudi Padwa", "2030-04-11" to "Ram Navami", "2030-08-13" to "Raksha Bandhan", "2030-08-21" to "Janmashtami", "2030-08-31" to "Ganesh Chaturthi", "2030-09-28" to "Navratri begins", "2030-10-06" to "Dussehra", "2030-10-26" to "Diwali"),
    )

    private val SIKH: Map<Int, List<Pair<String, String>>> = mapOf(
        2025 to listOf("2025-11-05" to "Guru Nanak Gurpurab", "2025-10-20" to "Bandi Chhor Divas"),
        2026 to listOf("2026-11-24" to "Guru Nanak Gurpurab", "2026-11-08" to "Bandi Chhor Divas"),
        2027 to listOf("2027-11-14" to "Guru Nanak Gurpurab", "2027-10-29" to "Bandi Chhor Divas"),
        2028 to listOf("2028-11-02" to "Guru Nanak Gurpurab", "2028-10-17" to "Bandi Chhor Divas"),
        2029 to listOf("2029-11-21" to "Guru Nanak Gurpurab", "2029-11-05" to "Bandi Chhor Divas"),
        2030 to listOf("2030-11-10" to "Guru Nanak Gurpurab", "2030-10-26" to "Bandi Chhor Divas"),
    )

    private val BUDDHIST: Map<Int, List<Pair<String, String>>> = mapOf(
        2025 to listOf("2025-02-12" to "Magha Puja", "2025-05-12" to "Vesak", "2025-07-10" to "Asalha Puja"),
        2026 to listOf("2026-03-03" to "Magha Puja", "2026-05-31" to "Vesak", "2026-07-29" to "Asalha Puja"),
        2027 to listOf("2027-02-20" to "Magha Puja", "2027-05-20" to "Vesak", "2027-07-18" to "Asalha Puja"),
        2028 to listOf("2028-02-09" to "Magha Puja", "2028-05-08" to "Vesak", "2028-07-06" to "Asalha Puja"),
        2029 to listOf("2029-02-27" to "Magha Puja", "2029-05-27" to "Vesak", "2029-07-25" to "Asalha Puja"),
        2030 to listOf("2030-02-17" to "Magha Puja", "2030-05-16" to "Vesak", "2030-07-15" to "Asalha Puja"),
    )

    // ---- helpers ----

    private fun h(key: String, y: Int, m: Month, d: Int, title: String) = h(key, LocalDate.of(y, m, d), title)

    private fun h(key: String, date: LocalDate, title: String) = Event(
        // Deterministic id so the same holiday isn't duplicated between renders.
        id = "gen-$key-${date}-${title.hashCode()}",
        title = title,
        date = date.toString(),
        time = "00:00",
        durationMin = 24 * 60,
        category = key,
        allDay = true,
    )

    private fun nth(y: Int, m: Month, dow: DayOfWeek, n: Int): LocalDate =
        LocalDate.of(y, m, 1).dayOfWeekInMonth(n, dow)

    private fun last(y: Int, m: Month, dow: DayOfWeek): LocalDate =
        LocalDate.of(y, m, 1).lastInMonth(dow)

    /** UK moves weekend holidays to the following Monday. */
    private fun observedUk(d: LocalDate): LocalDate = when (d.dayOfWeek) {
        DayOfWeek.SATURDAY -> d.plusDays(2)
        DayOfWeek.SUNDAY -> d.plusDays(1)
        else -> d
    }

    /** UK Christmas and Boxing Day as bank holidays: a weekend one moves to the next free weekday (gov.uk substitute days). */
    private fun christmasUk(y: Int): Pair<LocalDate, LocalDate> = when (LocalDate.of(y, Month.DECEMBER, 25).dayOfWeek) {
        DayOfWeek.FRIDAY -> LocalDate.of(y, Month.DECEMBER, 25) to LocalDate.of(y, Month.DECEMBER, 28)
        DayOfWeek.SATURDAY -> LocalDate.of(y, Month.DECEMBER, 27) to LocalDate.of(y, Month.DECEMBER, 28)
        DayOfWeek.SUNDAY -> LocalDate.of(y, Month.DECEMBER, 27) to LocalDate.of(y, Month.DECEMBER, 26)
        else -> LocalDate.of(y, Month.DECEMBER, 25) to LocalDate.of(y, Month.DECEMBER, 26)
    }

    /** Gregorian Easter Sunday (Anonymous / Meeus-Jones-Butcher algorithm). */
    fun easter(y: Int): LocalDate {
        val a = y % 19
        val b = y / 100
        val c = y % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = ((h + l - 7 * m + 114) % 31) + 1
        return LocalDate.of(y, month, day)
    }
}
