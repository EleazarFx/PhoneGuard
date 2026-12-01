package mw.phoneguard.app.data.models

import kotlinx.serialization.Serializable

@Serializable
data class PostEventRequest(
    val type: String,
    val timestamp: Long,
    val lat: Double? = null,
    val lng: Double? = null,
    val accuracy: Double? = null,
    val battery: Int? = null,
    val captureStatus: String? = null,
    val photoSha256: String? = null,
    val videoSha256: String? = null,
    val photoBase64: String? = null,
    val clientSeq: Long? = null,
    val silentEmailAlert: Boolean? = null,
    val imei1: String? = null,
    val imei2: String? = null
)