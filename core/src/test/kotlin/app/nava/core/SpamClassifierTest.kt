package app.nava.core

import org.junit.Assert.*
import org.junit.Test

class SpamClassifierTest {
    private val engine=SpamClassifier()
    @Test fun `medical results override automated spam signals`() {
        listOf("جواب آزمایش شما آماده است 🔴 لغو11", "جواب ازمايش تخفیف", "آزمایش خون 💻", "جواب آزمايش ❤️").forEach {
            assertFalse(it, engine.classify("50003223", it).spam)
        }
    }
    @Test fun serviceAndRequestMessagesRemainProtectedWithOptOut() {
        listOf("کد ورود شما ۱۲۳۴۵۶ لغو11", "کد تأیید: 1234 لغو ۱۱",
            "درخواست آزمایش شما ثبت شد لغو11", "درخواست شما در سامانه تایید شد لغو11",
            "درخواست لغو ١١").forEach { body ->
            assertFalse(body,engine.classify("50003223",body).spam)
        }
        assertTrue(engine.classify("50003223","فروش ویژه لغو11").spam)
        assertTrue(engine.classify("50003223","کد ورود 1234 تخفیف لغو11").spam)
        assertTrue(engine.classify("50003223","درخواست شما تایید شد لغو11",policy=SenderPolicy.BLOCKED).spam)
    }
    @Test fun `opt out and non heart pictographs identify promotional messages`() {
        listOf("لغو11", "لغو ۱۱", "🇮🇷", "💻", "⚫", "🔴", "🎁", "🟢").forEach {
            assertTrue(it, engine.classify("09121234567", "سلام $it").spam)
        }
        listOf("❤️", "♥️", "🤍", "🧡", "💕", "💔").forEach {
            assertFalse(it, engine.classify("09121234567", "سلام $it").spam)
        }
    }
    @Test fun `mobile forms normalize to one identity`() {
        val values=listOf("09121234567","+989121234567","00989121234567","۰۹۱۲۱۲۳۴۵۶۷","٠٩١٢١٢٣٤٥٦٧","(0912) 123-4567","+98 912 123 4567")
        values.forEach { assertEquals(it,"+989121234567",SenderNormalizer.key(it)); assertTrue(it,PhoneRules.mobile.matches(SenderNormalizer.numeric(it)!!)) }
    }
    @Test fun `landline geographic codes are enumerated`() {
        PhoneRules.AREA_CODES.split('|').forEach { code ->
            assertTrue(PhoneRules.landline.matches("0${code}12345678"))
            assertTrue(PhoneRules.landline.matches("+98${code}12345678"))
            assertTrue(PhoneRules.landline.matches("0098${code}12345678"))
        }
        listOf("02012345678","05000300805","01212345678","0211234567","021123456789").forEach { assertFalse(it,PhoneRules.landline.matches(it)) }
    }
    @Test fun `phone parsing rejects invalid characters instead of stripping them`() {
        listOf("0912abc1234567","0912/1234567","0912\n1234567","09121234567\n","\t09121234567","0912\u200b1234567","++989121234567","09+121234567","(09121234567","0912)1234567","(09(12))1234567").forEach { assertNull(it,SenderNormalizer.numeric(it)) }
    }
    @Test fun `entire input must match`() {
        listOf("109121234567","091212345670","0912123456","abc09121234567","+9809121234567").forEach { assertTrue(it,engine.classify(it,"سلام").spam) }
    }
    @Test fun `manual block overrides OTP trust and disabled protection`() {
        assertEquals("MANUAL_BLOCK",engine.classify("50003223","رمز ورود 12345",false,SenderPolicy.BLOCKED).reason)
    }
    @Test fun `trusted sender bypasses structural and content rules`() {
        assertFalse(engine.classify("AZKIVAM","وام با تخفیف",true,SenderPolicy.TRUSTED).spam)
    }
    @Test fun `disabling automatic protection permits unusual senders`() { assertFalse(engine.classify("AZKIVAM","خرید",false).spam) }
    @Test fun `protected phrases win before sender and promotional rules`() {
        listOf("رمز", "رمز پویا ۱۲۳۴۵۶", "رمز یکبار مصرف", "کد ورود 1234", "کد تأیید ١٢٣٤", "احراز هویت", "ورود به حساب", "OTP: 1234", "Verification code 783345", "Authentication code", "Security code", "تأييد", "کد 7834 همراه با پیشنهاد ویژه").forEach {
            assertEquals(it,"PROTECTED",engine.classify("50003223",it).reason)
        }
    }
    @Test fun `promo code exception does not protect an ad`() {
        listOf("کد تخفیف PAYCC5CR", "کد‌تخفیف 1234", "ک د ت خ ف ی ف 1234", "promo code ABC", "discount code 1234").forEach {
            assertTrue(it,engine.classify("90003549",it).spam)
        }
    }
    @Test fun `real OTP in same message still protected`() {
        assertTrue(engine.classify("90003549","کد تخفیف A - کد ورود 123456").spam)
    }
    @Test fun `persian normalization keeps original separate`() {
        val raw="  كُد تَأیید ۱۲٣۴\u200c  "
        assertEquals("کد تایید 1234",PersianText.normalize(raw))
        assertEquals("  كُد تَأیید ۱۲٣۴\u200c  ",raw)
    }
    @Test fun `obfuscated ads are detected on valid mobiles`() {
        listOf("ت خ ف ی ف", "ت.خ.ف.ی.ف", "تـخـفـیـف", "تَخْفِيف", "تخ\u200cفیف", "بلك فرايدي", "IPHONE", "ارسال\u200bرایگان", "خرید اقساطی").forEach {
            assertEquals(it,"PROMOTIONAL_CONTENT",engine.classify("09121234567",it).reason)
        }
    }
    @Test fun `protected English words have boundaries`() {
        assertTrue(engine.classify("50003223","adoption sale").spam)
        assertTrue(engine.classify("50003223","myotpassword").spam)
    }
    @Test fun `normal text from valid sender reaches inbox`() {
        assertEquals("NORMAL",engine.classify("09121234567","سلام، ساعت پنج می‌بینمت").reason)
        assertEquals("NORMAL",engine.classify("021-12345678","جلسه ساعت ده شروع می‌شود").reason)
    }
    @Test fun `visible mobile spam samples need content checks`() {
        val samples=listOf(
            "09998625765" to "نگران نباشید ساعت 14 بار جدید ماهی ها و لوازم شارژ میشن",
            "09998764699" to "ماشین کارکرده‌ت مشتری داره! مدلشو بزن، بفروش",
            "09982000174" to "بلک فرایدی آراد اسپرت شروع شد!",
            "09998625167" to "آرامش بخش ترین هدیه روز زن و مادر",
            "02178761000" to "تیر آخر بلک‌فرایدی پت‌آباد! ۳ میلیون تخفیف اضافه")
        samples.drop(1).forEach { (sender,text) -> assertTrue(sender,engine.classify(sender,text).spam) }
        // The first visible preview has no configured keyword: do not invent its missing content.
        assertFalse(engine.classify(samples[0].first,samples[0].second).spam)
    }
    @Test fun `visible unconventional senders are spam without protected text`() {
        listOf("+98500031638","+985000350003500035","05000300805","90009284","90007201","+98500030007989","90001047","+981000000951","HAMRAH_AVAL","70071572","100065","100088655057","90007872","05000310402","05000390114","AZKIVAM","50003223","50003316","+985000403020000").forEach {
            assertEquals(it,"UNCONVENTIONAL_SENDER",engine.classify(it,"پیام عمومی").reason)
        }
    }
    @Test fun `unallocated-looking 098 still matches requested broad mobile structure`() {
        assertFalse(engine.classify("09810007107","سلام").spam)
        assertTrue(engine.classify("09810007107","تون ماهی ارزون شده و ارسالش رایگانه").spam)
    }
    @Test fun `do not blacklist mobile prefixes from screenshots`() {
        listOf("09998625167","09982000174","09981800875").forEach {assertFalse(engine.classify(it,"سلام").spam)}
    }
    @Test fun `bare code follows the explicit protection policy`() {
        // Screenshot only says کد PAYCC5CR; cannot infer that its missing text says discount.
        assertEquals("PROTECTED",engine.classify("90003549","کد PAYCC5CR 600 روی 3 میلیون").reason)
    }
    @Test fun `all matching modes work`() {
        assertTrue(ContentRule("w","sale",MatchMode.WORD).matches("sale today","saletoday"))
        assertFalse(ContentRule("w","sale",MatchMode.WORD).matches("wholesale","wholesale"))
        assertTrue(ContentRule("p","خرید اقساطی").matches("خرید اقساطی","خریداقساطی"))
        assertTrue(ContentRule("a","تضمین قیمت",MatchMode.ALL).matches("قیمت با تضمین","قیمتباتضمین"))
    }
    @Test fun `invalid punctuation cannot manufacture a trusted numeric key`() {
        assertNotEquals(SenderNormalizer.key("09121234567"),SenderNormalizer.key("0912x1234567"))
    }
    @Test fun `international and domestic short codes are not conflated`() {
        assertNotEquals(SenderNormalizer.key("05000300805"),SenderNormalizer.key("5000300805"))
        assertEquals(SenderNormalizer.key("+98500031638"),SenderNormalizer.key("0098500031638"))
    }
}
