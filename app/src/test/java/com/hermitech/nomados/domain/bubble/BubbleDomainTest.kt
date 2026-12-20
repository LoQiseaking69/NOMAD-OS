package com.hermitech.nomados.domain.bubble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleDomainTest {
    @Test fun overlappingPrivateRangesAreRejected() {
        assertTrue(SubnetValidator.overlaps("10.88.1.0/24", "10.88.1.0/24"))
        assertFalse(SubnetValidator.overlaps("10.88.1.0/24", "10.88.0.0/24"))
        assertTrue(SubnetValidator.validate(BubbleConfiguration(NetworkMode.TAILSCALE)).isEmpty())
    }

    @Test fun failoverBlocksWhenNoVerifiedAlternativeExists() {
        assertTrue(BubbleFailoverEvaluator.shouldBlock(primaryHealthy = false, secondaryVerified = false, failClosed = true))
        assertFalse(BubbleFailoverEvaluator.shouldBlock(primaryHealthy = true, secondaryVerified = false, failClosed = true))
    }

    @Test fun configuredButUnverifiedNetworkIsNotOperational() {
        val network = BubbleNetwork(
            configuration = BubbleConfiguration(NetworkMode.TAILSCALE),
            nodes = listOf(BubbleNode("gateway", NodeKind.TRAVEL_GATEWAY, "Beryl 7", configured = true)),
            firewall = FirewallStatus(configured = true, failClosed = true, directWanBlocked = true, ipv6Contained = true),
            dns = DNSStatus(configured = true, protected = true, leakDetected = false),
            egress = ResidentialEgressStatus(configured = true, verified = false)
        )
        val result = BubbleReadinessEvaluator.evaluate(network, nowEpochMillis = 1_000, staleAfterMillis = 60_000)
        assertEquals(BubbleReadiness.READY_FOR_TESTING, result.state)
        assertTrue(result.reasons.isNotEmpty())
    }

    @Test fun endToEndVerificationRequiresEveryIndependentCheck() {
        val base = BubbleNetwork(
            configuration = BubbleConfiguration(NetworkMode.TAILSCALE),
            nodes = listOf(BubbleNode("gateway", NodeKind.TRAVEL_GATEWAY, "Beryl 7", configured = true)),
            tunnel = TunnelHealth(true, true, true, true, true, 1_000),
            firewall = FirewallStatus(true, true, true, true),
            dns = DNSStatus(true, true, false),
            egress = ResidentialEgressStatus(true, true)
        )
        assertEquals(BubbleReadiness.OPERATIONAL, BubbleReadinessEvaluator.evaluate(base, 1_000, 60_000).state)
        assertEquals(BubbleReadiness.READY_FOR_TESTING, BubbleReadinessEvaluator.evaluate(base.copy(dns = DNSStatus(true, true, true)), 1_000, 60_000).state)
    }

    @Test fun usageNeverCountsNegativeSamples() {
        assertEquals(100L, BubbleDataUsageCalculator.totalBytes(listOf(BubbleUsageSnapshot(1, 100, EvidenceSource.APPLICATION), BubbleUsageSnapshot(2, -5, EvidenceSource.APPLICATION))))
        assertEquals(70, BubbleDataUsageCalculator.thresholdPercent(70, 100))
    }
}
