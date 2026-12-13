package app.improvedtv.core.epg

/**
 * Horodatages XMLTV : « yyyyMMddHHmmss ±HHMM ». Variantes acceptées : sans secondes (« yyyyMMddHHmm »),
 * sans espace avant le décalage, décalage « ±HH:MM » ou « Z », ou pas de décalage du tout (lu comme UTC).
 * Le décalage écrit dans chaque horodatage fait foi (changement d'heure compris). Résultat en secondes UTC.
 */
object XmltvTime {
    fun parse(value: String): Long? {
        val text = value.trim()
        val digitCount = text.takeWhile { it.isAsciiDigit() }.length
        if (digitCount != 12 && digitCount != 14) return null

        val year = text.substring(0, 4).toInt()
        val month = text.substring(4, 6).toInt()
        val day = text.substring(6, 8).toInt()
        val hour = text.substring(8, 10).toInt()
        val minute = text.substring(10, 12).toInt()
        val second = if (digitCount == 14) text.substring(12, 14).toInt() else 0
        if (month !in 1..12 || day !in 1..daysInMonth(year, month)) return null
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null

        val offsetSeconds = parseOffset(text.substring(digitCount).trim()) ?: return null
        val days = daysFromCivil(year, month, day)
        return days * 86_400L + hour * 3_600L + minute * 60L + second - offsetSeconds
    }

    /** « » ou « Z » → 0 ; « +0100 », « -05:00 » → secondes ; autre chose → null. */
    private fun parseOffset(text: String): Long? {
        if (text.isEmpty() || text == "Z") return 0
        val sign = when (text.first()) {
            '+' -> 1
            '-' -> -1
            else -> return null
        }
        val digits = text.substring(1).replace(":", "")
        if (digits.length != 4 || !digits.all { it.isAsciiDigit() }) return null
        val hours = digits.substring(0, 2).toInt()
        val minutes = digits.substring(2, 4).toInt()
        if (hours > 14 || minutes > 59) return null
        return sign * (hours * 3_600L + minutes * 60L)
    }

    private fun Char.isAsciiDigit() = this in '0'..'9'

    private fun isLeap(year: Int) = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0

    private fun daysInMonth(year: Int, month: Int) = when (month) {
        2 -> if (isLeap(year)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    /** Jours depuis le 1970-01-01 (algorithme « days_from_civil » de H. Hinnant). */
    private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
        val y = (if (month <= 2) year - 1 else year).toLong()
        val era = (if (y >= 0) y else y - 399) / 400
        val yearOfEra = y - era * 400
        val monthIndex = (month + 9) % 12
        val dayOfYear = (153 * monthIndex + 2) / 5 + day - 1
        val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        return era * 146_097 + dayOfEra - 719_468
    }
}
