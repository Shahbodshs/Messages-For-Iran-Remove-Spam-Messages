package app.nava.core

enum class SenderPolicy { NONE, TRUSTED, BLOCKED }
data class Verdict(val spam: Boolean, val reason: String, val evidence: String = "")

class SpamClassifier {
    fun classify(sender: String, body: String, enabled: Boolean = true, policy: SenderPolicy = SenderPolicy.NONE, isContact: Boolean = false): Verdict {
        if (policy == SenderPolicy.BLOCKED) return Verdict(true, "MANUAL_BLOCK")
        if (policy == SenderPolicy.TRUSTED) return Verdict(false, "TRUSTED")
        if (!enabled) return Verdict(false, "DISABLED")
        val normalized = PersianText.normalize(body)
        val dense = normalized.replace(" ", "")
        if (ContentRules.medical.any { it.matches(normalized, dense) }) return Verdict(false, "PROTECTED", "MEDICAL")
        ContentRules.mandatorySpam.firstOrNull { it.matches(normalized, dense) }?.let {
            return Verdict(true, "PROMOTIONAL_CONTENT", it.text)
        }
        ContentRules.importantWithOptOut.firstOrNull { it.matches(normalized, dense) }?.let {
            return Verdict(false, "PROTECTED", it.id)
        }
        if (ContentRules.optOut.matches(normalized, dense)) {
            return Verdict(true, "PROMOTIONAL_CONTENT", ContentRules.optOut.text)
        }
        if (isContact) return Verdict(false, "CONTACT")
        ContentRules.important.firstOrNull { it.matches(normalized, dense) }?.let {
            return Verdict(false, "PROTECTED", it.id)
        }
        ContentRules.protectedMatch(body)?.let { return Verdict(false, "PROTECTED", it.id) }
        ContentRules.promotionalEmoji(body)?.let { return Verdict(true, "PROMOTIONAL_CONTENT", it) }
        val number = SenderNormalizer.numeric(sender)
        if (number == null || !PhoneRules.ordinary(number)) {
            val evidence = number?.let { n -> PhoneRules.evidence.firstOrNull { it.second.matches(n) }?.first }
            return Verdict(true, "UNCONVENTIONAL_SENDER", evidence ?: "STRUCTURE")
        }
        val n = PersianText.normalize(body)
        ContentRules.spam.firstOrNull { it.matches(n, n.replace(" ", "")) }?.let {
            return Verdict(true, "PROMOTIONAL_CONTENT", it.text)
        }
        return Verdict(false, "NORMAL")
    }
}
