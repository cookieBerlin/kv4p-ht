/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2024 Vance Vagell

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program. If not, see <http://www.gnu.org/licenses/>.
*/

package com.vagell.kv4pht.radio;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.vagell.kv4pht.data.AppSetting;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class BeaconNoticeTest {
    private static Map<String, String> settings(String... pairs) {
        Map<String, String> settings = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) settings.put(pairs[i], pairs[i + 1]);
        return settings;
    }

    private final RadioAudioService.RadioModuleType vhf = RadioAudioService.RadioModuleType.VHF;
    private final RadioAudioService.RadioModuleType uhf = RadioAudioService.RadioModuleType.UHF;

    @Test public void onlyTheConnectedBandCounts() {
        Map<String, String> explicitVhf = settings(AppSetting.SETTING_APRS_BEACON_POSITION, "true",
            AppSetting.SETTING_APRS_VHF_BEACON_FREQUENCY, "144.3900",
            AppSetting.SETTING_APRS_UHF_BEACON_FREQUENCY, "Current",
            AppSetting.SETTING_APRS_BEACON_FREQUENCY, "Current");
        assertFalse(BeaconNotice.isDue(vhf, explicitVhf));
        assertTrue(BeaconNotice.isDue(uhf, explicitVhf));
        assertFalse(BeaconNotice.isDue(RadioAudioService.RadioModuleType.UNKNOWN, explicitVhf));
    }

    @Test public void dueForABeaconingUserWithAStoredCurrent() {
        assertTrue(BeaconNotice.isDue(vhf, settings(AppSetting.SETTING_APRS_BEACON_POSITION, "true",
            AppSetting.SETTING_APRS_VHF_BEACON_FREQUENCY, "Current")));
        assertTrue(BeaconNotice.isDue(uhf, settings(AppSetting.SETTING_APRS_BEACON_POSITION, "true",
            AppSetting.SETTING_APRS_UHF_BEACON_FREQUENCY, "Current")));
        assertTrue(BeaconNotice.isDue(vhf, settings(AppSetting.SETTING_APRS_BEACON_POSITION, "true",
            AppSetting.SETTING_APRS_BEACON_FREQUENCY, "Current")));
    }

    @Test public void notDueOtherwise() {
        assertFalse(BeaconNotice.isDue(vhf, settings(AppSetting.SETTING_APRS_VHF_BEACON_FREQUENCY, "Current")));
        assertFalse(BeaconNotice.isDue(vhf, settings(AppSetting.SETTING_APRS_BEACON_POSITION, "true")));
        assertFalse(BeaconNotice.isDue(vhf, settings(AppSetting.SETTING_APRS_BEACON_POSITION, "true",
            AppSetting.SETTING_APRS_VHF_BEACON_FREQUENCY, BeaconFrequency.TUNED)));
        assertFalse(BeaconNotice.isDue(vhf, settings(AppSetting.SETTING_APRS_BEACON_POSITION, "true",
            AppSetting.SETTING_APRS_VHF_BEACON_FREQUENCY, "Current",
            AppSetting.SETTING_BEACON_NOTICE_SEEN, "true")));
    }
}
