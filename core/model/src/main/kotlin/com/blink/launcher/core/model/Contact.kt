package com.blink.launcher.core.model

enum class Messenger(
    val packageName: String,
    val mimeType: String,
) {
    WhatsApp("com.whatsapp", "vnd.android.cursor.item/vnd.com.whatsapp.profile"),
    Telegram("org.telegram.messenger", "vnd.android.cursor.item/vnd.org.telegram.messenger.android.profile"),
    Signal("org.thoughtcrime.securesms", "vnd.android.cursor.item/vnd.org.thoughtcrime.securesms.contact"),
    WhatsAppBusiness("com.whatsapp.w4b", "vnd.android.cursor.item/vnd.com.whatsapp.profile"),
    TelegramX("org.thunderdog.challegram", "vnd.android.cursor.item/vnd.org.telegram.messenger.android.profile"),
    TelegramWeb("org.telegram.messenger.web", "vnd.android.cursor.item/vnd.org.telegram.messenger.android.profile"),
}

data class MessengerHandle(
    val messenger: Messenger,
    val dataId: Long,
)

enum class ContactAction { Call, Message, Messenger }

data class Contact(
    val id: Long,
    val lookupKey: String,
    val name: String,
    val nickname: String?,
    val phones: List<String>,
    /** Most-used first (by the contact's data row usage). */
    val messengers: List<MessengerHandle>,
    /** content:// thumbnail from the contacts provider, if the contact has a photo. */
    val photoUri: String? = null,
    val starred: Boolean = false,
)
