package mw.phoneguard.services

import mw.phoneguard.db.Devices
import mw.phoneguard.db.Users
import mw.phoneguard.models.DeviceSummary
import mw.phoneguard.models.RegisterDeviceRequest
import org.jetbrains.exposed.dao.id.EntityID
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.LocalDateTime
import java.util.UUID


import mw.phoneguard.db.Events
import mw.phoneguard.models.EventSummary
import mw.phoneguard.models.HeartbeatRequest
import mw.phoneguard.models.PostEventRequest
import org.jetbrains.exposed.sql.update

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import mw.phoneguard.db.Commands
import mw.phoneguard.models.DeviceCommand

import mw.phoneguard.models.CommandSummary
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.selectAll

class DeviceService {

    fun registerForUser(userId: String, req: RegisterDeviceRequest): DeviceSummary? {
        if (req.deviceName.isBlank()) return null

        return transaction {
            val ownerUuid = try {
                UUID.fromString(userId)
            } catch (e: IllegalArgumentException) {
                return@transaction null
            }

            val existing = Devices.selectAll().where { (Devices.userId eq ownerUuid) and (Devices.deviceName eq req.deviceName) }.firstOrNull()
            if (existing != null) {
                val existingId = existing[Devices.id].value
                Devices.update({ Devices.id eq existingId }) {
                    it[model] = req.model
                    if (!req.imei1.isNullOrBlank()) it[imei1] = req.imei1
                    if (!req.imei2.isNullOrBlank()) it[imei2] = req.imei2
                }
                return@transaction DeviceSummary(
                    id = existingId.toString(),
                    deviceName = req.deviceName,
                    model = req.model,
                    status = existing[Devices.status],
                    lastSeen = existing[Devices.lastSeen]?.toString(),
                    lastBattery = existing[Devices.lastBattery]
                )
            }

            val newId = UUID.randomUUID()
            val now = LocalDateTime.now()

            Devices.insert {
                it[id] = newId
                it[Devices.userId] = EntityID(ownerUuid, Users)
                it[deviceName] = req.deviceName
                it[model] = req.model
                it[imei1] = req.imei1
                it[imei2] = req.imei2
                it[status] = "active"
                it[createdAt] = now
            }

            DeviceSummary(
                id = newId.toString(),
                deviceName = req.deviceName,
                model = req.model,
                status = "active",
                lastSeen = null,
                lastBattery = null
            )
        }
    }

    fun listForUser(userId: String): List<DeviceSummary> {
        return transaction {
            val ownerUuid = try {
                UUID.fromString(userId)
            } catch (e: IllegalArgumentException) {
                return@transaction emptyList()
            }

            Devices
                .selectAll()
                .where { Devices.userId eq ownerUuid }
                .map { row ->
                    DeviceSummary(
                        id = row[Devices.id].value.toString(),
                        deviceName = row[Devices.deviceName],
                        model = row[Devices.model],
                        status = row[Devices.status],
                        lastSeen = row[Devices.lastSeen]?.toString(),
                        lastBattery = row[Devices.lastBattery]
                    )
                }
        }
    }

    fun existsForUser(userId: String, deviceId: String): Boolean {
        return transaction {
            val ownerUuid = try {
                UUID.fromString(userId)
            } catch (e: Exception) {
                return@transaction false
            }
            val deviceUuid = try {
                UUID.fromString(deviceId)
            } catch (e: Exception) {
                return@transaction false
            }

            Devices
                .selectAll()
                .where { (Devices.id eq deviceUuid) and (Devices.userId eq ownerUuid) }
                .any()
        }
    }


    fun postEvent(deviceId: String, req: PostEventRequest, emailService: EmailService? = null): EventSummary? {
        return transaction {
            val deviceUuid = try {
                UUID.fromString(deviceId)
            } catch (e: Exception) {
                return@transaction null
            }

            // Verify device exists before inserting event to prevent foreign key constraint failure
            val deviceExists = Devices.selectAll().where { Devices.id eq deviceUuid }.any()
            if (!deviceExists) return@transaction null

            // Compute a simple threat level using the rule-based scoring from spec Section 8.2.
            // We'll move this into a dedicated ThreatScorer later.
            val threatLevel = computeThreatLevel(req.type)

            val newId = UUID.randomUUID()
            val now = LocalDateTime.now()

            Events.insert {
                it[id] = newId
                it[Events.deviceId] = EntityID(deviceUuid, Devices)
                it[clientSeq] = req.clientSeq
                it[type] = req.type
                it[timestamp] = req.timestamp
                it[lat] = req.lat
                it[lng] = req.lng
                it[accuracy] = req.accuracy
                it[battery] = req.battery
                it[captureStatus] = req.captureStatus
                it[photoSha256] = req.photoSha256
                it[videoSha256] = req.videoSha256
                it[photoBase64] = req.photoBase64
                it[Events.threatLevel] = threatLevel
                it[createdAt] = now
            }

            var ownerEmail: String? = null
            var deviceName = "Android Device"
            var deviceImei1: String? = req.imei1
            var deviceImei2: String? = req.imei2
            try {
                val deviceRow = Devices.selectAll().where { Devices.id eq deviceUuid }.singleOrNull()
                if (deviceRow != null) {
                    deviceName = deviceRow[Devices.deviceName]
                    if (deviceImei1.isNullOrBlank()) deviceImei1 = deviceRow[Devices.imei1]
                    if (deviceImei2.isNullOrBlank()) deviceImei2 = deviceRow[Devices.imei2]
                    val ownerUserId = deviceRow[Devices.userId].value
                    val userRow = Users.selectAll().where { Users.id eq ownerUserId }.singleOrNull()
                    ownerEmail = userRow?.get(Users.email)
                }
            } catch (e: Exception) {
                println("[BACKEND DEVICE/USER LOOKUP ERROR] ${e.message}")
            }

            if (req.type == "sim_change") {
                try {
                    val deviceRow = Devices.selectAll().where { Devices.id eq deviceUuid }.singleOrNull()
                    val ownerUserId = deviceRow?.get(Devices.userId)?.value
                    if (ownerUserId != null) {
                        val contacts = mw.phoneguard.db.TrustedContacts
                            .selectAll()
                            .where { mw.phoneguard.db.TrustedContacts.userId eq ownerUserId }
                            .toList()
                        for (contact in contacts) {
                            val cName = contact[mw.phoneguard.db.TrustedContacts.name]
                            val cPhone = contact[mw.phoneguard.db.TrustedContacts.phone]
                            println("[BACKEND SMS ALERT] SIM Change detected on device $deviceId! Backend sending SMS alert to trusted contact '$cName' ($cPhone)")
                        }
                    }
                } catch (e: Exception) {
                    println("[BACKEND SMS ALERT ERROR] Failed to send SMS alert to trusted contacts: ${e.message}")
                }
            }

            if (emailService != null && ownerEmail != null) {
                val shouldSendEmail = req.silentEmailAlert == true || (req.silentEmailAlert == null && req.type in setOf("sim_change", "snatch", "wrong_pin", "tamper"))
                if (shouldSendEmail) {
                    val emailTo = ownerEmail
                    val dName = deviceName
                    val finalImei1 = deviceImei1
                    val finalImei2 = deviceImei2
                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            emailService.sendSecurityAlert(
                                to = emailTo,
                                deviceName = dName,
                                eventType = req.type,
                                timestamp = req.timestamp,
                                lat = req.lat,
                                lng = req.lng,
                                imei1 = finalImei1,
                                imei2 = finalImei2
                            )
                        } catch (e: Exception) {
                            println("[BACKEND EMAIL ALERT ERROR] Failed sending alert email to $emailTo: ${e.message}")
                        }
                    }
                }
            }

            EventSummary(
                id = newId.toString(),
                type = req.type,
                timestamp = req.timestamp,
                receivedAt = now.toString(),
                lat = req.lat,
                lng = req.lng,
                accuracy = req.accuracy,
                battery = req.battery,
                captureStatus = req.captureStatus,
                photoSha256 = req.photoSha256,
                videoSha256 = req.videoSha256,
                photoBase64 = req.photoBase64,
                threatLevel = threatLevel
            )
        }
    }

    fun recordHeartbeat(deviceId: String, req: HeartbeatRequest): Boolean {
        return transaction {
            val deviceUuid = try {
                UUID.fromString(deviceId)
            } catch (e: Exception) {
                return@transaction false
            }

            val updated = Devices.update({ Devices.id eq deviceUuid }) {
                it[lastBattery] = req.battery
                it[lastLat] = req.lat
                it[lastLng] = req.lng
                it[lastSeen] = LocalDateTime.now()
                it[alertModeActive] = req.alertModeActive
            }

            updated > 0
        }
    }

    private fun computeThreatLevel(type: String): String {
        return when (type) {
            "sim_change" -> "High"
            "snatch" -> "High"
            "tamper" -> "High"
            "wrong_pin" -> "Medium"
            "restart" -> "Low"
            else -> "Low"
        }
    }


    fun pendingCommands(deviceId: String): List<DeviceCommand> {
        return transaction {
            val deviceUuid = try {
                UUID.fromString(deviceId)
            } catch (e: Exception) {
                return@transaction emptyList()
            }

            Commands
                .selectAll()
                .where { (Commands.deviceId eq deviceUuid) and (Commands.deliveredAt eq null) }
                .orderBy(Commands.createdAt)
                .map { row ->
                    DeviceCommand(
                        id = row[Commands.id].value.toString(),
                        command = row[Commands.command],
                        payload = row[Commands.payload],
                        createdAt = row[Commands.createdAt].toString(),
                        expiresAt = row[Commands.expiresAt]?.toString()
                    )
                }
        }
    }


    fun listEventsForOwner(userId: String, deviceId: String, limit: Int = 50): List<EventSummary>? {
        return transaction {
            val ownerUuid = try {
                UUID.fromString(userId)
            } catch (e: Exception) {
                return@transaction null
            }
            val deviceUuid = try {
                UUID.fromString(deviceId)
            } catch (e: Exception) {
                return@transaction null
            }

            // Verify ownership first
            val owns = Devices
                .selectAll()
                .where { (Devices.id eq deviceUuid) and (Devices.userId eq ownerUuid) }
                .any()
            if (!owns) return@transaction null

            Events
                .selectAll()
                .where { Events.deviceId eq deviceUuid }
                .orderBy(Events.timestamp to SortOrder.DESC)
                .limit(limit)
                .map { row ->
                    EventSummary(
                        id = row[Events.id].value.toString(),
                        type = row[Events.type],
                        timestamp = row[Events.timestamp],
                        receivedAt = row[Events.createdAt].toString(),
                        lat = row[Events.lat],
                        lng = row[Events.lng],
                        accuracy = row[Events.accuracy],
                        battery = row[Events.battery],
                        captureStatus = row[Events.captureStatus],
                        photoSha256 = row[Events.photoSha256],
                        videoSha256 = row[Events.videoSha256],
                        photoBase64 = row[Events.photoBase64],
                        threatLevel = row[Events.threatLevel]
                    )
                }
        }
    }

// ---------- Commands ----------

    fun createCommand(
        userId: String,
        deviceId: String,
        command: String,
        payload: String?,
        expiresInSeconds: Long?
    ): CommandSummary? {
        val validCommands = setOf(
            "LOCK", "ALARM", "MESSAGE", "LOCATE",
            "LIVE_TRACK", "ALERT_MODE", "LOST_MODE", "WIPE"
        )
        if (command !in validCommands) return null

        return transaction {
            val ownerUuid = try {
                UUID.fromString(userId)
            } catch (e: Exception) {
                return@transaction null
            }
            val deviceUuid = try {
                UUID.fromString(deviceId)
            } catch (e: Exception) {
                return@transaction null
            }

            // Owner must own the device
            val owns = Devices
                .selectAll()
                .where { (Devices.id eq deviceUuid) and (Devices.userId eq ownerUuid) }
                .any()
            if (!owns) return@transaction null

            val newId = UUID.randomUUID()
            val now = LocalDateTime.now()
            val expiresAt = now.plusSeconds(expiresInSeconds ?: (24L * 3600L))

            Commands.insert {
                it[id] = newId
                it[Commands.deviceId] = EntityID(deviceUuid, Devices)
                it[Commands.userId] = EntityID(ownerUuid, Users)
                it[Commands.command] = command
                it[Commands.payload] = payload
                it[createdAt] = now
                it[this.expiresAt] = expiresAt
            }

            CommandSummary(
                id = newId.toString(),
                command = command,
                payload = payload,
                createdAt = now.toString(),
                expiresAt = expiresAt.toString(),
                deliveredAt = null,
                executedAt = null,
                error = null,
                status = "queued"
            )
        }
    }

    fun listCommandsForOwner(userId: String, deviceId: String, limit: Int = 50): List<CommandSummary>? {
        return transaction {
            val ownerUuid = try {
                UUID.fromString(userId)
            } catch (e: Exception) {
                return@transaction null
            }
            val deviceUuid = try {
                UUID.fromString(deviceId)
            } catch (e: Exception) {
                return@transaction null
            }

            val owns = Devices
                .selectAll()
                .where { (Devices.id eq deviceUuid) and (Devices.userId eq ownerUuid) }
                .any()
            if (!owns) return@transaction null

            Commands
                .selectAll()
                .where { Commands.deviceId eq deviceUuid }
                .orderBy(Commands.createdAt to SortOrder.DESC)
                .limit(limit)
                .map { row ->
                    val delivered = row[Commands.deliveredAt]
                    val executed = row[Commands.executedAt]
                    val error = row[Commands.error]
                    val expiresAt = row[Commands.expiresAt]
                    val now = LocalDateTime.now()

                    val status = when {
                        error != null -> "failed"
                        executed != null -> "executed"
                        delivered != null -> "delivered"
                        expiresAt != null && expiresAt.isBefore(now) -> "expired"
                        else -> "queued"
                    }

                    CommandSummary(
                        id = row[Commands.id].value.toString(),
                        command = row[Commands.command],
                        payload = row[Commands.payload],
                        createdAt = row[Commands.createdAt].toString(),
                        expiresAt = expiresAt?.toString(),
                        deliveredAt = delivered?.toString(),
                        executedAt = executed?.toString(),
                        error = error,
                        status = status
                    )
                }
        }
    }

    fun updateCommandStatus(
        deviceId: String,
        commandId: String,
        status: String,
        error: String?
    ): Boolean {
        return transaction {
            val deviceUuid = try {
                UUID.fromString(deviceId)
            } catch (e: Exception) {
                return@transaction false
            }
            val commandUuid = try {
                UUID.fromString(commandId)
            } catch (e: Exception) {
                return@transaction false
            }

            // Verify the command belongs to this device
            val command = Commands
                .selectAll()
                .where { (Commands.id eq commandUuid) and (Commands.deviceId eq deviceUuid) }
                .firstOrNull()
                ?: return@transaction false
            val deliveredAt = command[Commands.deliveredAt]

            val now = LocalDateTime.now()

            val updated = Commands.update({
                (Commands.id eq commandUuid) and (Commands.deviceId eq deviceUuid)
            }) {
                when (status) {
                    "delivered" -> it[Commands.deliveredAt] = now
                    "executed" -> {
                        it[Commands.deliveredAt] = deliveredAt ?: now
                        it[executedAt] = now
                    }

                    "failed" -> {
                        it[Commands.deliveredAt] = deliveredAt ?: now
                        it[Commands.error] = error ?: "unknown"
                    }
                }
            }

            updated > 0
        }
    }


}
