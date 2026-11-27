package app.nava.sms.ui

private val verificationCodePattern = Regex(
    """(?i)(?:رمز(?:[ \t‌]+(?:پویا|دوم|موقت|عبور|ورود|یک[ \t‌]*بار[ \t‌]*مصرف|یکبار[ \t‌]*مصرف))?|[کك]د(?:[ \t‌]+(?:تایید|تأیید|ورود|امنیتی|فعالسازی|فعال[ \t‌]*سازی|احراز[ \t‌]*هویت))?|verification[ \t]+code|security[ \t]+code|one[ -]?time[ \t]+(?:code|password)|otp|password)(?:[ \t‌]+(?:شما|is))?[ \t‌]*[:：\-]?[ \t‌]*([0-9۰-۹٠-٩]{4,8})(?![0-9۰-۹٠-٩])"""
)

/** Finds only the code itself, leaving surrounding message text and amounts untouched. */
internal fun findVerificationCodes(message: String): List<IntRange> =
    verificationCodePattern.findAll(message).map { it.groups[1]!!.range }.toList()
