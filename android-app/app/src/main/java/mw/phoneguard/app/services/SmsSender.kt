package mw.phoneguard.app.services

import android.content.Context
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log
import mw.phoneguard.app.data.storage.TokenStore
import java.util.concurrent.ConcurrentHashMap

object SmsSender {
    private const val TAG = "PhoneGuardSmsSender"

    // Short burst cooldown per normalized phone key to suppress dual-trigger duplicates (e.g. Service + SnatchGuard)
    private const val SMS_BURST_COOLDOWN_MS = 15_000L
    private val lastSentTimestamps = ConcurrentHashMap<String, Long>()

    // Maximum safe single-part GSM SMS length to prevent carrier multi-part SMS duplication (e.g. TNM network)
    private const val MAX_SINGLE_SMS_LENGTH = 155

    fun sendAlertToTrustedContacts(context: Context, message: String, bypassRateLimit: Boolean = false): Boolean {
        val tokenStore = TokenStore.get(context)
        val contacts = tokenStore.getTrustedContacts()
        if (contacts.isEmpty()) {
            Log.w(TAG, "No trusted contacts configured for SMS alert")
            return false
        }

        // Deduplicate contacts by normalized phone number key
        val uniqueContacts = contacts.distinctBy { tokenStore.normalizePhoneKey(it.second) }
        if (uniqueContacts.size < contacts.size) {
            Log.d(TAG, "Filtered out ${contacts.size - uniqueContacts.size} duplicate contact entries")
        }

        var anySent = false
        for (contact in uniqueContacts) {
            val phone = contact.second
            if (phone.isNotBlank()) {
                if (!bypassRateLimit && !tokenStore.canSendSmsAlertToContact(phone)) {
                    Log.w(TAG, "Skipping SMS alert to ${contact.first} ($phone): Rate limited (1 alert per 10 mins).")
                    continue
                }

                val success = sendSingleSms(context, phone, message)
                if (success) {
                    anySent = true
                    if (!bypassRateLimit) {
                        tokenStore.recordSmsAlertSent(phone)
                    }
                }
            }
        }
        return anySent
    }

    fun sendSingleSms(context: Context, destPhone: String, message: String, targetSubId: Int? = null): Boolean {
        if (destPhone.isBlank()) return false

        val tokenStore = TokenStore.get(context)
        val phoneKey = tokenStore.normalizePhoneKey(destPhone)
        val now = System.currentTimeMillis()

        // Short burst suppression: check if an SMS was sent to this number within the burst window
        if (phoneKey.isNotBlank()) {
            val lastSent = lastSentTimestamps[phoneKey] ?: 0L
            if (now - lastSent < SMS_BURST_COOLDOWN_MS) {
                Log.w(TAG, "Skipping duplicate SMS burst to $destPhone (sent ${now - lastSent}ms ago)")
                return true
            }
        }

        // Cap message length to 155 characters to ensure single-part GSM SMS dispatch (prevents TNM multi-part splitting)
        val finalMessage = if (message.length > MAX_SINGLE_SMS_LENGTH) {
            Log.w(TAG, "Truncating long SMS (${message.length} chars) to $MAX_SINGLE_SMS_LENGTH chars to guarantee single-part delivery")
            message.take(MAX_SINGLE_SMS_LENGTH - 3) + "..."
        } else {
            message
        }

        val activeSubIds = getActiveSubscriptionIds(context)
        val subIdsToTry = if (targetSubId != null && targetSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            listOf(targetSubId)
        } else if (activeSubIds.isNotEmpty()) {
            activeSubIds
        } else {
            listOf(null)
        }

        var anySuccess = false
        for (subId in subIdsToTry) {
            try {
                val smsManager = if (subId != null && subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        context.getSystemService(SmsManager::class.java)?.createForSubscriptionId(subId)
                            ?: @Suppress("DEPRECATION") SmsManager.getSmsManagerForSubscriptionId(subId)
                    } else {
                        @Suppress("DEPRECATION")
                        SmsManager.getSmsManagerForSubscriptionId(subId)
                    }
                } else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        context.getSystemService(SmsManager::class.java) ?: @Suppress("DEPRECATION") SmsManager.getDefault()
                    } else {
                        @Suppress("DEPRECATION") SmsManager.getDefault()
                    }
                }

                if (smsManager == null) {
                    Log.e(TAG, "SmsManager unavailable for subId $subId")
                    continue
                }

                val parts = smsManager.divideMessage(finalMessage)
                if (parts != null && parts.size > 1) {
                    smsManager.sendMultipartTextMessage(destPhone, null, parts, null, null)
                } else {
                    smsManager.sendTextMessage(destPhone, null, finalMessage, null, null)
                }
                Log.i(TAG, "SMS sent to $destPhone (subId=${subId ?: "default"}): $finalMessage")
                if (phoneKey.isNotBlank()) {
                    lastSentTimestamps[phoneKey] = now
                }
                anySuccess = true
                break
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send SMS to $destPhone on subId $subId: ${e.message}", e)
            }
        }

        return anySuccess
    }

    private fun getActiveSubscriptionIds(context: Context): List<Int> {
        val list = mutableListOf<Int>()
        try {
            val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            if (sm != null) {
                @Suppress("MissingPermission")
                val activeList = sm.activeSubscriptionInfoList
                if (!activeList.isNullOrEmpty()) {
                    for (sub in activeList) {
                        if (sub.subscriptionId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                            list.add(sub.subscriptionId)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to query active subscription IDs for SMS dispatch: ${e.message}")
        }
        return list
    }
}
