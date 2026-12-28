package com.curveguard.app.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DistractionShieldPolicyTest {

    @Test
    fun `whatsapp and emergency apps are never blocked during active study timer`() {
        val blockedSet = DistractionShieldPolicy.DEFAULT_BLOCKED_PACKAGES + setOf("com.whatsapp", "com.whatsapp.w4b")
        val allowedSet = DistractionShieldPolicy.DEFAULT_ALLOWED_EMPTY_OR_USER()

        assertFalse(
            DistractionShieldPolicy.shouldBlockPackage(
                packageName = "com.whatsapp",
                shieldEnabled = true,
                sessionActive = true,
                emergencyPassActive = false,
                blockedPackages = blockedSet,
                allowedPackages = allowedSet
            )
        )
        assertFalse(
            DistractionShieldPolicy.shouldBlockPackage(
                packageName = "com.whatsapp.w4b",
                shieldEnabled = true,
                sessionActive = true,
                emergencyPassActive = false,
                blockedPackages = blockedSet,
                allowedPackages = allowedSet
            )
        )
        assertFalse(
            DistractionShieldPolicy.shouldBlockPackage(
                packageName = "com.google.android.dialer",
                shieldEnabled = true,
                sessionActive = true,
                emergencyPassActive = false,
                blockedPackages = blockedSet,
                allowedPackages = allowedSet
            )
        )
        assertFalse(
            DistractionShieldPolicy.shouldBlockPackage(
                packageName = "com.adobe.reader",
                shieldEnabled = true,
                sessionActive = true,
                emergencyPassActive = false,
                blockedPackages = blockedSet,
                allowedPackages = allowedSet
            )
        )
    }

    @Test
    fun `instagram and youtube are blocked only when shield and timer active without emergency pass`() {
        val blockedSet = DistractionShieldPolicy.DEFAULT_BLOCKED_PACKAGES
        val allowedSet = DistractionShieldPolicy.EMERGENCY_ALWAYS_ALLOWED_PACKAGES

        assertTrue(
            DistractionShieldPolicy.shouldBlockPackage(
                packageName = "com.instagram.android",
                shieldEnabled = true,
                sessionActive = true,
                emergencyPassActive = false,
                blockedPackages = blockedSet,
                allowedPackages = allowedSet
            )
        )
        assertTrue(
            DistractionShieldPolicy.shouldBlockPackage(
                packageName = "com.google.android.youtube",
                shieldEnabled = true,
                sessionActive = true,
                emergencyPassActive = false,
                blockedPackages = blockedSet,
                allowedPackages = allowedSet
            )
        )
        assertFalse(
            DistractionShieldPolicy.shouldBlockPackage(
                packageName = "com.instagram.android",
                shieldEnabled = true,
                sessionActive = true,
                emergencyPassActive = true,
                blockedPackages = blockedSet,
                allowedPackages = allowedSet
            )
        )
        assertFalse(
            DistractionShieldPolicy.shouldBlockPackage(
                packageName = "com.instagram.android",
                shieldEnabled = true,
                sessionActive = false,
                emergencyPassActive = false,
                blockedPackages = blockedSet,
                allowedPackages = allowedSet
            )
        )
    }
}

private fun DistractionShieldPolicy.DEFAULT_ALLOWED_EMPTY_OR_USER(): Set<String> = emptySet()
