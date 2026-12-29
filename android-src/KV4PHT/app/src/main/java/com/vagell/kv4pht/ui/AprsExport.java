package com.vagell.kv4pht.ui;

import com.vagell.kv4pht.data.AprsCallsigns;
import com.vagell.kv4pht.data.AprsHistory;
import io.github.dkaukov.aprs.AprsEvent;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** The APRS list as a file (ADR-0057). The text is fixed in its units and language, as a file goes elsewhere. */
public enum AprsExport {
    CSV("aprs-packets.csv", "text/csv"),
    RAW("aprs-packets.txt", "text/plain");

    private static final String HEADER =
        "Time,From,To,Type,Latitude,Longitude,Symbol,Device,Text,Internet only,Packet";
    private static final String RAW_PREFIX = "Raw: ";

    final String fileName;
    final String mimeType;

    AprsExport(String fileName, String mimeType) {
        this.fileName = fileName;
        this.mimeType = mimeType;
    }

    String text(List<AprsHistory.Exported> events) {
        StringBuilder text = new StringBuilder();
        if (this == CSV) {
            // RFC 4180, with the header first.
            text.append(HEADER).append("\r\n");
            for (AprsHistory.Exported event : events) {
                text.append(line(event)).append("\r\n");
            }
        } else {
            for (AprsHistory.Exported event : events) {
                if (event.rawLine != null) text.append(event.rawLine).append('\n');
            }
        }
        return text.toString();
    }

    private static String line(AprsHistory.Exported exported) {
        AprsEvent event = exported.event;
        boolean hasPosition = event.getPositionLat() != 0 || event.getPositionLong() != 0;
        List<String> fields = new ArrayList<>(Arrays.asList(
            field(Instant.ofEpochMilli(event.getLastSeenMs()).truncatedTo(ChronoUnit.SECONDS).toString()),
            field(event.getFromCallsign()),
            field(event.getToCallsign()),
            field(typeName(event)),
            // Numbers of this app, and a negative one is no formula.
            hasPosition ? String.format(Locale.US, "%.5f", event.getPositionLat()) : "",
            hasPosition ? String.format(Locale.US, "%.5f", event.getPositionLong()) : "",
            // The stored event of the Android app holds no symbol and no device.
            "", "",
            field(packetText(event)),
            event.isInternetOnly() ? "yes" : "no",
            field(exported.rawLine)));
        return String.join(",", fields);
    }

    /** Quotes what needs it. Text from the air that a spreadsheet would run as a formula gets a {@code '} in front. */
    static String field(String value) {
        if (value == null || value.isEmpty()) return "";
        String safe = "=+-@\t\r".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
        if (safe.indexOf(',') < 0 && safe.indexOf('"') < 0 && safe.indexOf('\n') < 0 && safe.indexOf('\r') < 0) {
            return safe;
        }
        return '"' + safe.replace("\"", "\"\"") + '"';
    }

    static String typeName(AprsEvent event) {
        switch (event.getType()) {
            case AprsEvent.MESSAGE_TYPE: return isBulletin(event.getToCallsign()) ? "Bulletin" : "Message";
            case AprsEvent.OBJECT_TYPE: return "Object";
            case AprsEvent.POSITION_TYPE: return "Position";
            case AprsEvent.WEATHER_TYPE: return "Weather";
            case AprsEvent.STATUS_TYPE: return "Status";
            case AprsEvent.STATION_CAPABILITIES_TYPE: return "Capabilities";
            default:
                String raw = rawText(event);
                if (raw.startsWith("T#")) return "Telemetry";
                return raw.startsWith("?") ? "Query" : "Unknown packet";
        }
    }

    private static boolean isBulletin(String to) {
        String destination = AprsCallsigns.base(to);
        return destination.equals("ALL") || destination.equals("QST") || destination.equals("CQ")
            || destination.startsWith("BLN");
    }

    private static String rawText(AprsEvent event) {
        String comment = event.getComment();
        return comment != null && comment.startsWith(RAW_PREFIX) ? comment.substring(RAW_PREFIX.length()) : "";
    }

    private static String packetText(AprsEvent event) {
        switch (event.getType()) {
            case AprsEvent.MESSAGE_TYPE: return event.getBody();
            case AprsEvent.WEATHER_TYPE: return weather(event);
            case AprsEvent.OBJECT_TYPE:
                return AprsObjectSummary.from(event.getObjectName(), event.getComment()).cardText;
            case AprsEvent.UNKNOWN_TYPE: return rawText(event);
            default: return event.getComment();
        }
    }

    /** A 0 stands for what was not reported, so it is left out. */
    private static String weather(AprsEvent event) {
        List<String> first = new ArrayList<>();
        if (event.getTemperature() != 0) first.add(AprsUnits.METRIC.temperature(event.getTemperature(), Locale.US));
        if (event.getHumidity() != 0) first.add(AprsUnits.number(event.getHumidity(), 0, Locale.US) + " %");
        if (event.getPressure() != 0) first.add(AprsUnits.number(event.getPressure() / 10, 0, Locale.US) + " hPa");
        List<String> second = new ArrayList<>();
        String direction = event.getWindDirection() == null ? "" : event.getWindDirection();
        if (event.getWindForce() != 0 || !direction.isEmpty()) {
            second.add("Wind " + (direction.isEmpty() ? "" : direction + " ")
                + AprsUnits.METRIC.speed(event.getWindForce(), Locale.US));
        }
        if (event.getRain() > 0) second.add("Rain " + AprsUnits.METRIC.rain(event.getRain(), Locale.US));
        if (event.getSnow() > 0) second.add("Snow " + AprsUnits.METRIC.snow(event.getSnow(), Locale.US));
        String top = String.join(" · ", first);
        String bottom = String.join(" · ", second);
        return top.isEmpty() || bottom.isEmpty() ? top + bottom : top + "\n" + bottom;
    }
}
