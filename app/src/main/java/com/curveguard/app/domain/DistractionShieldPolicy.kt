package com.curveguard.app.domain

/**
 * Pure policy engine for Level 4 Distraction Shield.
 *
 * Guarantees that WhatsApp, WhatsApp Business, Phone Dialer, SMS/Messages,
 * Contacts, Calculator, and PDF/Study apps in the Emergency & Study Whitelist
 * are NEVER blocked during study timers.
 */
object DistractionShieldPolicy {

    val EMERGENCY_ALWAYS_ALLOWED_PACKAGES: Set<String> = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.curveguard.app",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.incallui",
        "com.vivo.dialer",
        "com.android.apps.messaging",
        "com.google.android.apps.messaging",
        "com.android.mms",
        "com.vivo.message",
        "com.android.contacts",
        "com.vivo.contacts",
        "com.android.settings",
        "com.android.systemui",
        "com.google.android.apps.docs",
        "com.adobe.reader",
        "com.google.android.apps.classroom",
        "com.microsoft.teams",
        "us.zoom.videomeetings",
        "com.android.calculator2",
        "com.google.android.calculator",
        "com.vivo.calculator"
    )

    val DEFAULT_BLOCKED_PACKAGES: Set<String> = setOf(
        "com.instagram.android",
        "com.google.android.youtube",
        "com.snapchat.android",
        "com.facebook.katana",
        "com.twitter.android",
        "com.reddit.android",
        "com.netflix.mediaclient",
        "com.amazon.avod.thirdpartyclient",
        "com.instagram.barcelona",
        "com.pubg.imobile",
        "com.dts.freefireth",
        "com.pinterest"
    )

    fun parseCsvSet(csv: String): Set<String> {
        return csv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun toCsv(packages: Set<String>): String {
        return packages.map { it.trim() }
            .filter { it.isNotEmpty() }
            .sorted()
            .joinToString(",")
    }

    fun defaultBlockedCsv(): String = toCsv(DEFAULT_BLOCKED_PACKAGES)

    fun defaultAllowedCsv(): String = toCsv(EMERGENCY_ALWAYS_ALLOWED_PACKAGES)

    fun shouldBlockPackage(
        packageName: String,
        shieldEnabled: Boolean,
        sessionActive: Boolean,
        emergencyPassActive: Boolean,
        blockedPackages: Set<String>,
        allowedPackages: Set<String>
    ): Boolean {
        if (!shieldEnabled || !sessionActive || emergencyPassActive) return false
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return false
        if (pkg in EMERGENCY_ALWAYS_ALLOWED_PACKAGES) return false
        if (pkg in allowedPackages) return false
        if (pkg.contains("launcher", ignoreCase = true)) return false
        return pkg in blockedPackages
    }
}
