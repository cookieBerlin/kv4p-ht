package com.vagell.kv4pht.radio;

import io.github.dkaukov.aprs.AprsController;
import io.github.dkaukov.aprs.parser.APRSPacket;
import io.github.dkaukov.aprs.parser.MessagePacket;
import io.github.dkaukov.aprs.parser.Parser;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The other station of a message sent over the simulator, so that chats can be tried without a radio; the Apple app's
 * {@code SimulatedStation} (ADR-0061). It hears what the simulated radio transmits.
 */
public final class SimulatorStation {
    /** How the station answers a message. */
    public enum Answering { ACKNOWLEDGE, ACKNOWLEDGE_AND_REPLY, REJECT, NONE }

    /** A packet the station sends, without FCS, and how long after the message. */
    static final class Answer {
        final long delayMs;
        final byte[] packet;

        Answer(long delayMs, byte[] packet) {
            this.delayMs = delayMs;
            this.packet = packet;
        }
    }

    private static final long ACKNOWLEDGEMENT_DELAY_MS = 2_000;

    private volatile Answering answering = Answering.ACKNOWLEDGE;
    private volatile int replyDelaySeconds = 10;
    /** The messages heard, so that a repeat gets an acknowledgement again but no second reply. */
    private final Set<String> heard = new HashSet<>();

    /** Takes effect at once. */
    void setAnswering(Answering answering, int replyDelaySeconds) {
        this.answering = answering;
        this.replyDelaySeconds = replyDelaySeconds;
    }

    static String addressee(String callsign) {
        return String.format(Locale.US, "%-9s", callsign);
    }

    /** What the station sends for a transmitted packet. */
    synchronized List<Answer> answers(byte[] transmitted) {
        List<Answer> answers = new ArrayList<>();
        try {
            APRSPacket packet = Parser.parseAX25(transmitted);
            Object data = packet.getPayload();
            if (!(data instanceof MessagePacket)) {
                return answers;
            }
            MessagePacket message = (MessagePacket) data;
            String number = message.getMessageNumber();
            String target = message.getTargetCallsign().trim();
            if (message.isAck() || message.isRej() || number == null || number.isEmpty()
                    || !AprsController.requiresAcknowledgement(target)) {
                return answers;
            }
            String header = target + ">APRS::" + addressee(packet.getSourceCall()) + ":";
            boolean first = heard.add(target + " " + packet.getSourceCall() + " " + number);
            if (answering == Answering.ACKNOWLEDGE || answering == Answering.ACKNOWLEDGE_AND_REPLY) {
                answers.add(answer(ACKNOWLEDGEMENT_DELAY_MS, header + "ack" + number));
            }
            if (answering == Answering.ACKNOWLEDGE_AND_REPLY && first) {
                answers.add(answer(replyDelaySeconds * 1000L,
                    header + "Test reply to your message " + number + "{" + number));
            } else if (answering == Answering.REJECT) {
                answers.add(answer(ACKNOWLEDGEMENT_DELAY_MS, header + "rej" + number));
            }
        } catch (Exception e) {
            // Not an APRS packet: the station stays quiet.
        }
        return answers;
    }

    private static Answer answer(long delayMs, String tnc2) throws Exception {
        return new Answer(delayMs, Parser.parse(tnc2).toAX25Frame());
    }
}
