package com.bulksms.sender.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.bulksms.sender.model.Recipient
import com.bulksms.sender.model.SimInfo

object ContactsHelper {

    fun loadDeviceContacts(context: Context): List<Recipient> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }

        val seen = HashSet<String>()
        val result = mutableListOf<Recipient>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )

        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
        )?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val phoneIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                val rawPhone = if (phoneIdx >= 0) cursor.getString(phoneIdx).orEmpty() else ""
                val normalized = PhoneUtils.normalizePhone(rawPhone)
                if (!PhoneUtils.isValidPhone(normalized)) continue
                val key = PhoneUtils.canonicalKey(normalized)
                if (seen.add(key)) {
                    result.add(Recipient(name = name, phone = normalized))
                }
            }
        }
        return result
    }

    @SuppressLint("MissingPermission")
    fun loadActiveSims(context: Context): List<SimInfo> {
        val defaultOption = SimInfo(
            subscriptionId = -1,
            slotIndex = 0,
            displayName = "Προεπιλεγμένη SIM",
            carrierName = ""
        )
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return listOf(defaultOption)
        }

        return try {
            val subManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            val list = subManager?.activeSubscriptionInfoList.orEmpty()
            if (list.isEmpty()) {
                listOf(defaultOption)
            } else {
                list.sortedBy { it.simSlotIndex }.map { info ->
                    SimInfo(
                        subscriptionId = info.subscriptionId,
                        slotIndex = info.simSlotIndex,
                        displayName = info.displayName?.toString().orEmpty(),
                        carrierName = info.carrierName?.toString().orEmpty()
                    )
                }
            }
        } catch (_: Exception) {
            listOf(defaultOption)
        }
    }
}
