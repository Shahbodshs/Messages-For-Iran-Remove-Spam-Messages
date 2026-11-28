package app.nava.sms.ui

private val verificationCodePattern = Regex(
    """(?i)(?:رمز(?:[ \t‌]+(?:پویا|دوم|موقت|عبور|ورود|یک[ \t‌]*بار[ \t‌]*مصرف|یکبار[ \t‌]*مصرف))?|[کك]د(?:[ \t‌]+(?:تایید|تأیید|ورود|امنیتی|فعالسازی|فعال[ \t‌]*سازی|احراز[ \t‌]*هویت))?|verification[ \t]+code|security[ \t]+code|one[ -]?time[ \t]+(?:code|password)|otp|password)(?:[ \t‌]+(?:شما|is))?[ \t‌]*[:：\-]?[ \t‌]*([0-9۰-۹٠-٩]{4,8})(?![0-9۰-۹٠-٩])"""
)

private val labeledValuePattern = Regex(
    """(?m)[^\n\r:：]{1,80}[:：][ \t‌]*([A-Za-z0-9۰-۹٠-٩]{4,12})(?![A-Za-z0-9۰-۹٠-٩,،.٫])"""
)
private val moneySuffix = Regex("""^[ \t‌]*(?:ریال|تومان|rial|rials|toman)\b""", RegexOption.IGNORE_CASE)

/** Finds the value in a labeled message while excluding obvious monetary amounts. */
internal fun findVerificationCodes(message: String): List<IntRange> {
    val recognized = verificationCodePattern.findAll(message).map { it.groups[1]!!.range }.toList()
    val labeled = labeledValuePattern.findAll(message).mapNotNull { match ->
        val value = match.groups[1]!!
        val suffix = message.substring(value.range.last + 1).substringBefore('\n')
        val looksLikeCode = value.value.any { it.isDigit() } ||
            value.value.all { it in 'A'..'Z' }
        if (!looksLikeCode || moneySuffix.containsMatchIn(suffix)) null else value.range
    }.toList()
    return (recognized + labeled).distinct().sortedBy { it.first }
}
