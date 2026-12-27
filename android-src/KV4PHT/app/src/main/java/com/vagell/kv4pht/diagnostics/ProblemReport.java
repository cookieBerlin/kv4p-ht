package com.vagell.kv4pht.diagnostics;

import android.net.Uri;

import java.util.regex.Pattern;

/** The text of a problem report: what the user reads is what gets shared (ADR-0059). */
final class ProblemReport {
    private ProblemReport() {
    }

    static String text(String system, String firmware, String crashes, String log, String callsign) {
        StringBuilder report = new StringBuilder("kv4p HT problem report\n\n")
            .append(system)
            .append("Firmware: ").append(firmware.isEmpty() ? "no radio connected yet" : firmware)
            .append('\n');
        if (!crashes.isEmpty()) {
            report.append("\n== Crashes ==\n").append(crashes);
        }
        report.append("\n== Log ==\n").append(log);
        return withoutCallsign(report.toString(), callsign);
    }

    /**
     * A prepared issue without the log, which the user attaches after looking at it, in the repository the app was built
     * from (ADR-0089); null if the build could not name one.
     */
    static String issueUrl(String repository, String system, String firmware) {
        if (repository.isEmpty()) {
            return null;
        }
        String body = "**What happened?**\n\n\n**What did you expect?**\n\n\n"
            + "**Attach the report file here, after looking through it. Issues are public.**\n\n"
            + system + "Firmware: " + (firmware.isEmpty() ? "no radio connected yet" : firmware);
        return repository + "/issues/new?title=" + Uri.encode("Problem: ") + "&body=" + Uri.encode(body);
    }

    /** Replaces the callsign by its base call, in any case and with any SSID. */
    static String withoutCallsign(String text, String callsign) {
        String base = callsign.trim();
        int dash = base.indexOf('-');
        if (dash >= 0) {
            base = base.substring(0, dash);
        }
        if (base.isEmpty()) {
            return text;
        }
        return Pattern.compile("(?i)(?<![A-Z0-9])" + Pattern.quote(base) + "(-[A-Z0-9]{1,2})?(?![A-Z0-9])")
            .matcher(text).replaceAll("[callsign]");
    }
}
