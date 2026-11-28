package app.nava.sms

import app.nava.sms.ui.findVerificationCodes
import org.junit.Assert.assertEquals
import org.junit.Test

class VerificationCodesTest {
    private fun codes(message: String) = findVerificationCodes(message).map { message.substring(it) }

    @Test fun copiesOnlyTheCodeFromPersianBankMessage() {
        assertEquals(listOf("172312"), codes("بلو\nبفرمایید رمز پویا\nخرید\nاسنپ فود\nمبلغ: 10,877,500 ریال\nرمز: 172312 \n19:51"))
    }

    @Test fun supportsPersianArabicAndEnglishDigitsAndLabels() {
        assertEquals(listOf("۱۲۳۴۵۶", "١٢٣٤", "987654"), codes("کد تأیید شما: ۱۲۳۴۵۶\nرمز پویا: ١٢٣٤\nVerification code: 987654"))
    }

    @Test fun doesNotTreatAmountsAndTimesAsCodes() {
        assertEquals(emptyList<String>(), codes("مبلغ: 10,877,500 ریال\nبفرمایید رمز پویا\nخرید\n19:51"))
    }

    @Test fun supportsLongerCodesAndRejectsVeryLongNumbers() {
        assertEquals(listOf("1234", "567890", "123456789"), codes("کد: 1234 و رمز: 567890\nکد: 123456789\nکد: 1234567890123"))
    }
    @Test fun recognizesGenericLabelsAndAlphanumericCodes() {
        assertEquals(listOf("AB12CD", "۱۲۳۴۵۶", "123456", "ABCDEFG"), codes("شناسه: AB12CD\nپیگیری: ۱۲۳۴۵۶\nReference: 123456\nCode: ABCDEFG"))
    }

    @Test fun doesNotSelectCurrencyAmountsOrDates() {
        assertEquals(emptyList<String>(), codes("مبلغ: 10877500 ریال\nprice: 12345 rials\nزمان: 19:51"))
    }

}
