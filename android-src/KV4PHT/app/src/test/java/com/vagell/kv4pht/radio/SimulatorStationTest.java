package com.vagell.kv4pht.radio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.dkaukov.aprs.parser.MessagePacket;
import io.github.dkaukov.aprs.parser.Parser;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The other station of the simulator, as the Apple app's {@code SimulatedStation} (ADR-0061). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SimulatorStationTest {
    private static byte[] frame(String tnc2) throws Exception {
        return Parser.parse(tnc2).toAX25Frame();
    }

    private static List<String> answers(String tnc2, SimulatorStation.Answering answer) throws Exception {
        SimulatorStation station = new SimulatorStation();
        station.setAnswering(answer, 10);
        return texts(station.answers(frame(tnc2)));
    }

    private static List<String> texts(List<SimulatorStation.Answer> answers) throws Exception {
        List<String> texts = new ArrayList<>();
        for (SimulatorStation.Answer answer : answers) {
            MessagePacket message = (MessagePacket) Parser.parseAX25(answer.packet).getPayload();
            String text = message.isAck() ? "ack" : message.isRej() ? "rej" : message.getMessageBody();
            texts.add(answer.delayMs + " " + Parser.parseAX25(answer.packet).getSourceCall() + " > "
                + message.getTargetCallsign().trim() + " " + text + " " + message.getMessageNumber());
        }
        return texts;
    }

    private static final String MESSAGE = "N0CALL>APRS::N1CALL   :Hello{7";

    @Test public void acknowledges() throws Exception {
        assertEquals(List.of("2000 N1CALL > N0CALL ack 7"),
            answers(MESSAGE, SimulatorStation.Answering.ACKNOWLEDGE));
    }

    @Test public void acknowledgesAndReplies() throws Exception {
        assertEquals(List.of("2000 N1CALL > N0CALL ack 7",
            "10000 N1CALL > N0CALL Test reply to your message 7 7"),
            answers(MESSAGE, SimulatorStation.Answering.ACKNOWLEDGE_AND_REPLY));
    }

    @Test public void repliesOnlyOnceToARepeat() throws Exception {
        SimulatorStation station = new SimulatorStation();
        station.setAnswering(SimulatorStation.Answering.ACKNOWLEDGE_AND_REPLY, 2);
        assertEquals(2, station.answers(frame(MESSAGE)).size());
        assertEquals(1, station.answers(frame(MESSAGE)).size());
    }

    @Test public void rejectsOrStaysQuiet() throws Exception {
        assertEquals(List.of("2000 N1CALL > N0CALL rej 7"), answers(MESSAGE, SimulatorStation.Answering.REJECT));
        assertTrue(answers(MESSAGE, SimulatorStation.Answering.NONE).isEmpty());
    }

    @Test public void answersOnlyNumberedMessagesToAStation() throws Exception {
        SimulatorStation.Answering acknowledge = SimulatorStation.Answering.ACKNOWLEDGE;
        assertTrue(answers("N0CALL>APRS::N1CALL   :no number", acknowledge).isEmpty());
        assertTrue(answers("N0CALL>APRS::BLN1CQ   :bulletin{3", acknowledge).isEmpty());
        assertTrue(answers("N0CALL>APRS::N1CALL   :ack4", acknowledge).isEmpty());
        assertTrue(answers("N0CALL>APRS:>status", acknowledge).isEmpty());
        assertTrue(new SimulatorStation().answers(new byte[] {1, 2, 3}).isEmpty());
    }

    @Test public void everyTestPacketCanBeReadAndUsesPlaceholders() throws Exception {
        for (SimulatorPacket packet : SimulatorPacket.values()) {
            assertEquals("N1CALL", Parser.parseAX25(packet.frame("N0CALL-7")).getSourceCall());
        }
        MessagePacket message = (MessagePacket) Parser.parseAX25(SimulatorPacket.MESSAGE.frame(""))
            .getPayload();
        assertEquals("N0CALL", message.getTargetCallsign().trim());
        assertEquals("Test message", message.getMessageBody());
    }
}
