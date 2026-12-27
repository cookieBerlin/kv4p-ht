/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2024 Vance Vagell

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

package com.vagell.kv4pht.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;
import lombok.Getter;

@Entity(tableName = "app_settings")
public class AppSetting {
    public static final String SETTING_LAST_GROUP = "lastGroup";
    public static final String SETTING_MIN_2_M_TX_FREQ = "min2mTxFreq";
    public static final String SETTING_MAX_2_M_TX_FREQ = "max2mTxFreq";
    public static final String SETTING_MIN_70_CM_TX_FREQ = "min70cmTxFreq";
    public static final String SETTING_MAX_70_CM_TX_FREQ = "max70cmTxFreq";
    public static final String SETTING_MIC_GAIN_BOOST = "micGainBoost";
    public static final String SETTING_DISABLE_ANIMATIONS = "disableAnimations";
    public static final String SETTING_APRS_POSITION_ACCURACY = "aprsPositionAccuracy";
    public static final String SETTING_APRS_BEACON_POSITION = "aprsBeaconPosition";
    public static final String SETTING_APRS_BEACON_FREQUENCY = "aprsBeaconFrequency"; // Legacy; migrated to the VHF setting.
    public static final String SETTING_APRS_VHF_BEACON_FREQUENCY = "aprsVhfBeaconFrequency";
    public static final String SETTING_APRS_UHF_BEACON_FREQUENCY = "aprsUhfBeaconFrequency";
    public static final String SETTING_APRS_ICON = "aprsIcon";
    public static final String SETTING_APRS_HISTORY_WINDOW = "aprsHistoryWindow";
    public static final String SETTING_APRS_DESTINATION_FILTER = "aprsDestinationFilter";
    public static final String SETTING_APRS_LIST_FILTER = "aprsListFilter";
    public static final String SETTING_APRS_UNITS = "aprsUnits";
    public static final String SETTING_APRS_KEEP_PACKETS = "aprsKeepPackets";
    public static final String SETTING_APRS_KEEP_INTERNET = "aprsKeepInternetPackets";
    public static final String SETTING_APRS_KEEP_DAYS = "aprsKeepPacketDays";
    public static final String SETTING_APRS_KEEP_MESSAGES_DAYS = "aprsKeepMessageDays";
    /** Whether the APRS page shows the chats instead of the packets. */
    public static final String SETTING_APRS_SHOW_CHATS = "aprsShowChats";
    public static final String SETTING_APRS_NOTIFY = "aprsNotifyMessages";
    public static final String SETTING_APRS_NOTIFY_ASKED = "aprsNotifyAsked";
    /** When chats began here: older messages do not count as unread. */
    public static final String SETTING_APRS_CHATS_SINCE = "aprsChatsSince";
    /** Followed by the callsign of the other station: the newest message seen there. */
    public static final String SETTING_APRS_CHAT_READ_PREFIX = "aprsChatRead.";
    public static final String SETTING_APRS_RETRY_MESSAGES = "aprsRetryMessages";
    public static final String SETTING_CALLSIGN = "callsign";
    public static final String SETTING_STICKY_PTT = "stickyPTT";
    public static final String SETTING_DIGIPEAT_PACKETS = "digipeatPackets";
    public static final String SETTING_APRS_IGATE = "aprsIgate";
    public static final String SETTING_APRS_IS_DISPLAY = "aprsIsDisplay";
    public static final String SETTING_REPEATERBOOK_API_TOKEN = "repeaterbookApiToken";
    public static final String SETTING_BEACON_NOTICE_SEEN = "beaconNoticeSeen";
    public static final String SETTING_VFO_A_FREQUENCY = "vfoAFrequency";
    public static final String SETTING_VFO_B_FREQUENCY = "vfoBFrequency";
    public static final String SETTING_VFO_ACTIVE = "vfoActive";
    public static final String SETTING_ACCESS_TONE_HZ = "accessToneHz";
    public static final String SETTING_ACCESS_TONE_LENGTH_MS = "accessToneLengthMs";
    public static final String SETTING_ACCESS_TONE_WAIT_MS = "accessToneWaitMs";

    public static final String SETTING_LISTEN_ONLY = "listenOnly";
    public static final String SETTING_APRS_ENABLED = "aprsEnabled";
    /** Whether the map page is there at all, and what it shows (ADR-0087). */
    public static final String SETTING_MAP_ENABLED = "mapEnabled";
    public static final String SETTING_MAP_LAYERS = "mapLayers";
    public static final String SETTING_MAP_BAND = "mapBand";
    public static final String SETTING_MAP_WINDOW = "mapStationWindow";
    public static final String SETTING_MAP_AS_LIST = "mapAsList";
    /** Whether map tiles may be loaded; absent until the user was asked. */
    public static final String SETTING_MAP_TILES = "mapTiles";

    public AppSetting(@NonNull String name, String value) {
        this.name = name;
        this.value = value;
    }

    @PrimaryKey(autoGenerate = false)
    @ColumnInfo(name = "name")
    @Getter
    @NonNull
    public String name;

    @ColumnInfo(name = "value")
    @Getter
    public String value;
}
