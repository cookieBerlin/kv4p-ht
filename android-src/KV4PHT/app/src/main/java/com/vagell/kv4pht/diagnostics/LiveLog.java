package com.vagell.kv4pht.diagnostics;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The lines of the live view, at most 2000, and which of them are shown. */
final class LiveLog {
    private static final int MAX_LINES = 2_000;
    private static final Pattern LINE = Pattern.compile("^\\S+ \\S+ ([DIWE]) ([^:]+): ");

    private final Deque<String> lines = new ArrayDeque<>();
    private LogLevel minimum = LogLevel.DETAIL;
    private String category = "";
    private String query = "";

    void add(String line) {
        lines.add(line);
        while (lines.size() > MAX_LINES) {
            lines.removeFirst();
        }
    }

    void clear() {
        lines.clear();
    }

    /** An empty category or query means all. */
    void filter(LogLevel minimum, String category, String query) {
        this.minimum = minimum;
        this.category = category;
        this.query = query.toLowerCase(Locale.ROOT);
    }

    boolean isFiltered() {
        return minimum != LogLevel.DETAIL || !category.isEmpty() || !query.isEmpty();
    }

    List<String> shown() {
        List<String> shown = new ArrayList<>();
        for (String line : lines) {
            if (matches(line)) {
                shown.add(line);
            }
        }
        return shown;
    }

    Set<String> categories() {
        Set<String> categories = new TreeSet<>();
        for (String line : lines) {
            Matcher matcher = LINE.matcher(line);
            if (matcher.find()) {
                categories.add(matcher.group(2));
            }
        }
        return categories;
    }

    private boolean matches(String line) {
        Matcher matcher = LINE.matcher(line);
        if (!matcher.find()) {
            return !isFiltered();
        }
        return LogLevel.of(matcher.group(1).charAt(0)).compareTo(minimum) >= 0
            && (category.isEmpty() || category.equals(matcher.group(2)))
            && line.toLowerCase(Locale.ROOT).contains(query);
    }
}
