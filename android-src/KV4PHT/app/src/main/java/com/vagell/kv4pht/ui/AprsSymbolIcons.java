/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2026 Vance Vagell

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

package com.vagell.kv4pht.ui;

import java.util.HashMap;
import java.util.Map;

/**
 * The character of the system's fonts that stands for an APRS symbol on the map, the same as in the Apple app
 * (ADR-0054). Each entry is the table, the code and the icon.
 */
final class AprsSymbolIcons {
    /** For a symbol without an icon of its own. */
    static final String UNKNOWN = "\uD83D\uDCCD";

    private static final String[] ENTRIES = {
        "/!👮",
        "/#⭐",
        "/$☎️",
        "/%🌐",
        "/&💎",
        "/'🛩️",
        "/(🛰️",
        "/)♿",
        "/*🛷",
        "/+✚",
        "/,⚜️",
        "/-🏠",
        "/.❌",
        "//🔴",
        "/0⓪",
        "/1①",
        "/2②",
        "/3③",
        "/4④",
        "/5⑤",
        "/6⑥",
        "/7⑦",
        "/8⑧",
        "/9⑨",
        "/:🔥",
        "/;⛺",
        "/<🏍️",
        "/=🚂",
        "/>🚗",
        "/?🗄️",
        "/@🌀",
        "/A🩹",
        "/B💾",
        "/C🛶",
        "/E👁️",
        "/F🚜",
        "/H🏨",
        "/K🏫",
        "/L🖥️",
        "/M🍎",
        "/N📨",
        "/O🎈",
        "/P🚓",
        "/R🏕️",
        "/S🚀",
        "/T📺",
        "/U🚌",
        "/V📹",
        "/W🌤️",
        "/X🚁",
        "/Y⛵",
        "/Z🪟",
        "/[🧍",
        "/\\🔺",
        "/]📫",
        "/^✈️",
        "/_🌡️",
        "/`📡",
        "/a🚑",
        "/b🚲",
        "/c🚨",
        "/d🧯",
        "/e🐎",
        "/f🚒",
        "/g🛩️",
        "/h🏥",
        "/i🏝️",
        "/j🚙",
        "/k🚚",
        "/l💻",
        "/m🎙️",
        "/n🎯",
        "/o🏢",
        "/p🐕",
        "/r🗼",
        "/s🛥️",
        "/t🛑",
        "/u🚛",
        "/v🚐",
        "/w💧",
        "/x🐧",
        "/y🏡",
        "/z🛖",
        "\\!🆘",
        "\\#🌟",
        "\\$🏧",
        "\\&💠",
        "\\'💥",
        "\\(☁️",
        "\\)🔭",
        "\\*❄️",
        "\\+⛪",
        "\\,🌼",
        "\\-🏘️",
        "\\.❓",
        "\\/📍",
        "\\0⭕",
        "\\8📶",
        "\\9⛽",
        "\\:🧊",
        "\\;🌳",
        "\\<🚩",
        "\\>🚗",
        "\\?ℹ️",
        "\\@🌀",
        "\\A⬜",
        "\\B🌨️",
        "\\C⚓",
        "\\D🌦️",
        "\\E💨",
        "\\F🌧️",
        "\\G🌨️",
        "\\H🌫️",
        "\\I🌧️",
        "\\J⚡",
        "\\K📻",
        "\\N🛟",
        "\\O🚀",
        "\\P🅿️",
        "\\Q🫨",
        "\\R🍽️",
        "\\S🛰️",
        "\\T⛈️",
        "\\U☀️",
        "\\V🧭",
        "\\W🏛️",
        "\\X💊",
        "\\[🌩️",
        "\\^✈️",
        "\\_🌡️",
        "\\`🌧️",
        "\\a♦️",
        "\\b🏜️",
        "\\c⚠️",
        "\\d📣",
        "\\e🌨️",
        "\\f🌪️",
        "\\g🎌",
        "\\h🏪",
        "\\i⬛",
        "\\j🚧",
        "\\k🚙",
        "\\m🔢",
        "\\n🔺",
        "\\o⚪",
        "\\p⛅",
        "\\r🚻",
        "\\s🚢",
        "\\t🌪️",
        "\\u🚚",
        "\\v🚐",
        "\\w🌊",
        "\\y🌬️",
        "\\z🛖",
        "\\{🌫️",
    };
    private static final Map<String, String> ICONS = new HashMap<>();

    static {
        for (String entry : ENTRIES) ICONS.put(entry.substring(0, 2), entry.substring(2));
    }

    private AprsSymbolIcons() {
    }

    /** By table and code as they stand in the packet; a letter or digit as table is an overlay. */
    static String of(String symbol) {
        if (symbol == null || symbol.length() != 2) return UNKNOWN;
        String table = symbol.charAt(0) == '/' ? "/" : "\\";
        return ICONS.getOrDefault(table + symbol.charAt(1), UNKNOWN);
    }
}
