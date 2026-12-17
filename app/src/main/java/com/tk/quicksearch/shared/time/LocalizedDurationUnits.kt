package com.tk.quicksearch.shared.time

// Quick Search Android only. Multilingual parsing is not ported to noted-android, noted-mac or
// mac-search, so this file and its uses in NaturalLanguageScheduleParser are an intended drift
// from those copies.

/**
 * Hour and minute words in the app's translated languages, so "10 minutos", "2 Stunden" or
 * "5分" read like "10 min". Every language is accepted whatever the app language is, because
 * people often type in a language other than their UI's.
 *
 * Only hours and minutes are listed: they are what timers, alarms and bare reminder durations
 * use. The rest of the grammar ("in", "ago", days, weekdays) stays English. Words that are
 * common English words in a "number + word" phrase, or that are a single Latin letter, are left
 * out so English queries don't turn into durations, as are words that mean something else in a
 * neighbouring language or read as a clock time ("год" is "year" in Russian, "மணி" is also
 * "o'clock" in Tamil). Indonesian "jam" is kept although it is English too: it is the only
 * Indonesian word for hours, and a wrong match only offers a pill.
 *
 * All words are lowercase. Callers lowercase the query, or match case-insensitively.
 */
internal object LocalizedDurationUnits {
    val hourWords: Set<String> = setOf(
        "hora", "horas", // es, pt
        "ora", "ore", // it
        "heure", "heures", // fr
        "stunde", "stunden", "std", // de
        "uur", // nl
        "godzina", "godziny", "godzin", "godz", // pl
        "час", "часа", "часов", "ч", // ru
        "година", "години", "годин", // uk
        "saat", // tr
        "jam", // in
        "giờ", "tiếng", // vi
        "ώρα", "ώρες", // el
        "ساعة", "ساعات", // ar
        "घंटा", "घंटे", // hi
        "ঘণ্টা", // bn
        "மணிநேரம்", // ta
        "గంట", "గంటలు", // te
        "ชั่วโมง", // th
        "گھنٹہ", "گھنٹے", // ur
        "時間", // ja
        "小时", "小時", // zh
        "시간", // ko
    )

    val minuteWords: Set<String> = setOf(
        "minuto", "minutos", // es, pt
        "minuti", // it
        "minuten", // de, nl
        "minuut", // nl
        "minuta", "minuty", "minut", // pl
        "минута", "минуты", "минут", "мин", // ru
        "хвилина", "хвилини", "хвилин", "хв", // uk
        "dakika", "dk", // tr
        "menit", "mnt", // in
        "phút", // vi
        "λεπτό", "λεπτά", // el
        "دقيقة", "دقائق", // ar
        "मिनट", // hi
        "মিনিট", // bn
        "நிமிடங்கள்", "நிமிடம்", // ta
        "నిమిషాలు", "నిమిషం", // te
        "นาที", // th
        "منٹ", // ur
        "分間", "分钟", "分鐘", "分", // ja, zh
        "분", // ko
    )

    /**
     * A regex alternation of every word, longest first so a word is never cut short by one of
     * its prefixes. Built once; callers wrap it in their own group.
     */
    val alternation: String =
        (hourWords + minuteWords).sortedByDescending { it.length }.joinToString("|")

    fun isHour(token: String): Boolean = token in hourWords

    fun isUnit(token: String): Boolean = token in hourWords || token in minuteWords
}
