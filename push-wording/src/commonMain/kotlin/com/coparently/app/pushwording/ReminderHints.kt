package com.coparently.app.pushwording

/**
 * What an event's reminder adds about what to bring (owner, 9 December 2026, after the meeting with
 * Zuzana: "the app should recognise the event and remind by its type — doctor: don't forget the
 * insurance card; skates: the helmet").
 *
 * Recognised on the phone from the event's type and the words of its title, in the five app
 * languages; nothing is sent anywhere to recognise it, and a title that matches nothing adds
 * nothing. A stem is matched at the start of a word of the title, case ignored, so "Bruslení" and
 * "brusle" are skating; a stem ending in a space ("ski ", "kolo ") must be the whole word, so "skip"
 * is not skiing.
 * The table is a fixed list on purpose: an event the list does not know gets the plain reminder,
 * never a guess. The AI assistant is where a cleverer answer belongs.
 */
object ReminderHints {

    /** A hint: the string key its sentence is worded from. */
    enum class Hint(val key: String) {
        /** A doctor's or dentist's appointment: the child's insurance card. */
        INSURANCE_CARD("reminder_hint_insurance_card"),

        /** Skating, skiing or a bike ride: the helmet. */
        HELMET("reminder_hint_helmet"),

        /** Swimming: the swimsuit and a towel. */
        SWIMSUIT("reminder_hint_swimsuit")
    }

    /** Title stems per hint, lower case, in English, Czech, German, Russian and Ukrainian. */
    private val STEMS: List<Pair<Hint, List<String>>> = listOf(
        Hint.INSURANCE_CARD to listOf(
            "doctor", "dentist", "paediatric", "pediatric", "gp ", "orthodont", "dermatolog", "check-up", "checkup",
            "lékař", "lekar", "doktor", "zubař", "zubar", "pediatr", "prohlídk", "ortoped", "ortodont",
            "arzt", "ärzt", "zahnarzt", "kinderarzt", "vorsorge",
            "врач", "доктор", "стоматолог", "педиатр", "поликлиник", "ортодонт",
            "лікар", "стоматолог", "педіатр", "поліклінік"
        ),
        Hint.HELMET to listOf(
            "skat", "ski ", "skiing", "snowboard", "bike", "cycling", "hockey",
            "brusl", "lyž", "lyz", "kolo ", "kole ", "cyklo", "hokej", "koloběž",
            "eislauf", "schlittschuh", "fahrrad", "radfahr", "inliner", "eishockey",
            "коньк", "катани", "лыж", "велосипед", "сноуборд", "хоккей", "самокат",
            "ковзан", "лиж", "велосипед", "хокей"
        ),
        Hint.SWIMSUIT to listOf(
            "swim", "pool", "plav", "bazén", "bazen", "schwimm", "hallenbad",
            "плаван", "бассейн", "плаванн", "басейн"
        )
    )

    /** Event types that name a hint whatever the title says. */
    private val TYPES: Map<String, Hint> = mapOf("medical" to Hint.INSURANCE_CARD)

    /**
     * The hint for an event titled [title] of type [eventType], or null. The type decides first;
     * otherwise the first hint whose stem starts a word of the title.
     */
    fun of(title: String, eventType: String?): Hint? {
        eventType?.lowercase()?.let { TYPES[it] }?.let { return it }
        val text = " " + title.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ") + " "
        return STEMS.firstOrNull { (_, stems) -> stems.any { text.contains(" $it") } }?.first
    }
}
