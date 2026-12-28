package com.vagell.kv4pht.diagnostics;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * The log and crash reports on the device (ADR-0059): files named by their day, at most 8 of 1 MB,
 * for 7 days, and up to 5 crashes. Every line passes the filter; an error is told by its class and
 * frames, never by its text.
 */
final class DiagnosticStore {
    private static final int MAX_FILES = 8;
    /** Detailed lines are many, so they have their own room and never push out the others. */
    private static final int MAX_DETAIL_FILES = 2;
    private static final int MAX_FILE_BYTES = 1_000_000;
    private static final int MAX_LINE_CHARS = 2_000;
    private static final int MAX_DAYS = 7;
    private static final int MAX_CRASHES = 5;
    private static final DateTimeFormatter TIME =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT);
    private static final Pattern PATH = Pattern.compile("(?<![\\w.])/[\\w.~-]+(/[\\w.~-]*)+");
    private static final Pattern TOKEN = Pattern.compile("rbu\\w*_[\\w-]+");
    private static final Pattern PASSCODE = Pattern.compile("(?i)(pass(?:code)?[ =:]+)-?\\d+");
    private static final Pattern ADDRESS = Pattern.compile("(?i)\\b([0-9a-f]{2}:){5}[0-9a-f]{2}\\b");

    private final File logs;
    private final File details;
    private final File crashes;
    private final File newCrash;
    private final File firmware;
    private final File detailed;
    private final Supplier<LocalDateTime> clock;
    private final List<Consumer<String>> listeners = new CopyOnWriteArrayList<>();
    /** When detailed logging ends; null while it is off. */
    private volatile LocalDateTime detailedUntil;

    DiagnosticStore(File directory, Supplier<LocalDateTime> clock) {
        logs = new File(directory, "logs");
        details = new File(directory, "details");
        crashes = new File(directory, "crashes");
        newCrash = new File(directory, "new-crash");
        firmware = new File(directory, "firmware.txt");
        detailed = new File(directory, "detailed-until");
        this.clock = clock;
        if (detailed.exists()) {
            try {
                detailedUntil = LocalDateTime.parse(read(detailed));
            } catch (DateTimeParseException e) {
                delete(detailed);
            }
        }
    }

    static String filtered(String text) {
        String result = PATH.matcher(text).replaceAll("[path]");
        result = TOKEN.matcher(result).replaceAll("[token]");
        result = PASSCODE.matcher(result).replaceAll("$1[secret]");
        return ADDRESS.matcher(result).replaceAll("[address]");
    }

    void append(String category, String message) {
        append(LogLevel.INFO, category, message);
    }

    synchronized void append(LogLevel level, String category, String message) {
        if (level == LogLevel.DETAIL && !isDetailed()) {
            return;
        }
        LocalDateTime now = clock.get();
        String text = filtered(message.length() > MAX_LINE_CHARS
            ? message.substring(0, MAX_LINE_CHARS) : message).replace('\n', ' ');
        String entry = TIME.format(now) + " " + level.mark + " " + category + ": " + text;
        byte[] line = (entry + "\n").getBytes(StandardCharsets.UTF_8);
        File target = level == LogLevel.DETAIL ? details : logs;
        if (!target.isDirectory() && !target.mkdirs()) {
            return;
        }
        File file = fileFor(target, now.toLocalDate(), line.length);
        boolean isNew = !file.exists();
        write(file, line, true);
        if (isNew) {
            prune(target, level == LogLevel.DETAIL ? MAX_DETAIL_FILES : MAX_FILES, now.toLocalDate());
        }
        for (Consumer<String> listener : listeners) {
            listener.accept(entry);
        }
    }

    /** Detailed logging ends by itself after a day. */
    synchronized void setDetailed(boolean on) {
        detailedUntil = on ? clock.get().plusDays(1) : null;
        File directory = detailed.getParentFile();
        if (!on) {
            delete(detailed);
        } else if (directory != null && (directory.isDirectory() || directory.mkdirs())) {
            write(detailed, detailedUntil.toString().getBytes(StandardCharsets.UTF_8), false);
        }
    }

    /** Without the lock: asked for every packet. */
    boolean isDetailed() {
        LocalDateTime until = detailedUntil;
        return until != null && clock.get().isBefore(until);
    }

    /** The log so far, then every new line to {@code listener}, with none lost or twice. */
    synchronized String follow(int maxBytes, Consumer<String> listener) {
        String sofar = log(maxBytes);
        listeners.add(listener);
        return sofar;
    }

    void addListener(Consumer<String> listener) {
        listeners.add(listener);
    }

    void removeListener(Consumer<String> listener) {
        listeners.remove(listener);
    }

    synchronized long size() {
        long size = 0;
        for (File directory : new File[] {logs, details}) {
            for (File file : sorted(directory)) {
                size += file.length();
            }
        }
        return size;
    }

    /** The day's last part, or the next one when the line would not fit. */
    private static File fileFor(File directory, LocalDate day, int bytes) {
        int part = 0;
        for (File file : sorted(directory)) {
            if (file.getName().startsWith(day.toString())) {
                part = Integer.parseInt(file.getName().substring(11, 15));
            }
        }
        File file = part(directory, day, part);
        return file.length() + bytes > MAX_FILE_BYTES ? part(directory, day, part + 1) : file;
    }

    private static File part(File directory, LocalDate day, int part) {
        return new File(directory, String.format(Locale.ROOT, "%s-%04d.log", day, part));
    }

    /** Ages come from the names, so no file dates are read. */
    private static void prune(File directory, int maxFiles, LocalDate today) {
        List<File> files = new ArrayList<>(Arrays.asList(sorted(directory)));
        String oldest = today.minusDays(MAX_DAYS - 1L).toString();
        int excess = files.size() - maxFiles;
        for (int i = 0; i < files.size(); i++) {
            if (i < excess || files.get(i).getName().compareTo(oldest) < 0) {
                delete(files.get(i));
            }
        }
    }

    /**
     * The last {@code maxBytes} of the log, from the start of a line. Detailed lines get at most a
     * quarter of it, so that they do not crowd out the rest.
     */
    synchronized String log(int maxBytes) {
        String detail = tail(details, maxBytes / 4);
        return merged(tail(logs, maxBytes - detail.length()), detail);
    }

    private static String tail(File directory, int maxBytes) {
        StringBuilder all = new StringBuilder();
        File[] files = sorted(directory);
        long kept = 0;
        int first = files.length;
        while (first > 0 && kept < maxBytes) {
            kept += files[--first].length();
        }
        for (int i = first; i < files.length; i++) {
            all.append(read(files[i]));
        }
        if (all.length() <= maxBytes) {
            return all.toString();
        }
        int cut = all.length() - maxBytes;
        int start = all.indexOf("\n", cut - 1) + 1;
        return all.substring(start);
    }

    /** Both in the order of their times, which start every line. */
    private static String merged(String first, String second) {
        if (first.isEmpty() || second.isEmpty()) {
            return first + second;
        }
        List<String> lines = new ArrayList<>(Arrays.asList(first.split("\n")));
        lines.addAll(Arrays.asList(second.split("\n")));
        lines.sort(Comparator.comparing(line -> line.substring(0, Math.min(23, line.length()))));
        return String.join("\n", lines) + "\n";
    }

    synchronized void saveCrash(String summary, Throwable error) {
        if (!crashes.isDirectory() && !crashes.mkdirs()) {
            return;
        }
        LocalDateTime now = clock.get();
        StringBuilder report = new StringBuilder(TIME.format(now)).append(' ')
            .append(filtered(summary)).append('\n');
        Throwable cause = error;
        for (int depth = 0; cause != null && depth < 5; depth++, cause = cause.getCause()) {
            report.append(depth == 0 ? "" : "Caused by: ").append(cause.getClass().getName()).append('\n');
            StackTraceElement[] frames = cause.getStackTrace();
            for (int i = 0; i < frames.length && i < 40; i++) {
                report.append("  at ").append(frames[i]).append('\n');
            }
        }
        String name = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(now);
        write(new File(crashes, name + ".txt"), report.toString().getBytes(StandardCharsets.UTF_8), false);
        write(newCrash, new byte[0], false);
        File[] files = sorted(crashes);
        for (int i = 0; i < files.length - MAX_CRASHES; i++) {
            delete(files[i]);
        }
    }

    synchronized String crashes() {
        StringBuilder all = new StringBuilder();
        for (File file : sorted(crashes)) {
            all.append(read(file)).append('\n');
        }
        return all.toString();
    }

    synchronized boolean takeNewCrash() {
        return newCrash.delete();
    }

    synchronized void rememberFirmware(String description) {
        File directory = firmware.getParentFile();
        if (directory != null && (directory.isDirectory() || directory.mkdirs())) {
            write(firmware, filtered(description).getBytes(StandardCharsets.UTF_8), false);
        }
    }

    synchronized String lastFirmware() {
        return firmware.exists() ? read(firmware) : "";
    }

    /** Log and crashes; the firmware of the last radio is no log and stays for the next report. */
    synchronized void deleteAll() {
        for (File file : sorted(logs)) {
            delete(file);
        }
        for (File file : sorted(details)) {
            delete(file);
        }
        for (File file : sorted(crashes)) {
            delete(file);
        }
        delete(newCrash);
    }

    private static File[] sorted(File directory) {
        File[] files = directory.listFiles();
        if (files == null) {
            return new File[0];
        }
        Arrays.sort(files);
        return files;
    }

    private static String read(File file) {
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static void write(File file, byte[] bytes, boolean append) {
        try (OutputStream out = new FileOutputStream(file, append)) {
            out.write(bytes);
        } catch (IOException e) {
            // A full disk costs the log, never the app.
        }
    }

    private static void delete(File file) {
        if (file.exists() && !file.delete()) {
            file.deleteOnExit();
        }
    }
}
