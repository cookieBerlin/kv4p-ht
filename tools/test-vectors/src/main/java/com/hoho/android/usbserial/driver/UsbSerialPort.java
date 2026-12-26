package com.hoho.android.usbserial.driver;

import java.io.IOException;
import java.util.EnumSet;

/**
 * Stub of the usb-serial-for-android port (the dependency in android-src/KV4PHT/app/build.gradle) with the members
 * `UsbFlasherTransport` uses.
 */
public interface UsbSerialPort {
    int DATABITS_8 = 8;
    int PARITY_NONE = 0;
    int STOPBITS_1 = 1;

    enum ControlLine { RTS, CTS, DTR, DSR, CD, RI }

    void write(byte[] src, int length, int timeout) throws IOException;

    void setParameters(int baudRate, int dataBits, int stopBits, int parity) throws IOException;

    void setControlLines(EnumSet<ControlLine> lines) throws IOException;
}
