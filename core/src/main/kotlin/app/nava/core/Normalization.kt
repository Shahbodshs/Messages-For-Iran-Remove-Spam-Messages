package app.nava.core

import java.text.Normalizer
import java.util.Locale

object PersianText {
    private val marks = Regex("[\\p{M}ـ]")
    private val format = Regex("[\\p{Cf}]")
    private val punctuation = Regex("[^\\p{L}\\p{N}]+")
    fun digits(value: String): String = buildString {
        value.forEach { c -> append(when(c) {
            in '۰'..'۹' -> '0' + (c - '۰')
            in '٠'..'٩' -> '0' + (c - '٠')
            else -> c
        }) }
    }
    fun normalize(value: String): String = Normalizer.normalize(digits(value), Normalizer.Form.NFKD)
        .lowercase(Locale.ROOT)
        .replace('ي', 'ی').replace('ى', 'ی').replace('ك', 'ک')
        .replace(marks, "")
        .replace(format, "")
        .replace(punctuation, " ").trim()
    fun compact(value: String): String = normalize(value).replace(" ", "")
}

object SenderNormalizer {
    // Formatting is accepted; everything else is rejected, never silently stripped.
    fun numeric(raw: String): String? {
        val converted = PersianText.digits(raw)
        if (converted.any { it !in '0'..'9' && it !in "+-() " && it != '\u00a0' }) return null
        val s = converted.trim(' ', '\u00a0')
        if (s.isEmpty()) return null
        var depth = 0
        for (c in s) {
            if (c == '(' && ++depth > 1) return null
            if (c == ')' && --depth < 0) return null
        }
        if (depth != 0) return null
        val n = s.filter { it in '0'..'9' || it == '+' }
        if (!Regex("\\+?[0-9]+").matches(n)) return null
        return n
    }
    fun key(raw: String): String {
        val n = numeric(raw) ?: return "id:" + PersianText.digits(raw).trim().lowercase(Locale.ROOT)
        return when {
            n.startsWith("0098") -> "+98" + n.drop(4)
            n.startsWith("+98") -> n
            PhoneRules.mobile.matches(n) || PhoneRules.landline.matches(n) -> "+98" + n.drop(1)
            else -> n
        }
    }
    fun canSend(raw: String): Boolean = numeric(raw)?.let { Regex("(?:\\+[1-9][0-9]{5,14}|[0-9]{3,15})").matches(it) } == true
}
