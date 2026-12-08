package app.nava.core

object PhoneRules {
    val mobile = Regex("^(?:0|[+]98|0098)9[0-9]{9}$")
    // CRA plan published by ITU 2026-10-01. Full-length subscriber numbers only.
    const val AREA_CODES = "11|13|17|21|23|24|25|26|28|31|34|35|38|41|44|45|51|54|56|58|61|66|71|74|76|77|81|83|84|86|87"
    val landline = Regex("^(?:0|[+]98|0098)(?:$AREA_CODES)[0-9]{8}$")
    // Evidence labels only: no mobile-prefix blanket blacklist.
    val evidence = listOf(
        "SHORT_9000" to Regex("^9000[0-9]{4}$"),
        "BULK_5000" to Regex("^(?:(?:[+]98|0098))?5000[0-9]{3,12}$"),
        "BULK_0500" to Regex("^05000(?:30|31|39)[0-9]{4}$"),
        "BULK_1000" to Regex("^(?:(?:[+]98|0098))?1000[0-9]{2,7}$")
    )
    fun ordinary(n: String) = mobile.matches(n) || landline.matches(n)
}

enum class MatchMode { WORD, PARTIAL, PHRASE, REGEX, ALL }
data class ContentRule(val id: String, val text: String, val mode: MatchMode = MatchMode.PHRASE) {
    private val normalized = PersianText.normalize(text)
    private val compact = normalized.replace(" ", "")
    private val pattern = if (mode == MatchMode.REGEX) Regex(text, RegexOption.IGNORE_CASE) else null
    private val wordPattern = if (mode == MatchMode.WORD) Regex("(?<![\\p{L}\\p{N}])${Regex.escape(normalized)}(?![\\p{L}\\p{N}])") else null
    fun matches(normal: String, dense: String): Boolean = when(mode) {
        MatchMode.WORD -> wordPattern!!.containsMatchIn(normal)
        MatchMode.PARTIAL -> dense.contains(compact)
        MatchMode.PHRASE -> dense.contains(compact)
        MatchMode.REGEX -> pattern!!.containsMatchIn(normal)
        MatchMode.ALL -> normalized.split(" ").all { normal.contains(it) }
    }
}

object ContentRules {
    val protectedExceptions = listOf("کد تخفیف", "کد هدیه", "کد جشنواره", "discount code", "promo code", "coupon code")
    val important = "حساب|حساب بانکی|شماره حساب|واریز|برداشت|موجودی|مانده|مانده حساب|تراکنش|انتقال وجه|کارت به کارت|کارت بانکی|شماره کارت|شبا|شماره شبا|ساتنا|پایا|پل|بانک|بانکداری|همراه بانک|اینترنت بانک|رمز پویا|رمز دوم|رمز یکبار مصرف|رسید|رسید پرداخت|رسید بانکی|پرداخت|پرداخت موفق|پرداخت ناموفق|مبلغ|بدهکار|بستانکار|صورتحساب|صورت حساب|گردش حساب|اعتبار حساب|شماره پیگیری|کد پیگیری|شماره مرجع|تسهیلات|سررسید|قسط|اقساط|بازپرداخت|چک|چک صیادی|صیاد|رفع مسدودی|مسدودی حساب|حقوق|واریز حقوق|سود سپرده|سپرده|کارمزد|شاپرک|کد|کد تایید|کد تأیید|کد ورود|کد امنیتی|کد فعالسازی|کد فعال سازی|کد فعال‌سازی|کد احراز هویت|احراز هویت|تایید هویت|تأیید هویت|رمز|رمز عبور|گذرواژه|رمز موقت|رمز ورود|رمز یک بار مصرف|ورود|ورود موفق|ورود ناموفق|تلاش برای ورود|ورود غیرمجاز|دستگاه جدید|تغییر رمز|بازیابی رمز|بازیابی حساب|فراموشی رمز|تایید شماره|تایید ایمیل|ثبت نام موفق|پلیس|پلیس راهور|گذرنامه|پاسپورت|گواهینامه|کارت ملی|مالیات|اظهارنامه|بیمه|تامین اجتماعی|تأمین اجتماعی|یارانه|معیشتی|کالابرگ|دهک|ابلاغیه|ابلاغ الکترونیکی|ثنا|دادگاه|دادگستری|قوه قضاییه|پرونده|شماره پرونده|جلسه رسیدگی|رای دادگاه|حکم|نوبت شما|ویزیت|بسته|بسته پستی|مرسوله|مرسوله پستی|پست|پستچی|ارسال|ارسال شد|انبار|بارنام|اشتراک|شماره اشتراک|بسته فعال|حجم اینترنت|حجم باقیمانده|اتمام حجم|حساب کاربری|نام کاربری".split("|").mapIndexed { i, word -> ContentRule("IMPORTANT_$i", word, MatchMode.WORD) }
    val medical = listOf("جواب", "ازمایش").mapIndexed { i, word -> ContentRule("MEDICAL_$i", word, MatchMode.PARTIAL) }
    val mandatorySpam = listOf("تخفیف", "حراج", "بلک فرایدی", "بلکفرایدی", "شروع شد", "جایزه").mapIndexed { i, word -> ContentRule("MANDATORY_$i", word, MatchMode.PARTIAL) }
    val importantWithOptOut = listOf("کد ورود", "کد تایید", "درخواست").mapIndexed { i, text ->
        ContentRule("SERVICE_$i", text, MatchMode.PARTIAL)
    }
    val optOut = ContentRule("OPT_OUT", "لغو11", MatchMode.PARTIAL)
    val protected = listOf(
        ContentRule("PASSWORD", "رمز", MatchMode.WORD),
        ContentRule("DYNAMIC_PASSWORD", "رمز پویا"),
        ContentRule("ONE_TIME_PASSWORD", "رمز یکبار مصرف"),
        ContentRule("LOGIN_CODE", "کد ورود"),
        ContentRule("VERIFY_CODE", "کد تایید"),
        ContentRule("IDENTITY", "احراز هویت"),
        ContentRule("LOGIN", "ورود به حساب"),
        ContentRule("VERIFY", "تایید", MatchMode.WORD),
        ContentRule("CODE", "کد", MatchMode.WORD),
        ContentRule("OTP", "otp", MatchMode.WORD),
        ContentRule("EN_VERIFY", "verification code"),
        ContentRule("EN_AUTH", "authentication code"),
        ContentRule("EN_SECURITY", "security code"),
        ContentRule("CODE_DIGITS", "(?:ک\\s*د|رمز|code)\\s+[0-9]{4,8}(?![0-9])", MatchMode.REGEX)
    )
    val spam = listOf(
        "فروش", "فروش ویژه", "فروش اقساطی", "خرید اقساطی", "تخفیف", "حراج", "آیفون", "ایفون",
        "iphone", "تبلیغات", "پیشنهاد ویژه", "بدون پیش پرداخت", "قرعه کشی", "سرمایه گذاری",
        "فرصت استثنایی", "جشنواره فروش", "مشاوره رایگان", "ثبت نام فوری", "شرایط اقساطی", "قیمت استثنایی",
        "بلک فرایدی", "بلکفرایدی", "ارسال رایگان", "ارسالش رایگانه", "هدیه", "جایزه", "وام",
        "اعتبار خرید", "محصولات لاغری", "پت شاپ", "کنسرت", "فرایدی زاگرس", "مشتری داره", "بفروش", "قسطی", "ارزون"
    ).mapIndexed { i, s -> ContentRule("PROMO_$i", s, MatchMode.PARTIAL) } + listOf(
        ContentRule("PERCENT_OFFER", "(?:[0-9]{1,2}|100)\\s*(?:درصد|تخفیف)", MatchMode.REGEX),
        ContentRule("PRICE_GUARANTEE", "تضمین قیمت", MatchMode.ALL)
    )
    // Identify pictographic symbols in the original string, before text normalization removes them.
    // Heart variants, variation selectors and joiners do not trigger this rule.
    private val hearts = setOf(0x2764, 0x2665, 0x1F90D, 0x1F90E, 0x1F493, 0x1F494,
            0x1F495, 0x1F496, 0x1F497, 0x1F498, 0x1F499, 0x1F49A, 0x1F49B,
            0x1F49C, 0x1F49D, 0x1F49E, 0x1F49F, 0x1F5A4, 0x1F9E1, 0x1FA75,
            0x1FA76, 0x1FA77)
    fun promotionalEmoji(body: String): String? {
        var offset = 0
        while (offset < body.length) {
            val cp = Character.codePointAt(body, offset)
            offset += Character.charCount(cp)
            if (cp in hearts) continue
            if (cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF ||
                cp == 0x2B1B || cp == 0x2B1C || cp == 0x2B50 || cp == 0x2B55) {
                return "EMOJI"
            }
        }
        return null
    }
    private val exceptionPatterns = protectedExceptions.map { phrase ->
        val letters = PersianText.compact(phrase).map { Regex.escape(it.toString()) }.joinToString("\\s*")
        Regex(letters)
    }
    fun protectedMatch(body: String): ContentRule? {
        var n = PersianText.normalize(body)
        // Remove only promotional code phrases; a separate real OTP still wins.
        exceptionPatterns.forEach { pattern -> n = n.replace(pattern, " ") }
        val dense = n.replace(" ", "")
        return protected.firstOrNull { it.matches(n, dense) }
    }
}
