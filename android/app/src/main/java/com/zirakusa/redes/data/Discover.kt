package com.zirakusa.redes.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** What a device on your network is: the router («Portal»), this phone («Yo») or anything else («Genérico»). [key] is for MCP. */
enum class Role(val key: String) { GATEWAY("gateway"), ME("me"), OTHER("other") }

/**
 * A device that answered on your own network. [name] is its best name (what it calls itself over mDNS, UPnP, NetBIOS or
 * SNMP, else the router's DNS); [kind] what it seems to be; [hints] everything it said, by source.
 */
data class Device(val ip: String, val role: Role, val name: String = "", val kind: DeviceKind = DeviceKind.UNKNOWN,
    val hints: List<LanHint> = emptyList()) {
    val sources: Set<Source> get() = hints.map { it.source }.toSet()
    /** Another phone with Redes waiting for a test on «Entre dispositivos» (it offers [Mdns.REDES]). */
    val redes: Boolean get() = hints.any { it.kind == DeviceKind.REDES }
}

/**
 * The other ways a device says who it is on the local network (the app: mDNS with NsdManager, an SSDP search, NetBIOS
 * and SNMP questions to one address of the /24; tests: fakes). Every answer from outside the /24 is dropped.
 */
interface LanVoices {
    /** mDNS services of the usual types heard for [ms] (all at once). */
    suspend fun mdns(ms: Long): List<LanHint> = emptyList()
    /** SSDP answers for [ms], each with its UPnP description when it is on the /24. */
    suspend fun ssdp(own: String, ms: Long): List<LanHint> = emptyList()
    /** The NetBIOS name of [ip], if it answers. */
    suspend fun netbios(ip: String): LanHint? = null
    /** SNMP sysName of [ip] with the public read community, if it answers. */
    suspend fun snmp(ip: String): LanHint? = null
}

/** How the devices are listed: by address, or by role and then name. */
enum class DeviceSort { IP, NAME }

/** Asks the local network, one address at a time (the app: a short knock that never leaves the network; tests: a fake). */
interface Reach {
    suspend fun alive(ip: String): Boolean
    /** Its name from the local DNS (only asked when the DNS is on the local network), or "". */
    suspend fun name(ip: String): String
}

/** «Descubrir › Wi‑Fi»: pure labelling and sorting, and the look over the /24 of the phone's address. */
object Devices {
    /** «Samsung SM-A546E», «Pixel 8» (when the model already starts with the maker, it is not repeated). */
    fun model(maker: String, model: String): String {
        val m = maker.trim().replaceFirstChar { it.uppercase() }; val n = model.trim()
        return when { n.isEmpty() -> m.ifEmpty { "Android" }; m.isEmpty() || n.startsWith(m, true) || n.startsWith("Pixel") -> n; else -> "$m $n" }
    }

    fun role(ip: String, gateway: String, own: String) = when (ip) { gateway -> Role.GATEWAY; own -> Role.ME; else -> Role.OTHER }

    fun sort(list: List<Device>, by: DeviceSort): List<Device> = when (by) {
        DeviceSort.IP -> list.sortedBy { Lan.order(it.ip) }
        DeviceSort.NAME -> list.sortedWith(compareBy<Device> { it.role.ordinal }.thenBy { it.name.isBlank() }.thenBy { it.name.lowercase() }.thenBy { Lan.order(it.ip) })
    }

    /** Only on Wi‑Fi or cable with a private IPv4, and names only when every DNS server is local (no lookup goes out). */
    fun canLook(s: Status) = (s.link == Link.WIFI || s.link == Link.ETHERNET) && Lan.hosts(s.addresses.firstOrNull { Lan.parts(it) != null }.orEmpty()).isNotEmpty()
    fun canName(s: Status) = s.dns.isNotEmpty() && s.dns.all(Lan::isLocal) && s.privateDns.isBlank()

    /**
     * Joins what each device said into its row: every hint of the /24 goes to its address (a device that only spoke
     * mDNS or SSDP is added too); the name is the first of mDNS, UPnP, NetBIOS, SNMP and DNS; the kind the first that
     * says one (the router is always [DeviceKind.ROUTER]).
     */
    fun merge(found: List<Device>, hints: List<LanHint>, s: Status): List<Device> {
        val own = Lan.own(s) ?: return found
        val mine = hints.filter { Lan.sameNet(it.ip, own) }.distinct()
        val byIp = found.associateBy { it.ip }.toMutableMap()
        mine.map { it.ip }.distinct().forEach { ip -> if (ip !in byIp) byIp[ip] = Device(ip, role(ip, s.gateway, own)) }
        val order = listOf(Source.MDNS, Source.SSDP, Source.NETBIOS, Source.SNMP, Source.DNS)
        return byIp.values.map { d ->
            val all = (d.hints + mine.filter { it.ip == d.ip }).distinct()
            val name = order.firstNotNullOfOrNull { src -> all.firstOrNull { it.source == src && it.name.isNotBlank() }?.name } ?: d.name
            val kind = when (d.role) {
                Role.GATEWAY -> DeviceKind.ROUTER
                Role.ME -> DeviceKind.PHONE
                Role.OTHER -> all.firstNotNullOfOrNull { it.kind }?.takeIf { it != DeviceKind.UNKNOWN }
                    ?: KindGuess.of(name) ?: all.firstNotNullOfOrNull { KindGuess.of(it.name) } ?: DeviceKind.UNKNOWN
            }
            d.copy(name = name.take(60), kind = if (all.any { it.kind == DeviceKind.REDES } && d.role == Role.OTHER) DeviceKind.PHONE else kind, hints = all)
        }.let { sort(it, DeviceSort.IP) }
    }

    /**
     * «Buscar»: the knocks over the /24 ([look]) while mDNS and SSDP listen, then NetBIOS and SNMP to each device that
     * answered ([PARALLEL_ASK] at a time), all joined by [merge]. [found] counts the addresses knocked.
     */
    suspend fun lookAll(s: Status, reach: Reach, voices: LanVoices, listenMs: Long = 4_000, found: (Int) -> Unit = {}): List<Device> = coroutineScope {
        if (!canLook(s)) return@coroutineScope emptyList()
        val own = Lan.own(s)!!
        val mdns = async { runCatching { voices.mdns(listenMs) }.getOrDefault(emptyList()) }
        val ssdp = async { runCatching { voices.ssdp(own, listenMs) }.getOrDefault(emptyList()) }
        val knocked = look(s, reach, found = found)
        val gate = Semaphore(PARALLEL_ASK)
        val asked = knocked.filter { it.role != Role.ME }.map { d ->
            async {
                gate.withPermit {
                    listOfNotNull(runCatching { voices.netbios(d.ip) }.getOrNull(), runCatching { voices.snmp(d.ip) }.getOrNull())
                }
            }
        }.awaitAll().flatten()
        val dns = knocked.filter { it.name.isNotBlank() && it.role == Role.OTHER }.map { LanHint(it.ip, Source.DNS, it.name) }
        merge(knocked, mdns.await() + ssdp.await() + asked + dns, s)
    }

    const val PARALLEL_ASK = 8

    /**
     * Knocks every address of the /24 ([parallel] at once) and returns those that answered, labelled, sorted by address.
     * The router and the phone are always listed. [found] is told how many addresses were asked so far.
     */
    suspend fun look(s: Status, reach: Reach, parallel: Int = 32, found: (Int) -> Unit = {}): List<Device> {
        if (!canLook(s)) return emptyList()
        val own = s.addresses.first { Lan.parts(it) != null }
        val names = canName(s)
        val gate = Semaphore(parallel)
        var asked = 0
        val all = coroutineScope {
            Lan.hosts(own).map { ip ->
                async {
                    gate.withPermit {
                        val role = role(ip, s.gateway, own)
                        val up = role != Role.OTHER || reach.alive(ip)
                        synchronized(this@Devices) { asked++; found(asked) }
                        if (!up) null else Device(ip, role, if (names && role == Role.OTHER) reach.name(ip).take(60) else "")
                    }
                }
            }.awaitAll().filterNotNull()
        }
        return sort(all, DeviceSort.IP)
    }
}

/** A Bluetooth LE device nearby, as the last advert said. Kept only in memory, only while «Descubrir» is open. */
data class BleDevice(val address: String, val name: String, val dbm: Int, val seen: Long)

/** Pure list of the Bluetooth devices: one row per address, newest reading wins, strongest first. */
object BleList {
    fun add(list: List<BleDevice>, d: BleDevice): List<BleDevice> =
        (list.filterNot { it.address == d.address } + d.copy(name = d.name.ifBlank { list.firstOrNull { it.address == d.address }?.name.orEmpty() }))
            .sortedWith(compareByDescending<BleDevice> { it.dbm }.thenBy { it.address })

    /** Those not heard for [ms] go away. */
    fun fresh(list: List<BleDevice>, now: Long, ms: Long = 30_000) = list.filter { now - it.seen <= ms }
}

/** What the person's own checks of a device found (ping and common ports), only in memory. */
data class DeviceNote(val ping: LatencyStats? = null, val pingAt: Long = 0, val ports: PortReport? = null)

/**
 * The last search of «Descubrir › Wi‑Fi» and the checks the person made, only in memory while Redes runs; the screens
 * write it and MCP reads it (MCP never starts a search or a check).
 */
class LanMemory {
    @Volatile var devices: List<Device> = emptyList(); private set
    @Volatile var at: Long = 0; private set
    private val notes = HashMap<String, DeviceNote>()

    @Synchronized fun found(list: List<Device>, now: Long) { devices = list; at = now; notes.keys.retainAll(list.map { it.ip }.toSet()) }
    @Synchronized fun note(ip: String): DeviceNote? = notes[ip]
    @Synchronized fun update(ip: String, change: (DeviceNote) -> DeviceNote) { notes[ip] = change(notes[ip] ?: DeviceNote()) }
}
