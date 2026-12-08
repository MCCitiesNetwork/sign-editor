package com.minecraftcitiesnetwork.signeditor;

import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

public final class TestLogs {

    private TestLogs() {
    }

    /** A logger that appends every record to the list and prints nothing. */
    public static @NotNull Logger recordingInto(@NotNull List<LogRecord> records) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(@NotNull LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return logger;
    }
}
