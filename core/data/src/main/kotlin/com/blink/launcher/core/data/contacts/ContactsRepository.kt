package com.blink.launcher.core.data.contacts

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.blink.launcher.core.data.db.ContactPrefDao
import com.blink.launcher.core.data.db.ContactPrefEntity
import com.blink.launcher.core.data.di.ApplicationScope
import com.blink.launcher.core.data.settings.SettingsRepository
import com.blink.launcher.core.model.Contact
import com.blink.launcher.core.model.ContactAction
import com.blink.launcher.core.model.Messenger
import com.blink.launcher.core.model.MessengerHandle
import com.blink.launcher.core.prediction.search.KeyboardLayout
import com.blink.launcher.core.prediction.search.TextNormalizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Contact search through the system contacts provider's own filter (the same search the Contacts
 * app uses: names, nicknames, phonetic names, initials, numbers), across every synced account.
 * Nothing is copied or indexed by Blink; only with READ_CONTACTS and while the setting is on.
 */
@Singleton
class ContactsRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val prefs: ContactPrefDao,
        private val settings: SettingsRepository,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val directCalls =
            settings.settings
                .map { it.directCalls }
                .stateIn(scope, SharingStarted.Eagerly, false)

        /** lookup key → last action used. */
        val lastActions: Flow<Map<String, ContactAction>> =
            prefs.observeAll().map { rows ->
                rows
                    .mapNotNull { r ->
                        runCatching { r.lookupKey to ContactAction.valueOf(r.lastAction) }.getOrNull()
                    }.toMap()
            }

        private val _permissionTick = MutableStateFlow(0)

        /** Bumps when contacts access may have changed, so a visible search re-runs. */
        val permissionTick: StateFlow<Int> = _permissionTick.asStateFlow()

        fun onPermissionChanged() {
            _permissionTick.value++
        }

        fun hasPermission(): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED

        fun canCallDirectly(): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
                PackageManager.PERMISSION_GRANTED

        /** Best matches first: starred, then the provider's own ranking. Numbers search by phone. */
        suspend fun search(
            query: String,
            limit: Int = MAX_RESULTS,
        ): List<Contact> =
            withContext(Dispatchers.IO) {
                val q = query.trim()
                if (q.isEmpty() || !hasPermission() ||
                    !settings.settings.first().contactsInSearch
                ) {
                    return@withContext emptyList()
                }
                val isNumber = q.count(Char::isDigit) >= MIN_DIGITS && q.all { it.isDigit() || it in PHONE_CHARS }
                val found =
                    if (isNumber) {
                        matches(
                            Phone.CONTENT_FILTER_URI,
                            q,
                            phone = true,
                        )
                    } else {
                        // Also try the other keyboard layout: a Hebrew name typed on English keys, or the reverse.
                        val swapped = KeyboardLayout.swap(q)
                        matches(Contacts.CONTENT_FILTER_URI, q, phone = false) +
                            swapped?.let { matches(Contacts.CONTENT_FILTER_URI, it, phone = false) }.orEmpty()
                    }
                // Nobody by the system filter: try Hebrew spelling variants ("אישתי" for "אשתי").
                val heads = if (found.isEmpty() && !isNumber) sameSpelling(q) else found
                val top = heads.distinctBy { it.id }.sortedByDescending { it.starred }.take(limit)
                if (top.isEmpty()) return@withContext emptyList()
                details(top)
            }

        /** One person by lookup key (survives contact merges and syncs); null without access. */
        suspend fun byLookupKey(lookupKey: String): Contact? =
            withContext(Dispatchers.IO) {
                if (lookupKey.isEmpty() || !hasPermission() || !settings.settings.first().contactsInSearch) {
                    return@withContext null
                }
                val uri = Uri.withAppendedPath(Contacts.CONTENT_LOOKUP_URI, Uri.encode(lookupKey))
                val head =
                    runCatching {
                        context.contentResolver
                            .query(
                                uri,
                                arrayOf(
                                    Contacts._ID,
                                    Contacts.LOOKUP_KEY,
                                    Contacts.DISPLAY_NAME_PRIMARY,
                                    Contacts.PHOTO_THUMBNAIL_URI,
                                    Contacts.STARRED,
                                ),
                                null,
                                null,
                                null,
                            )?.use { c ->
                                if (!c.moveToFirst()) return@use null
                                val name = c.getString(2) ?: return@use null
                                Head(c.getLong(0), c.getString(1).orEmpty(), name, c.getString(3), c.getInt(4) == 1)
                            }
                    }.getOrNull() ?: return@withContext null
                details(listOf(head)).firstOrNull()
            }

        /** Does [action] for [contact]: its first number, or its chat in [messenger]. */
        fun perform(
            contact: Contact,
            action: ContactAction,
            messenger: Messenger? = null,
        ): Boolean =
            when (action) {
                ContactAction.Call -> {
                    contact.phones.firstOrNull()?.let(::call) ?: openContact(contact)
                }

                ContactAction.Message -> {
                    contact.phones.firstOrNull()?.let(::message) ?: false
                }

                ContactAction.Messenger -> {
                    val handle = contact.messengers.firstOrNull { messenger == null || it.messenger == messenger }
                    handle?.let(::openMessenger) ?: false
                }
            }

        /** Small round photo, decoded off the main thread; null when there is none. */
        suspend fun photo(uri: String): ImageBitmap? =
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver
                        .openInputStream(
                            uri.toUri(),
                        )?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
                }.getOrNull()
            }

        fun call(number: String): Boolean {
            val action = if (directCalls.value && canCallDirectly()) Intent.ACTION_CALL else Intent.ACTION_DIAL
            return start(Intent(action, Uri.fromParts("tel", number, null)))
        }

        fun message(number: String): Boolean = start(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)))

        fun openMessenger(handle: MessengerHandle): Boolean {
            val uri = ContentUris.withAppendedId(Data.CONTENT_URI, handle.dataId)
            return start(
                Intent(
                    Intent.ACTION_VIEW,
                ).setDataAndType(uri, handle.messenger.mimeType).setPackage(handle.messenger.packageName),
            )
        }

        fun openContact(contact: Contact): Boolean = start(Intent(Intent.ACTION_VIEW, Contacts.getLookupUri(contact.id, contact.lookupKey)))

        fun remember(
            contact: Contact,
            action: ContactAction,
        ) {
            scope.launch { prefs.upsert(ContactPrefEntity(contact.lookupKey, action.name)) }
        }

        private fun start(intent: Intent): Boolean =
            runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

        private class Head(
            val id: Long,
            val lookupKey: String,
            val name: String,
            val photo: String?,
            val starred: Boolean,
        )

        private fun matches(
            base: Uri,
            q: String,
            phone: Boolean,
        ): List<Head> {
            val uri = Uri.withAppendedPath(base, Uri.encode(q))
            val projection =
                if (phone) {
                    arrayOf(
                        Phone.CONTACT_ID,
                        Phone.LOOKUP_KEY,
                        Phone.DISPLAY_NAME_PRIMARY,
                        Phone.PHOTO_THUMBNAIL_URI,
                        Phone.STARRED,
                    )
                } else {
                    arrayOf(
                        Contacts._ID,
                        Contacts.LOOKUP_KEY,
                        Contacts.DISPLAY_NAME_PRIMARY,
                        Contacts.PHOTO_THUMBNAIL_URI,
                        Contacts.STARRED,
                    )
                }
            val out = ArrayList<Head>()
            runCatching {
                context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                    while (c.moveToNext() && out.size < SCAN_LIMIT) {
                        val name = c.getString(2) ?: continue
                        out += Head(c.getLong(0), c.getString(1).orEmpty(), name, c.getString(3), c.getInt(4) == 1)
                    }
                }
            }
            return out
        }

        /**
         * The system filter only matches names that start the same way, so speech spelling
         * "אישתי" never finds "אשתי". This scans names once, folding Hebrew spelling variants.
         */
        private fun sameSpelling(q: String): List<Head> {
            if (q.none { it in '\u05D0'..'\u05EA' }) return emptyList()
            val wanted = TextNormalizer.spellingKey(q)
            if (wanted.isEmpty()) return emptyList()
            val out = ArrayList<Head>()
            runCatching {
                context.contentResolver
                    .query(
                        Contacts.CONTENT_URI,
                        arrayOf(
                            Contacts._ID,
                            Contacts.LOOKUP_KEY,
                            Contacts.DISPLAY_NAME_PRIMARY,
                            Contacts.PHOTO_THUMBNAIL_URI,
                            Contacts.STARRED,
                        ),
                        null,
                        null,
                        null,
                    )?.use { c ->
                        while (c.moveToNext() && out.size < SCAN_LIMIT) {
                            val name = c.getString(2) ?: continue
                            val folded = TextNormalizer.spellingKey(name)
                            // Whole name, or the words said as the start of a word ("דני" in "דני כהן").
                            if (folded == wanted || folded.startsWith("$wanted ") || folded.contains(" $wanted")) {
                                out += Head(c.getLong(0), c.getString(1).orEmpty(), name, c.getString(3), c.getInt(4) == 1)
                            }
                        }
                    }
            }
            return out
        }

        /** Phones, nickname and messenger rows for the matched contacts, in match order. */
        private fun details(heads: List<Head>): List<Contact> {
            val mimes =
                listOf(Phone.CONTENT_ITEM_TYPE, Nickname.CONTENT_ITEM_TYPE) + Messenger.entries.map { it.mimeType }.distinct()
            val ids = heads.map { it.id }
            val selection =
                "${Data.CONTACT_ID} IN (${ids.joinToString {
                    "?"
                }}) AND ${Data.MIMETYPE} IN (${mimes.joinToString { "?" }})"
            val args = (ids.map(Long::toString) + mimes).toTypedArray()
            val phones = HashMap<Long, LinkedHashSet<String>>()
            val nicknames = HashMap<Long, String>()
            val messengers = HashMap<Long, MutableList<Pair<Int, MessengerHandle>>>()
            runCatching {
                context.contentResolver
                    .query(
                        Data.CONTENT_URI,
                        arrayOf(Data._ID, Data.CONTACT_ID, Data.MIMETYPE, Data.DATA1, Data.IS_SUPER_PRIMARY),
                        selection,
                        args,
                        null,
                    )?.use { c ->
                        while (c.moveToNext()) {
                            val contactId = c.getLong(1)
                            val value = c.getString(3)
                            when (val mime = c.getString(2)) {
                                Phone.CONTENT_ITEM_TYPE -> {
                                    value?.let {
                                        phones.getOrPut(contactId) { LinkedHashSet() } +=
                                            it
                                    }
                                }

                                Nickname.CONTENT_ITEM_TYPE -> {
                                    value?.let { nicknames[contactId] = it }
                                }

                                else -> {
                                    // Several official clients share a MIME type. Offer only installed
                                    // handlers for this exact contact row and package.
                                    Messenger.entries
                                        .filter { messenger ->
                                            messenger.mimeType == mime &&
                                                runCatching {
                                                    val uri = ContentUris.withAppendedId(Data.CONTENT_URI, c.getLong(0))
                                                    val intent =
                                                        Intent(Intent.ACTION_VIEW)
                                                            .setDataAndType(uri, mime)
                                                            .setPackage(messenger.packageName)
                                                    context.packageManager.resolveActivity(intent, 0) != null
                                                }.getOrDefault(false)
                                        }.forEach {
                                            messengers.getOrPut(contactId) { ArrayList() } +=
                                                c.getInt(4) to MessengerHandle(it, c.getLong(0))
                                        }
                                }
                            }
                        }
                    }
            }
            return heads.map { h ->
                Contact(
                    id = h.id,
                    lookupKey = h.lookupKey,
                    name = h.name,
                    nickname = nicknames[h.id],
                    phones = phones[h.id].orEmpty().distinctBy { p -> p.filter(Char::isDigit).takeLast(PHONE_TAIL) },
                    messengers =
                        messengers[h.id]
                            .orEmpty()
                            .sortedByDescending { it.first }
                            .map { it.second }
                            .distinctBy { it.messenger },
                    photoUri = h.photo,
                    starred = h.starred,
                )
            }
        }

        private companion object {
            const val MAX_RESULTS = 6
            const val SCAN_LIMIT = 40
            const val MIN_DIGITS = 3
            const val PHONE_CHARS = "+-() "
            const val PHONE_TAIL = 9
        }
    }
