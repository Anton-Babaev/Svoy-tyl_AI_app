package ru.svoytil.agent.data

import android.content.Context
import android.provider.ContactsContract

/** Читает контакты из телефонной книги и возвращает их в виде списка словарей. */
object ContactsRepository {

    fun readContacts(context: Context): List<Map<String, Any?>> {
        val result = mutableListOf<Map<String, Any?>>()
        val resolver = context.contentResolver

        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.DISPLAY_NAME,
            ContactsContract.Contacts.HAS_PHONE_NUMBER,
        )

        resolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            projection,
            null,
            null,
            ContactsContract.Contacts.DISPLAY_NAME + " ASC",
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME)
            val hasPhoneIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.HAS_PHONE_NUMBER)

            while (cursor.moveToNext()) {
                val id = cursor.getString(idIdx)
                val name = cursor.getString(nameIdx) ?: ""
                val hasPhone = cursor.getInt(hasPhoneIdx) > 0

                val phones = mutableListOf<String>()
                if (hasPhone) {
                    resolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                        "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                        arrayOf(id),
                        null,
                    )?.use { p ->
                        val numIdx = p.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                        while (p.moveToNext()) {
                            p.getString(numIdx)?.let { phones.add(it) }
                        }
                    }
                }

                result.add(mapOf("name" to name, "phones" to phones))
            }
        }
        return result
    }
}
