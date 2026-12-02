package com.example.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

data class DevicePhoneContact(
    val displayName: String,
    val candidateHashes: List<String>
)

object ContactsMatcher {

    fun hasContactsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
    }

    /**
     * Normalizes a phone number into one or more deterministic SHA-256 hash keys:
     * - "e164_<sha256>" when country code or >= 11 digits is present
     * - "t10_<sha256>" for the last 10 digits when >= 10 digits are present
     * (or "raw_<sha256>" for 7-9 digit numbers)
     */
    fun phoneHashesForInput(rawPhone: String): List<String> {
        val trimmed = rawPhone.trim()
        val hasPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length < 7) return emptyList()

        val hashes = linkedSetOf<String>()
        if (hasPlus || digits.length >= 11) {
            val e164 = "+$digits"
            hashes.add("e164_${sha256Hex(e164)}")
        }
        if (digits.length >= 10) {
            val tail10 = digits.takeLast(10)
            hashes.add("t10_${sha256Hex(tail10)}")
        } else {
            hashes.add("raw_${sha256Hex(digits)}")
        }
        return hashes.toList()
    }

    suspend fun readDevicePhoneContacts(context: Context): List<DevicePhoneContact> = withContext(Dispatchers.IO) {
        if (!hasContactsPermission(context)) return@withContext emptyList()

        val byHash = linkedMapOf<String, String>() // preferred display name per contact
        val contacts = mutableListOf<DevicePhoneContact>()
        val seenNamesAndHashes = HashSet<String>()

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )

        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val name = if (nameCol >= 0) cursor.getString(nameCol)?.trim().orEmpty() else ""
                    val rawNumber = if (numCol >= 0) cursor.getString(numCol)?.trim().orEmpty() else ""
                    if (rawNumber.isBlank()) continue

                    val candidateHashes = phoneHashesForInput(rawNumber)
                    if (candidateHashes.isEmpty()) continue

                    val dedupKey = candidateHashes.first()
                    if (seenNamesAndHashes.add(dedupKey)) {
                        contacts.add(
                            DevicePhoneContact(
                                displayName = name.ifBlank { rawNumber },
                                candidateHashes = candidateHashes
                            )
                        )
                        candidateHashes.forEach { h -> byHash.putIfAbsent(h, name.ifBlank { rawNumber }) }
                    }
                    if (contacts.size >= 300) break
                }
            }
        } catch (_: Exception) {
        }
        contacts
    }

    private fun sha256Hex(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
