package com.akshat.jarvis

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Contact data and phone numbers stay on the device and are never sent to the backend. */
data class ContactMatch(val name: String, val number: String) {
    val lastFour: String get() = number.filter(Char::isDigit).takeLast(4)
}

class ContactCallManager(private val context: Context) {
    suspend fun find(name: String): List<ContactMatch> = withContext(Dispatchers.IO) {
        require(name.length in 2..60 && name.any(Char::isLetter)) {
            "Say a contact name with at least two letters."
        }
        checkPermission(Manifest.permission.READ_CONTACTS, "Contacts")
        val uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(name))
        val projection = arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER)
        val matches = mutableListOf<ContactMatch>()
        try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow(Phone.DISPLAY_NAME)
                val numberIndex = cursor.getColumnIndexOrThrow(Phone.NUMBER)
                while (cursor.moveToNext() && matches.size < 26) {
                    val displayName = cursor.getString(nameIndex)?.trim().orEmpty()
                    val number = cursor.getString(numberIndex)?.trim().orEmpty()
                    if (displayName.isNotBlank() && number.filter(Char::isDigit).length >= 7) {
                        matches += ContactMatch(displayName, number)
                    }
                }
            }
        } catch (_: SecurityException) {
            error("Contacts access is off. Open JARVIS and grant calling access.")
        }
        val normalized = name.trim().lowercase(Locale.ROOT)
        val exact = matches.filter { it.name.lowercase(Locale.ROOT) == normalized }
        val candidates = if (exact.isNotEmpty()) exact else matches.filter {
            it.name.lowercase(Locale.ROOT).contains(normalized)
        }
        candidates.distinctBy { it.name.lowercase(Locale.ROOT) to it.number.filter(Char::isDigit) }
            .take(26)
    }

    fun placeConfirmedCall(contact: ContactMatch): String {
        checkPermission(Manifest.permission.READ_CONTACTS, "Contacts")
        checkPermission(Manifest.permission.CALL_PHONE, "Phone")
        val number = PhoneNumberUtils.normalizeNumber(contact.number)
        require(Regex("^\\+?[0-9]{7,15}$").matches(number) &&
            !PhoneNumberUtils.isEmergencyNumber(number)
        ) {
            "I can't place this call by voice."
        }
        val telecom = context.getSystemService(TelecomManager::class.java)
        try {
            telecom.placeCall(Uri.fromParts("tel", number, null), Bundle())
        } catch (_: SecurityException) {
            error("Phone access is off. Open JARVIS and grant calling access.")
        }
        return "Call requested for ${contact.name}. Check the phone's call screen."
    }

    private fun checkPermission(permission: String, label: String) {
        if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            error("$label access is off. Open JARVIS and grant calling access.")
        }
    }
}
