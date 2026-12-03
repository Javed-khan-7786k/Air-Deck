package com.airdeck.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom

@Serializable
data class DiscoveryProbe(
    val magic: String = DISCOVERY_MAGIC,
    val controllerName: String,
    val protocolVersion: Int = ProtocolConstants.PROTOCOL_VERSION
) {
    companion object {
        const val DISCOVERY_MAGIC = "AIRDECK_DISCOVERY_V1"
    }
}

@Serializable
data class DiscoveryAnnouncement(
    val magic: String = DiscoveryProbe.DISCOVERY_MAGIC,
    val deviceId: String,
    val deviceName: String,
    val wsPort: Int,
    val protocolVersion: Int = ProtocolConstants.PROTOCOL_VERSION,
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val requiresPin: Boolean = true
)

object DiscoveryCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encodeProbe(probe: DiscoveryProbe): String = json.encodeToString(probe)
    fun decodeProbe(raw: String): Result<DiscoveryProbe> = runCatching { json.decodeFromString(raw) }

    fun encodeAnnouncement(announcement: DiscoveryAnnouncement): String = json.encodeToString(announcement)
    fun decodeAnnouncement(raw: String): Result<DiscoveryAnnouncement> = runCatching { json.decodeFromString(raw) }
}

object PairingSecurity {
    private val random = SecureRandom()

    fun generatePin(digits: Int = 6): String {
        val sb = StringBuilder(digits)
        repeat(digits) {
            sb.append(random.nextInt(10))
        }
        return sb.toString()
    }

    fun generateToken(byteCount: Int = 32): String {
        val bytes = ByteArray(byteCount)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun generateId(): String = generateToken(12)

    fun computePinProof(pin: String, nonce: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$pin:$nonce".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }
}

