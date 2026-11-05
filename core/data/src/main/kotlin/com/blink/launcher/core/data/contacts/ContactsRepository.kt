package com.blink.launcher.core.data.contacts

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Data
import androidx.core.content.ContextCompat
import com.blink.launcher.core.data.db.ContactPrefDao
import com.blink.launcher.core.data.db.ContactPrefEntity
import com.blink.launcher.core.data.di.ApplicationScope
import com.blink.launcher.core.data.settings.SettingsRepository
import com.blink.launcher.core.model.Contact
import com.blink.launcher.core.model.ContactAction
import com.blink.launcher.core.model.Messenger
import com.blink.launcher.core.model.MessengerHandle
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Contacts for search, read only with READ_CONTACTS and only while the setting is on. */
@Singleton
class ContactsRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val prefs: ContactPrefDao,
        settings: SettingsRepository,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val permissionTick = MutableStateFlow(0)

        val contacts: StateFlow<ImmutableList<Contact>> =
            combine(changes(), permissionTick, settings.settings) { _, _, s -> s.contactsInSearch && hasPermission() }
                .conflate()
                .map { enabled -> if (enabled) load() else persistentListOf() }
                .flowOn(Dispatchers.IO)
                .stateIn(scope, SharingStarted.Eagerly, persistentListOf())

        /** lookup key → last action used. */
        val lastActions: Flow<Map<String, ContactAction>> =
            prefs.observeAll().map { rows ->
                rows.mapNotNull { r -> runCatching { r.lookupKey to ContactAction.valueOf(r.lastAction) }.getOrNull() }.toMap()
            }

        fun hasPermission(): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

        fun canCallDirectly(): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

        /** Call after a permission result so the index loads without waiting for a contact change. */
        fun onPermissionChanged() {
            permissionTick.value++
        }

        fun call(number: String): Boolean {
            val action = if (canCallDirectly()) Intent.ACTION_CALL else Intent.ACTION_DIAL
            return start(Intent(action, Uri.fromParts("tel", number, null)))
        }

        fun message(number: String): Boolean = start(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)))

        fun openMessenger(handle: MessengerHandle): Boolean {
            val uri = ContentUris.withAppendedId(Data.CONTENT_URI, handle.dataId)
            return start(Intent(Intent.ACTION_VIEW).setDataAndType(uri, handle.messenger.mimeType).setPackage(handle.messenger.packageName))
        }

        fun openContact(contact: Contact): Boolean =
            start(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.getLookupUri(contact.id, contact.lookupKey)))

        fun remember(
            contact: Contact,
            action: ContactAction,
        ) {
            scope.launch { prefs.upsert(ContactPrefEntity(contact.lookupKey, action.name)) }
        }

        private fun start(intent: Intent): Boolean =
            runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

        private fun changes() =
            callbackFlow {
                val observer =
                    object : ContentObserver(Handler(Looper.getMainLooper())) {
                        override fun onChange(selfChange: Boolean) {
                            trySend(Unit)
                        }
                    }
                val registered =
                    runCatching {
                        context.contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer)
                    }.isSuccess
                send(Unit)
                awaitClose { if (registered) context.contentResolver.unregisterContentObserver(observer) }
            }

        private fun load(): ImmutableList<Contact> {
            val mimes = listOf(Phone.CONTENT_ITEM_TYPE, Nickname.CONTENT_ITEM_TYPE) + Messenger.entries.map { it.mimeType }
            val projection =
                arrayOf(Data._ID, Data.CONTACT_ID, Data.LOOKUP_KEY, Data.DISPLAY_NAME_PRIMARY, Data.MIMETYPE, Data.DATA1, Data.TIMES_USED)
            val selection = "${Data.MIMETYPE} IN (${mimes.joinToString { "?" }})"
            val builders = LinkedHashMap<Long, Builder>()
            runCatching {
                context.contentResolver.query(Data.CONTENT_URI, projection, selection, mimes.toTypedArray(), null)?.use { c ->
                    while (c.moveToNext()) {
                        val contactId = c.getLong(1)
                        val b = builders.getOrPut(contactId) { Builder(contactId, c.getString(2).orEmpty(), c.getString(3).orEmpty()) }
                        val value = c.getString(5)
                        when (val mime = c.getString(4)) {
                            Phone.CONTENT_ITEM_TYPE -> value?.let { b.phones += it }
                            Nickname.CONTENT_ITEM_TYPE -> b.nickname = value
                            else -> Messenger.entries.firstOrNull { it.mimeType == mime }?.let { b.messengers += c.getInt(6) to MessengerHandle(it, c.getLong(0)) }
                        }
                    }
                }
            }
            return builders.values
                .filter { it.name.isNotBlank() && (it.phones.isNotEmpty() || it.messengers.isNotEmpty()) }
                .map { it.build() }
                .toImmutableList()
        }

        private class Builder(
            val id: Long,
            val lookupKey: String,
            val name: String,
        ) {
            var nickname: String? = null
            val phones = LinkedHashSet<String>()
            val messengers = ArrayList<Pair<Int, MessengerHandle>>()

            fun build() =
                Contact(
                    id = id,
                    lookupKey = lookupKey,
                    name = name,
                    nickname = nickname,
                    phones = phones.distinctBy { p -> p.filter(Char::isDigit).takeLast(PHONE_TAIL) },
                    messengers = messengers.sortedByDescending { it.first }.map { it.second }.distinctBy { it.messenger },
                )
        }

        private companion object {
            const val PHONE_TAIL = 9
        }
    }
