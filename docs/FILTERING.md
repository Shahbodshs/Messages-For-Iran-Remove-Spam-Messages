# Spam filtering

The classifier runs on the device using sender policies, contacts, Iranian sender formats and Persian message content. Rules include promotional phrases such as تخفیف, حراج and لغو ۱۱, along with selected emoji. Protected content includes common banking, authentication, government and medical-result terms. Manual trust, block and restore actions also affect classification. See the implementation and unit tests under `core/src` for the exact precedence and rules.

The rules are heuristic. Legitimate messages may be filtered and promotional messages may be missed. Review the Spam & blocked folder and restore or trust senders as appropriate. Messages remain in Android's SMS provider, while the app maintains classification metadata locally.
