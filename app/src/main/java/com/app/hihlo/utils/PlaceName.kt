package com.app.hihlo.utils


/**
 * City / country names as shown under a user's name ("Abhayapuri, India").
 * The API sends some countries in capitals ("INDIA"); Ajay wants them written like the
 * city: first letter of each word capital, the rest small ("India", "New Delhi").
 */
object PlaceName {

    /** "INDIA" -> "India", "new delhi" -> "New Delhi", "Abhayapuri, INDIA" -> "Abhayapuri, India". */
    @JvmStatic
    fun pretty(text: CharSequence?): String {
        if (text.isNullOrBlank()) return ""
        val sb = StringBuilder(text.length)
        var startOfWord = true
        for (ch in text) {
            if (ch.isLetter()) {
                sb.append(if (startOfWord) ch.titlecaseChar() else ch.lowercaseChar())
                startOfWord = false
            } else {
                sb.append(ch)
                // A new word starts after a space, comma, hyphen, dot or bracket; not after an apostrophe.
                startOfWord = ch != '\''
            }
        }
        return sb.toString()
    }

    /** Joins city and country ("Delhi, India"), skipping blank or "null" parts. */
    @JvmStatic
    fun cityCountry(city: String?, country: String?): String =
        listOfNotNull(city, country)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            .joinToString(", ") { pretty(it) }

}
