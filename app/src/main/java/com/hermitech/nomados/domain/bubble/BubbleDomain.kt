package com.hermitech.nomados.domain.bubble

/** Configuration and evidence are deliberately separate: configuration alone is never verification. */
enum class BubbleReadiness {
    NOT_CONFIGURED, INCOMPLETE, AWAITING_VERIFICATION, READY_FOR_TESTING,
    VERIFIED_FOR_DEPARTURE, OPERATIONAL, DEGRADED, FAILED
}

enum class EvidenceState { OBSERVED, VERIFIED, ASSUMED, STALE, FAILED, UNKNOWN }
enum class EvidenceSource { MANUAL, APPLICATION, ROUTER, HOME_ANCHOR, NETWORK_PROBE, END_TO_END }
enum class NetworkMode { TAILSCALE, SINGBOX_WALBIRD, HYBRID }
enum class TransportStatus { CONFIGURED, CONNECTED, VERIFIED, DEGRADED, FAILED, UNKNOWN }

enum class NodeKind {
    CELLULAR_UPLINK, TETHER_HOST, TRAVEL_GATEWAY, TRAVEL_LAN, FIREWALL, DNS,
    TRANSPORT, TAILSCALE_NODE, TAILSCALE_ROUTE, SINGBOX, WALBIRD, HOME_ANCHOR,
    HOME_SUBNET, RESIDENTIAL_EGRESS, CLIENT
}

data class BubbleNode(
    val id: String,
    val kind: NodeKind,
    val label: String,
    val configured: Boolean = false,
    val health: TransportStatus = TransportStatus.UNKNOWN,
    val lastObservedEpochMillis: Long? = null
)

data class BubbleConfiguration(
    val mode: NetworkMode,
    val travelSubnet: String = "10.88.1.0/24",
    val homeSubnet: String = "10.88.0.0/24",
    val tailscaleSubnet: String = "100.64.0.0/10",
    val failClosed: Boolean = true,
    val directWanFallback: Boolean = false,
    val ipv6Allowed: Boolean = false,
    val primaryTransportId: String? = null,
    val secondaryTransportId: String? = null
)

data class TunnelHealth(
    val handshake: Boolean = false,
    val routeReachable: Boolean = false,
    val dnsProtected: Boolean = false,
    val residentialEgress: Boolean = false,
    val ipv6Contained: Boolean = false,
    val lastCheckedEpochMillis: Long? = null
)

data class FirewallStatus(val configured: Boolean, val failClosed: Boolean, val directWanBlocked: Boolean, val ipv6Contained: Boolean)
data class DNSStatus(val configured: Boolean, val protected: Boolean, val leakDetected: Boolean)
data class ResidentialEgressStatus(val configured: Boolean, val verified: Boolean, val expectedCountry: String = "US")
data class BubbleObservation(
    val id: String, val nodeId: String, val type: String, val state: EvidenceState,
    val timestampEpochMillis: Long, val source: EvidenceSource, val details: String = "",
    val expiresAtEpochMillis: Long? = null
)
data class BubbleVerification(
    val id: String, val test: String, val passed: Boolean, val timestampEpochMillis: Long,
    val source: EvidenceSource, val details: String = "", val configRevision: String? = null
)
data class BubbleIncident(val id: String, val title: String, val details: String, val openedAtEpochMillis: Long, val resolvedAtEpochMillis: Long? = null)
data class BubbleFailoverEvent(val from: String, val to: String?, val timestampEpochMillis: Long, val reason: String, val trafficBlocked: Boolean)
data class BubbleUsageSnapshot(val timestampEpochMillis: Long, val bytes: Long, val source: EvidenceSource, val estimated: Boolean = false, val deviceId: String? = null)

data class BubbleNetwork(
    val configuration: BubbleConfiguration,
    val nodes: List<BubbleNode> = emptyList(),
    val tunnel: TunnelHealth = TunnelHealth(),
    val firewall: FirewallStatus = FirewallStatus(false, false, false, false),
    val dns: DNSStatus = DNSStatus(false, false, false),
    val egress: ResidentialEgressStatus = ResidentialEgressStatus(false, false),
    val observations: List<BubbleObservation> = emptyList(),
    val verifications: List<BubbleVerification> = emptyList()
)

data class ReadinessResult(val state: BubbleReadiness, val reasons: List<String>)

object SubnetValidator {
    /** Supports IPv4 CIDR ranges without Android or networking dependencies. */
    fun overlaps(first: String, second: String): Boolean {
        val a = parse(first) ?: return true
        val b = parse(second) ?: return true
        val mask = minOf(a.second, b.second)
        return (a.first ushr (32 - mask)) == (b.first ushr (32 - mask))
    }

    fun validate(config: BubbleConfiguration): List<String> = buildList {
        if (overlaps(config.travelSubnet, config.homeSubnet)) add("Travel and home subnets overlap")
        if (overlaps(config.travelSubnet, config.tailscaleSubnet)) add("Travel and Tailscale ranges overlap")
        if (overlaps(config.homeSubnet, config.tailscaleSubnet)) add("Home and Tailscale ranges overlap")
    }

    private fun parse(cidr: String): Pair<Long, Int>? = runCatching {
        val parts = cidr.split('/')
        require(parts.size == 2)
        val prefix = parts[1].toInt()
        require(prefix in 0..32)
        val octets = parts[0].split('.').map { it.toInt().also { n -> require(n in 0..255) } }
        require(octets.size == 4)
        val ip = octets.fold(0L) { acc, n -> (acc shl 8) or n.toLong() }
        ip to prefix
    }.getOrNull()
}

object BubbleHealthEvaluator {
    fun isEndToEndVerified(network: BubbleNetwork): Boolean =
        network.tunnel.handshake && network.tunnel.routeReachable && network.tunnel.dnsProtected &&
            network.tunnel.residentialEgress && network.tunnel.ipv6Contained &&
            network.firewall.failClosed && network.firewall.directWanBlocked &&
            network.firewall.ipv6Contained && network.dns.protected && !network.dns.leakDetected &&
            network.egress.verified
}

object BubbleSecurityEvaluator {
    const val DNS_LEAK = "DNS leakage detected"

    /**
     * Problems with the configuration or with evidence that the controls are in place. A detected
     * leak is a failed end-to-end result, not missing configuration: see [policyViolations].
     */
    fun violations(network: BubbleNetwork): List<String> = buildList {
        addAll(SubnetValidator.validate(network.configuration))
        if (!network.configuration.failClosed) add("Fail-closed policy is disabled")
        if (network.configuration.directWanFallback) add("Direct WAN fallback is enabled")
        if (!network.firewall.failClosed) add("Firewall fail-closed behavior is not verified")
        if (!network.firewall.directWanBlocked) add("Direct WAN blocking is not verified")
        if (!network.firewall.ipv6Contained || !network.configuration.ipv6Allowed) {
            if (!network.firewall.ipv6Contained) add("IPv6 containment is not verified")
        }
        if (network.dns.leakDetected) add(DNS_LEAK)
        if (!network.dns.protected) add("DNS protection is not verified")
    }
}

/** The violations that keep a bubble from being tested at all. A leak found while testing doesn't. */
fun BubbleSecurityEvaluator.policyViolations(network: BubbleNetwork): List<String> = violations(network).filterNot { it == BubbleSecurityEvaluator.DNS_LEAK }

object BubbleReadinessEvaluator {
    fun evaluate(network: BubbleNetwork, nowEpochMillis: Long, staleAfterMillis: Long): ReadinessResult {
        val reasons = mutableListOf<String>()
        reasons += SubnetValidator.validate(network.configuration)
        if (network.nodes.isEmpty()) reasons += "No network nodes configured"
        if (!network.configuration.failClosed || network.configuration.directWanFallback) reasons += "Unsafe routing policy"
        if (!network.firewall.configured || !network.dns.configured) reasons += "Firewall and DNS are incomplete"
        if (network.configuration.mode == NetworkMode.HYBRID && network.configuration.primaryTransportId == null) reasons += "Hybrid mode has no primary transport"
        val stale = network.observations.any {
            (it.expiresAtEpochMillis != null && it.expiresAtEpochMillis < nowEpochMillis) ||
                nowEpochMillis - it.timestampEpochMillis > staleAfterMillis
        }
        if (stale) reasons += "One or more observations are stale"
        if (BubbleSecurityEvaluator.policyViolations(network).isNotEmpty()) reasons += "Security policy is not verified"
        if (reasons.any { it.contains("overlap") || it == "Unsafe routing policy" }) return ReadinessResult(BubbleReadiness.FAILED, reasons.distinct())
        if (!network.nodes.all { it.configured }) return ReadinessResult(BubbleReadiness.INCOMPLETE, reasons.distinct())
        if (reasons.isNotEmpty()) return ReadinessResult(BubbleReadiness.AWAITING_VERIFICATION, reasons.distinct())
        return if (BubbleHealthEvaluator.isEndToEndVerified(network))
            ReadinessResult(BubbleReadiness.OPERATIONAL, emptyList())
        else ReadinessResult(BubbleReadiness.READY_FOR_TESTING, listOfNotNull("End-to-end verification is incomplete", if (network.dns.leakDetected) BubbleSecurityEvaluator.DNS_LEAK else null))
    }
}

object BubbleDataUsageCalculator {
    fun totalBytes(snapshots: List<BubbleUsageSnapshot>): Long = snapshots.sumOf { it.bytes.coerceAtLeast(0L) }
    fun thresholdPercent(totalBytes: Long, thresholdBytes: Long): Int =
        if (thresholdBytes <= 0) 100 else ((totalBytes.coerceAtLeast(0L) * 100) / thresholdBytes).coerceIn(0L, 100L).toInt()
}

object BubbleFailoverEvaluator {
    fun shouldBlock(primaryHealthy: Boolean, secondaryVerified: Boolean, failClosed: Boolean): Boolean =
        !primaryHealthy && (!secondaryVerified || failClosed)
}
