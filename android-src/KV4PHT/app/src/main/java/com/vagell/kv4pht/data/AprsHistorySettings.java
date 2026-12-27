package com.vagell.kv4pht.data;

import java.util.Map;

/** How long the packets and messages stay (ADR-0057, ADR-0061); these settings stay on the device. */
public final class AprsHistorySettings {
    public static final int DEFAULT_PACKET_DAYS = 30;
    /** 0 is without limit. */
    public static final int DEFAULT_MESSAGE_DAYS = 0;

    public final boolean keepPackets;
    public final boolean keepInternetPackets;
    public final int packetDays;
    public final int messageDays;

    private AprsHistorySettings(Map<String, String> settings) {
        keepPackets = Boolean.parseBoolean(settings.getOrDefault(AppSetting.SETTING_APRS_KEEP_PACKETS, "true"));
        keepInternetPackets = Boolean.parseBoolean(settings.get(AppSetting.SETTING_APRS_KEEP_INTERNET));
        packetDays = days(settings.get(AppSetting.SETTING_APRS_KEEP_DAYS), DEFAULT_PACKET_DAYS);
        messageDays = days(settings.get(AppSetting.SETTING_APRS_KEEP_MESSAGES_DAYS), DEFAULT_MESSAGE_DAYS);
    }

    public static AprsHistorySettings of(Map<String, String> settings) {
        return new AprsHistorySettings(settings);
    }

    private static int days(String stored, int standard) {
        return stored != null && stored.matches("\\d{1,4}") ? Integer.parseInt(stored) : standard;
    }
}
