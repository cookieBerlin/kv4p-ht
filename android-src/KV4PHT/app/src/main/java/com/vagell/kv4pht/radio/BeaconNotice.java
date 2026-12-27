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

package com.vagell.kv4pht.radio;

import com.vagell.kv4pht.data.AppSetting;

import java.util.Map;

/**
 * Whether to tell the user that beacons have moved: a stored "Current" used to mean the tuned
 * channel and now counts as no choice.
 */
public final class BeaconNotice {
    private static final String LEGACY_CURRENT = "Current";

    private BeaconNotice() {
    }

    /** Judges the connected radio's band only: the upgrade stored "Current" for both. */
    public static boolean isDue(RadioAudioService.RadioModuleType band, Map<String, String> settings) {
        return Boolean.parseBoolean(settings.get(AppSetting.SETTING_APRS_BEACON_POSITION))
            && !Boolean.parseBoolean(settings.get(AppSetting.SETTING_BEACON_NOTICE_SEEN))
            && LEGACY_CURRENT.equals(stored(band, settings));
    }

    private static String stored(RadioAudioService.RadioModuleType band, Map<String, String> settings) {
        if (band == RadioAudioService.RadioModuleType.UHF) {
            return settings.get(AppSetting.SETTING_APRS_UHF_BEACON_FREQUENCY);
        }
        if (band != RadioAudioService.RadioModuleType.VHF) {
            return null; // No radio yet: ask again once it is known.
        }
        String vhf = settings.get(AppSetting.SETTING_APRS_VHF_BEACON_FREQUENCY);
        return vhf != null ? vhf : settings.get(AppSetting.SETTING_APRS_BEACON_FREQUENCY);
    }
}
