package com.vagell.kv4pht.radio;

import io.github.dkaukov.aprs.parser.Parser;

/** An APRS packet the simulator can receive, with placeholder data only; the Apple app's {@code SimulatedPacket}. */
public enum SimulatorPacket {
    MESSAGE, POSITION, OBJECT, WEATHER, STATUS;

    /** The packet in TNC2 form; a message goes to {@code callsign}, or to a placeholder without one. */
    private String tnc2(String callsign) {
        switch (this) {
            case MESSAGE:
                String recipient = callsign.isEmpty() ? "N0CALL" : callsign;
                return "N1CALL>APRS::" + SimulatorStation.addressee(recipient) + ":Test message";
            case POSITION:
                return "N1CALL>APRS:=4903.50N/07201.75W-Test position";
            case OBJECT:
                return "N1CALL>APRS:;TESTOBJ  *111111z4903.50N/07201.75W-Test object";
            case WEATHER:
                return "N1CALL>APRS:=4903.50N/07201.75W_220/004g005t077r000p000P000h50b09900";
            default:
                return "N1CALL>APRS:>Test status";
        }
    }

    /** AX.25 without FCS. */
    byte[] frame(String callsign) {
        try {
            return Parser.parse(tnc2(callsign)).toAX25Frame();
        } catch (Exception e) {
            throw new IllegalStateException("The test packet cannot be built", e);
        }
    }
}
