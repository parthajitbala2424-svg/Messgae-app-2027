package com.example.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DevicePhoneContact(
    val displayName: String,
    val phoneNumber: String,
    val normalizedDigits: String,
    val matchedUser: UserProfile? = null
)

object ContactBookSyncHelper {

    fun hasReadContactsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun normalizePhoneDigits(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length > 10) digits.takeLast(10) else digits
    }

    suspend fun syncAndMatchContacts(
        context: Context,
        registeredUsers: List<UserProfile>
    ): List<DevicePhoneContact> = withContext(Dispatchers.IO) {
        if (!hasReadContactsPermission(context)) return@withContext emptyList()

        val usersByDigits = registeredUsers.mapNotNull { u ->
            val key = normalizePhoneDigits(u.phoneNumber)
            if (key.length >= 7) key to u else null
        }.toMap()

        val seenKeys = mutableSetOf<String>()
        val result = mutableListOf<DevicePhoneContact>()

        try {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && result.size < 250) {
                    val name = if (nameCol >= 0) cursor.getString(nameCol)?.trim().orEmpty() else ""
                    val rawNum = if (numCol >= 0) cursor.getString(numCol)?.trim().orEmpty() else ""
                    val normalized = normalizePhoneDigits(rawNum)
                    if (normalized.length >= 7 && seenKeys.add(normalized)) {
                        result += DevicePhoneContact(
                            displayName = name.ifBlank { rawNum },
                            phoneNumber = rawNum,
                            normalizedDigits = normalized,
                            matchedUser = usersByDigits[normalized]
                        )
                    }
                }
            }
        } catch (_: Throwable) {
        }

        result.sortedWith(compareByDescending<DevicePhoneContact> { it.matchedUser != null }.thenBy { it.displayName })
    }
}
