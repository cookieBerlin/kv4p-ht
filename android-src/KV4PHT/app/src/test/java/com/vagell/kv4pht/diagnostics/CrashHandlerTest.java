package com.vagell.kv4pht.diagnostics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class CrashHandlerTest {
    @Test public void theSystemsHandlerRunsEvenWhenSavingFails() {
        AtomicInteger passedOn = new AtomicInteger();
        Thread.UncaughtExceptionHandler handler = DiagnosticsApplication.crashHandler(error -> {
            throw new IllegalStateException("disk");
        }, (thread, error) -> passedOn.incrementAndGet());

        assertThrows(IllegalStateException.class,
            () -> handler.uncaughtException(Thread.currentThread(), new RuntimeException()));
        assertEquals(1, passedOn.get());
    }
}
