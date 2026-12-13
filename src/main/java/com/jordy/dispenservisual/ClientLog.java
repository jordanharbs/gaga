package com.jordy.dispenservisual;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** In-menu log (shown in the Logs tab). Nothing is ever sent to the chat. */
public final class ClientLog {
    public static final int INFO = 0xFFE8E8F2;
    public static final int GOOD = 0xFF4ADE80;
    public static final int BAD = 0xFFF87171;
    public static final int ACCENT = 0xFFB9A2FF;

    public record Entry(String time, String msg, int color) {}

    private static final List<Entry> ENTRIES = new ArrayList<>();
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private ClientLog() {}

    public static synchronized void add(String msg, int color) {
        ENTRIES.add(new Entry(LocalTime.now().format(FMT), msg, color));
        while (ENTRIES.size() > 300) ENTRIES.remove(0);
    }

    public static void info(String msg) { add(msg, INFO); }
    public static void good(String msg) { add(msg, GOOD); }
    public static void bad(String msg) { add(msg, BAD); }

    /** Oldest first. */
    public static synchronized List<Entry> snapshot() {
        return new ArrayList<>(ENTRIES);
    }

    public static synchronized void clear() {
        ENTRIES.clear();
    }
}
