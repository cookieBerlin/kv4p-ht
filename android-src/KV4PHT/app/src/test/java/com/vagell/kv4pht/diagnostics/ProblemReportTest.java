package com.vagell.kv4pht.diagnostics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
public class ProblemReportTest {
    @Test public void theCallsignIsReplacedInAnyCaseAndWithAnySsid() {
        assertEquals("[callsign] [callsign] [callsign] XN0CALLX",
            ProblemReport.withoutCallsign("N0CALL n0call-7 N0CALL-15 XN0CALLX", "N0CALL-9"));
    }

    @Test public void withoutACallsignNothingIsReplaced() {
        assertEquals("abc", ProblemReport.withoutCallsign("abc", ""));
    }

    @Test public void theReportNamesVersionsAndSaysWhatIsMissing() {
        String report = ProblemReport.text("App: 1.0\n", "", "", "heard N0CALL", "N0CALL");

        assertTrue(report.contains("App: 1.0"));
        assertTrue(report.contains("Firmware: no radio connected yet"));
        assertFalse(report.contains("== Crashes =="));
        assertTrue(report.contains("== Log ==\nheard [callsign]"));
    }

    @Test public void theIssueHoldsVersionsAndNoLog() {
        String url = ProblemReport.issueUrl("App: 1.0\n", "19, VHF");

        assertTrue(url.startsWith("https://github.com/cookieBerlin/kv4p-ht/issues/new?"));
        assertTrue(url.contains("App%3A%201.0"));
        assertTrue(url.contains("19%2C%20VHF"));
        assertTrue(url.contains("public"));
    }
}
