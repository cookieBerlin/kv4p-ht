package com.vagell.kv4pht.ui;

import static org.junit.Assert.assertEquals;

import com.vagell.kv4pht.data.AprsHistory;
import io.github.dkaukov.aprs.AprsEvent;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The list as a file, in the columns of the Apple app (ADR-0057). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class AprsExportTest {
    private static final String HEADER =
        "Time,From,To,Type,Latitude,Longitude,Symbol,Device,Text,Internet only,Packet\r\n";

    private static AprsHistory.Exported exported(AprsEvent event, String raw) {
        return new AprsHistory.Exported(event, raw);
    }

    @Test public void theCsvQuotesWhatNeedsItAndKeepsFormulasText() {
        AprsEvent message = AprsEvent.builder().type(AprsEvent.MESSAGE_TYPE).fromCallsign("N0CALL")
            .toCallsign("BLN1CQ").body("=1+1, \"x\"").lastSeenMs(0).internetOnly(true).build();
        assertEquals(HEADER + "1970-01-01T00:00:00Z,N0CALL,BLN1CQ,Bulletin,,,,,\"'=1+1, \"\"x\"\"\",yes,raw\r\n",
            AprsExport.CSV.text(Collections.singletonList(exported(message, "raw"))));
    }

    @Test public void positionsAndWeatherAreInMetricUnits() {
        AprsEvent weather = AprsEvent.builder().type(AprsEvent.WEATHER_TYPE).fromCallsign("N2CALL")
            .positionLat(12.5).positionLong(-45.25).temperature(68).humidity(50).pressure(10132)
            .windForce(10).windDirection("N").rain(1).lastSeenMs(61_000).build();
        assertEquals(HEADER + "1970-01-01T00:01:01Z,N2CALL,,Weather,12.50000,-45.25000,,,"
            + "\"20 °C · 50 % · 1013 hPa\nWind N 16 km/h · Rain 25.4 mm\",no,\r\n",
            AprsExport.CSV.text(Collections.singletonList(exported(weather, null))));
    }

    @Test public void theRawFileHasOnePacketPerLine() {
        AprsEvent event = AprsEvent.builder().build();
        assertEquals("a\nb\n", AprsExport.RAW.text(Arrays.asList(
            exported(event, "a"), exported(event, null), exported(event, "b"))));
    }

    @Test public void unreadPacketsAreNamedByWhatTheyAre() {
        assertEquals("Telemetry", AprsExport.typeName(AprsEvent.builder().comment("Raw: T#001").build()));
        assertEquals("Query", AprsExport.typeName(AprsEvent.builder().comment("Raw: ?APRS?").build()));
        assertEquals("Unknown packet", AprsExport.typeName(AprsEvent.builder().comment("Raw: x").build()));
    }
}
