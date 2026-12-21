package com.bosecontrol.bmap.diag

import com.bosecontrol.bmap.transport.ConnectionAttemptTrace
import com.bosecontrol.bmap.transport.LinkPolicy
import com.bosecontrol.bmap.transport.ProbeResult
import com.bosecontrol.bmap.transport.TransportKind

object PrivacyMasker {
    private val COLON_OR_DASH_MAC = Regex("""(?i)\b([0-9A-F]{2})([:-])([0-9A-F]{2})\2([0-9A-F]{2})\2([0-9A-F]{2})\2([0-9A-F]{2})\2([0-9A-F]{2})\b""")
    private val SERIAL_LABEL_REGEX = Regex("""(?i)(serial(?:\s*(?:no|num|number))?|s/n|sn)\s*[:=]\s*([A-Z0-9-]{6,24})""")
    // Bose 17-char alphanumeric serial pattern (e.g., 084712Z41234567AE)
    private val BOSE_SERIAL_REGEX = Regex("""\b0[789][0-9]{4}[A-Z][0-9]{7}[A-Z0-9]{3}\b""")

    fun maskMac(mac: String): String {
        val match = COLON_OR_DASH_MAC.matchEntire(mac.trim())
        if (match != null) {
            val sep = match.groupValues[2]
            return "${match.groupValues[1].uppercase()}$sep${match.groupValues[3].uppercase()}$sep${match.groupValues[4].uppercase()}$sep**$sep**$sep**"
        }
        val clean = mac.replace(":", "").replace("-", "").trim()
        if (clean.length == 12 && clean.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
            return "${clean.substring(0, 2).uppercase()}:${clean.substring(2, 4).uppercase()}:${clean.substring(4, 6).uppercase()}:**:**:**"
        }
        return mac
    }

    fun maskText(input: String): String {
        var out = COLON_OR_DASH_MAC.replace(input) { m ->
            val sep = m.groupValues[2]
            "${m.groupValues[1].uppercase()}$sep${m.groupValues[3].uppercase()}$sep${m.groupValues[4].uppercase()}$sep**$sep**$sep**"
        }
        out = SERIAL_LABEL_REGEX.replace(out) { m ->
            val key = m.groupValues[1]
            val value = m.groupValues[2]
            val prefix = value.take(4)
            "$key: $prefix********"
        }
        out = BOSE_SERIAL_REGEX.replace(out) { m ->
            val value = m.value
            "${value.take(4)}**********${value.takeLast(2)}"
        }
        return out
    }

    /**
     * Masks MAC payloads inside raw HEX strings for `[4.4]` PairedDevices and `[5.1]` ActiveSource.
     */
    fun maskProbeResponseHex(fblock: Int, func: Int, rawHex: String?): String? {
        if (rawHex == null) return null
        val tokens = rawHex.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        // Header is 4 bytes: [fblock, func, flags, len]
        if (tokens.size <= 4) return rawHex

        if (fblock == 4 && func == 4) {
            // [4.4] PairedDevices: 6-byte MACs starting at byte 4 (or byte 5 if 1-byte header)
            val payloadLen = tokens.size - 4
            val start = if (payloadLen % 6 == 1) 5 else 4
            var i = start
            while (i + 6 <= tokens.size) {
                tokens[i + 3] = "**"
                tokens[i + 4] = "**"
                tokens[i + 5] = "**"
                i += 6
            }
            return tokens.joinToString(" ")
        }

        if (fblock == 5 && func == 1 && tokens.size >= 13) {
            // [5.1] ActiveSource: payload [0..2] header/type, [3..8] MAC -> tokens[7..12]
            tokens[10] = "**"
            tokens[11] = "**"
            tokens[12] = "**"
            return tokens.joinToString(" ")
        }

        return rawHex
    }
}

data class BondedDeviceSummary(
    val name: String,
    val mac: String,
    val isBoseCandidate: Boolean
)

data class TenBandEqDiagnostic(
    val apiSupported: Boolean,
    val enabled: Boolean,
    val activePresetName: String?,
    val autoPreampEnabled: Boolean,
    val effectivePreampDb: Float,
    val limiterEnabled: Boolean,
    val engineStatus: String
)

data class DeviceProfileDiagnostic(
    val profileId: String,
    val profileName: String,
    val category: String,
    val overrideMode: String,
    val transportDetail: String,
    val initSequence: String,
    val capabilityMatrix: String,
    val probeSummary: String
)

data class DiagnosticReport(
    val generatedAtIso: String,
    val appVersionName: String,
    val appVersionCode: Int,
    val deviceModel: String,
    val androidVersion: String,
    val apiLevel: Int,
    val grantedPermissions: Map<String, Boolean>,
    val totalBondedCount: Int,
    val boseCandidates: List<BondedDeviceSummary>,
    val selectedDeviceName: String?,
    val selectedDeviceMac: String?,
    val linkPolicy: LinkPolicy,
    val activeTransport: TransportKind,
    val connectionTraces: List<ConnectionAttemptTrace>,
    val probeResults: List<ProbeResult>,
    val notes: List<String> = emptyList(),
    val tenBandEqDiag: TenBandEqDiagnostic? = null,
    val deviceProfileDiag: DeviceProfileDiagnostic? = null,
    val appDisplayName: String = "BoseControl"
)

object DiagnosticFormatter {
    fun formatMasked(report: DiagnosticReport): String {
        val sb = StringBuilder()
        sb.appendLine("=== ${report.appDisplayName} Diagnostic Report ===")
        sb.appendLine("Generated: ${report.generatedAtIso}")
        sb.appendLine("App: v${report.appVersionName} (${report.appVersionCode})")
        sb.appendLine("Device: ${report.deviceModel} | Android ${report.androidVersion} (API ${report.apiLevel})")
        sb.appendLine("LinkPolicy: ${report.linkPolicy.name} | ActiveTransport: ${report.activeTransport.label}")
        sb.appendLine()

        sb.appendLine("--- Permissions ---")
        report.grantedPermissions.forEach { (perm, ok) ->
            sb.appendLine("  $perm: ${if (ok) "GRANTED" else "DENIED"}")
        }
        sb.appendLine()

        sb.appendLine("--- Bonded Bluetooth Devices ---")
        sb.appendLine("  Total bonded: ${report.totalBondedCount} | Bose candidates: ${report.boseCandidates.size}")
        report.boseCandidates.forEach { dev ->
            sb.appendLine("  * ${dev.name} [${PrivacyMasker.maskMac(dev.mac)}]")
        }
        if (report.selectedDeviceMac != null) {
            sb.appendLine("  Selected target: ${report.selectedDeviceName ?: "Unknown"} [${PrivacyMasker.maskMac(report.selectedDeviceMac)}]")
        }
        sb.appendLine()

        report.deviceProfileDiag?.let { prof ->
            sb.appendLine("--- Device Profile & Capabilities ---")
            sb.appendLine("  Profile: ${prof.profileName} (${prof.profileId}) | Category: ${prof.category} | Mode: ${prof.overrideMode}")
            sb.appendLine("  Transport/Channel: ${prof.transportDetail} | Init: ${prof.initSequence}")
            sb.appendLine("  Capabilities: ${prof.capabilityMatrix}")
            sb.appendLine("  Live Probe: ${prof.probeSummary}")
            sb.appendLine()
        }

        sb.appendLine("--- Connection Traces ---")
        if (report.connectionTraces.isEmpty()) {
            sb.appendLine("  (none)")
        } else {
            report.connectionTraces.forEach { t ->
                val status = if (t.success) "OK" else "FAIL"
                sb.appendLine("  [$status] ${t.transport.label} / ${t.method} (${t.elapsedMs}ms) - ${PrivacyMasker.maskText(t.detail)}")
            }
        }
        sb.appendLine()

        sb.appendLine("--- BMAP Protocol Probes ---")
        if (report.probeResults.isEmpty()) {
            sb.appendLine("  (no probes executed - device not connected)")
        } else {
            report.probeResults.forEach { p ->
                val maskedResp = PrivacyMasker.maskProbeResponseHex(p.fblock, p.func, p.responseHex)
                val maskedSummary = PrivacyMasker.maskText(p.parsedSummary)
                sb.appendLine("  ${p.label} (${p.elapsedMs}ms)")
                sb.appendLine("    TX: ${p.requestHex}")
                sb.appendLine("    RX: ${maskedResp ?: "(none)"}")
                sb.appendLine("    Parsed: $maskedSummary")
            }
        }

        report.tenBandEqDiag?.let { eq10 ->
            sb.appendLine()
            sb.appendLine("--- Android 10-Band EQ Engine ---")
            sb.appendLine("  API Supported (28+): ${eq10.apiSupported} (API ${report.apiLevel})")
            sb.appendLine("  Enabled: ${eq10.enabled} | Preset: ${eq10.activePresetName ?: "Custom"}")
            sb.appendLine("  AutoPreamp: ${eq10.autoPreampEnabled} | EffectivePreamp: ${"%.1f".format(java.util.Locale.US, eq10.effectivePreampDb)} dB | Limiter: ${eq10.limiterEnabled}")
            sb.appendLine("  DynamicsProcessing Status: ${eq10.engineStatus}")
        }

        if (report.notes.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("--- Runtime Notes ---")
            report.notes.forEach { n ->
                sb.appendLine("  - ${PrivacyMasker.maskText(n)}")
            }
        }

        return PrivacyMasker.maskText(sb.toString())
    }
}
