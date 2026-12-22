package com.zirakusa.redes.data

import java.io.ByteArrayOutputStream
import java.math.BigInteger

/** What a device seems to be. [key] is for MCP. */
enum class DeviceKind(val key: String) {
    ROUTER("router"), PHONE("phone"), TABLET("tablet"), COMPUTER("computer"), PRINTER("printer"), SCANNER("scanner"),
    TV("tv"), SPEAKER("speaker"), CAMERA("camera"), CONSOLE("console"), HOME("smart_home"), STORAGE("storage"),
    REDES("redes"), UNKNOWN("unknown")
}

/** Where a name or a kind came from. [key] is for MCP. */
enum class Source(val key: String) { DNS("dns"), MDNS("mdns"), SSDP("ssdp"), NETBIOS("netbios"), SNMP("snmp") }

/**
 * One thing a device said about itself on the local network: its [name], what it may be, and a [detail] («_ipp._tcp :631»,
 * «HP · LaserJet M110w»). Only in memory, never the device's hardware address.
 */
data class LanHint(val ip: String, val source: Source, val name: String = "", val kind: DeviceKind? = null, val detail: String = "")

/** Text from a device on the network, made safe to show: no control characters, trimmed, at most [max] long. */
internal fun clean(s: String, max: Int = 60) = s.filter { it >= ' ' && it != '\u007f' }.trim().take(max)

/** mDNS (Bonjour / NsdManager): the service types asked and what each one says about the device. */
object Mdns {
    const val REDES = "_redes-speed._tcp"
    val TYPES = linkedMapOf(
        "_airplay._tcp" to DeviceKind.TV, "_raop._tcp" to DeviceKind.SPEAKER, "_companion-link._tcp" to DeviceKind.PHONE,
        "_googlecast._tcp" to DeviceKind.TV, "_home-assistant._tcp" to DeviceKind.HOME, "_hap._tcp" to DeviceKind.HOME,
        "_ipp._tcp" to DeviceKind.PRINTER, "_ipps._tcp" to DeviceKind.PRINTER, "_pdl-datastream._tcp" to DeviceKind.PRINTER,
        "_printer._tcp" to DeviceKind.PRINTER, "_uscan._tcp" to DeviceKind.SCANNER, "_scanner._tcp" to DeviceKind.SCANNER,
        "_smb._tcp" to DeviceKind.STORAGE, "_workstation._tcp" to DeviceKind.COMPUTER, "_spotify-connect._tcp" to DeviceKind.SPEAKER,
        REDES to DeviceKind.REDES,
    )
    /** «_ipp._tcp.» or «_ipp._tcp.local.» as Android gives it → «_ipp._tcp». */
    fun type(t: String) = t.trim().trimEnd('.').removeSuffix(".local").trimEnd('.')
    fun kind(t: String) = TYPES[type(t)]
    fun hint(ip: String, type: String, name: String, port: Int) =
        LanHint(ip, Source.MDNS, clean(name), kind(type), "${type(type)}" + if (port > 0) " :$port" else "")
}

/** SSDP / UPnP: the search sent to 239.255.255.250:1900 and the answers read. */
object Ssdp {
    const val GROUP = "239.255.255.250"
    const val PORT = 1900
    val SEARCH = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\nST: ssdp:all\r\n\r\n"

    /** The headers of an answer (names in lower case), or null when it is not an HTTP 200 answer. */
    fun headers(answer: String): Map<String, String>? {
        val lines = answer.split("\r\n", "\n")
        if (lines.isEmpty() || !lines[0].startsWith("HTTP/1.1 200", true)) return null
        return lines.drop(1).mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.substring(0, it).trim().lowercase() to l.substring(it + 1).trim() } }.toMap()
    }

    /**
     * The description URL of an answer, only when it is plain http to a private IPv4 of the phone's own /24 (written as
     * four numbers, no user, no name to look up). Anything else is never fetched.
     */
    fun safeLocation(location: String?, own: String): String? {
        val l = location?.trim() ?: return null
        if (!l.startsWith("http://") || l.length > 200) return null
        val rest = l.removePrefix("http://")
        val hostPort = rest.substringBefore('/')
        if ('@' in hostPort) return null
        val host = hostPort.substringBefore(':')
        val port = hostPort.substringAfter(':', "").ifEmpty { "80" }
        if (!port.all(Char::isDigit) || port.length > 5 || port.toInt() !in 1..65535) return null
        return l.takeIf { Lan.sameNet(host, own) }
    }

    fun host(location: String) = location.removePrefix("http://").substringBefore('/').substringBefore(':')
}

/** What a UPnP description says of its device. */
data class UpnpInfo(val name: String, val maker: String, val model: String, val type: String) {
    val kind: DeviceKind? get() = when {
        "InternetGatewayDevice" in type || "WANDevice" in type || "WFADevice" in type -> DeviceKind.ROUTER
        "Printer" in type -> DeviceKind.PRINTER
        "MediaRenderer" in type -> DeviceKind.TV
        "MediaServer" in type -> DeviceKind.STORAGE
        "Camera" in type || "DigitalSecurityCamera" in type -> DeviceKind.CAMERA
        else -> null
    }

    companion object {
        /** The first device of a description (friendlyName, manufacturer, modelName and deviceType); null when it has none. */
        fun parse(xml: String): UpnpInfo? {
            fun tag(t: String): String {
                val a = xml.indexOf("<$t>"); if (a < 0) return ""
                val b = xml.indexOf("</$t>", a); if (b < 0) return ""
                return clean(unescape(xml.substring(a + t.length + 2, b)))
            }
            val info = UpnpInfo(tag("friendlyName"), tag("manufacturer"), tag("modelName"), tag("deviceType"))
            return info.takeIf { it.name.isNotEmpty() || it.model.isNotEmpty() }
        }
        private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
    }
}

/** NetBIOS name service (UDP 137): the node status question and its answer (the computer's name and workgroup). */
object NetBios {
    const val PORT = 137

    /** «Node status» for the name «*», with [id] as its transaction id. */
    fun query(id: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(id shr 8 and 0xFF); out.write(id and 0xFF)
        out.write(byteArrayOf(0, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        out.write(0x20)
        val name = ByteArray(16).also { it[0] = '*'.code.toByte() }
        name.forEach { b -> val v = b.toInt() and 0xFF; out.write('A'.code + (v shr 4)); out.write('A'.code + (v and 0x0F)) }
        out.write(0)
        out.write(byteArrayOf(0, 0x21, 0, 1))
        return out.toByteArray()
    }

    /** The computer's name and its workgroup from an answer to [query] with the same [id]; null when it is not one. */
    fun parse(b: ByteArray, id: Int): Pair<String, String>? = runCatching {
        fun u8(i: Int) = b[i].toInt() and 0xFF
        if (b.size < 57 || (u8(0) shl 8 or u8(1)) != id || u8(2) and 0x80 == 0) return null
        var i = 12
        // The answer's name: a pointer (2 bytes) or labels up to a zero.
        if (u8(i) and 0xC0 == 0xC0) i += 2 else { while (u8(i) != 0) i += u8(i) + 1; i++ }
        if ((u8(i) shl 8 or u8(i + 1)) != 0x21) return null
        i += 10 // type, class, time to live, data length
        val count = u8(i); i++
        var name = ""; var group = ""
        repeat(count) {
            if (i + 18 > b.size) return@repeat
            val n = String(b, i, 15, Charsets.ISO_8859_1).trim()
            val suffix = u8(i + 15)
            val isGroup = u8(i + 16) and 0x80 != 0
            if (suffix == 0 && !isGroup && name.isEmpty()) name = n
            if (suffix == 0 && isGroup && group.isEmpty()) group = n
            i += 18
        }
        (clean(name, 15) to clean(group, 15)).takeIf { it.first.isNotEmpty() }
    }.getOrNull()
}

/**
 * SNMP v2c, read only: one GET of the system's name (1.3.6.1.2.1.1.5.0, sysName) with the public read community. Never
 * a SET, never another community: if the device does not answer that, nothing else is tried.
 */
object Snmp {
    const val PORT = 161
    private val SYS_NAME = byteArrayOf(0x2B, 6, 1, 2, 1, 1, 5, 0)

    private fun tlv(tag: Int, body: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        write(tag)
        if (body.size < 128) write(body.size) else { write(0x82); write(body.size shr 8); write(body.size and 0xFF) }
        write(body)
    }.toByteArray()
    private fun int(v: Int) = tlv(0x02, BigInteger.valueOf(v.toLong()).toByteArray())

    fun getSysName(id: Int): ByteArray = tlv(0x30, int(1) + tlv(0x04, "public".toByteArray()) +
        tlv(0xA0, int(id) + int(0) + int(0) + tlv(0x30, tlv(0x30, tlv(0x06, SYS_NAME) + tlv(0x05, ByteArray(0))))))

    /** A BER item: its tag and where its body is. */
    private class Item(val tag: Int, val start: Int, val end: Int)

    private fun read(b: ByteArray, at: Int): Item {
        val tag = b[at].toInt() and 0xFF
        var i = at + 1
        var len = b[i].toInt() and 0xFF; i++
        if (len and 0x80 != 0) {
            val n = len and 0x7F
            require(n in 1..2)
            len = 0; repeat(n) { len = len shl 8 or (b[i].toInt() and 0xFF); i++ }
        }
        require(i + len <= b.size)
        return Item(tag, i, i + len)
    }

    private fun children(b: ByteArray, parent: Item): List<Item> {
        val list = ArrayList<Item>(); var i = parent.start
        while (i < parent.end) { val it = read(b, i); list += it; i = it.end }
        return list
    }

    /** The name in an answer to [getSysName] with the same [id]; null for an error, another id or no such value. */
    fun parse(b: ByteArray, id: Int): String? = runCatching {
        val msg = read(b, 0); require(msg.tag == 0x30)
        val top = children(b, msg); require(top.size == 3)
        val pdu = top[2]; require(pdu.tag == 0xA2)
        val parts = children(b, pdu); require(parts.size == 4)
        val gotId = BigInteger(b.copyOfRange(parts[0].start, parts[0].end)).toInt()
        val error = BigInteger(b.copyOfRange(parts[1].start, parts[1].end)).toInt()
        if (gotId != id || error != 0) return null
        val bind = children(b, children(b, parts[3]).first())
        val oid = b.copyOfRange(bind[0].start, bind[0].end)
        if (!oid.contentEquals(SYS_NAME) || bind[1].tag != 0x04) return null
        clean(String(b, bind[1].start, bind[1].end - bind[1].start, Charsets.UTF_8)).takeIf { it.isNotEmpty() }
    }.getOrNull()
}

/** A guess of the kind from the words of a name («iPhone de Ana» → phone). */
object KindGuess {
    private val words = listOf(
        DeviceKind.TABLET to listOf("ipad", "tablet", "galaxy tab", "lenovo tab", "kindle", "fire hd"),
        DeviceKind.PHONE to listOf("iphone", "android", "galaxy", "pixel", "redmi", "xiaomi", "moto", "huawei", "oneplus", "oppo", "vivo", "realme"),
        DeviceKind.COMPUTER to listOf("macbook", "imac", "desktop-", "laptop-", "pc-", "thinkpad", "windows", "linux", "ubuntu", "raspberry"),
        DeviceKind.PRINTER to listOf("printer", "impresora", "laserjet", "deskjet", "officejet", "epson", "brother", "canon", "kyocera"),
        DeviceKind.TV to listOf("chromecast", "smart tv", "bravia", "roku", "fire tv", "apple tv", "android tv", "[tv]", " tv"),
        DeviceKind.SPEAKER to listOf("echo", "homepod", "sonos", "alexa", "nest audio", "nest mini", "google home", "speaker", "parlante"),
        DeviceKind.CONSOLE to listOf("playstation", "xbox", "nintendo", "switch"),
        DeviceKind.CAMERA to listOf("camera", "cámara", "ipcam", "hikvision", "dahua", "ezviz", "wyze"),
        DeviceKind.STORAGE to listOf("nas", "synology", "qnap", "diskstation"),
        DeviceKind.ROUTER to listOf("router", "gateway", "access point", "repeater", "mesh", "tp-link", "archer", "deco", "mikrotik"),
    )
    fun of(name: String): DeviceKind? {
        val n = " " + name.lowercase() + " "
        return words.firstOrNull { (_, w) -> w.any { it in n } }?.first
    }
}
