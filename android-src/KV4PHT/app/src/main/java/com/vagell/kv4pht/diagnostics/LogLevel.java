package com.vagell.kv4pht.diagnostics;

/** How much a line matters; {@link #DETAIL} is only written with detailed logging. */
enum LogLevel {
    DETAIL('D'), INFO('I'), WARNING('W'), ERROR('E');

    final char mark;

    LogLevel(char mark) {
        this.mark = mark;
    }

    static LogLevel of(char mark) {
        for (LogLevel level : values()) {
            if (level.mark == mark) {
                return level;
            }
        }
        return INFO;
    }
}
