package com.creeperyang.contactquests.test;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Publish complete evidence snapshots for the runner and the separate native client. */
final class ContactQuestsTestEvidence {
    private ContactQuestsTestEvidence() {}

    private static void replace(Path pending, Path destination) throws IOException {
        try {
            Files.move(pending, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(pending, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static void write(Path output, String text) throws IOException {
        Path absolute = output.toAbsolutePath();
        Files.createDirectories(absolute.getParent());
        Path pending = Files.createTempFile(absolute.getParent(), absolute.getFileName() + ".", ".pending");
        try {
            Files.writeString(pending, text);
            // A Windows reader can temporarily prevent replacement. Keep the last complete snapshot
            // visible and retry the same file, with at most 255 ms of backoff in the test harness.
            for (int delay = 1; ; delay *= 2) {
                try {
                    replace(pending, absolute);
                    return;
                } catch (AccessDeniedException busy) {
                    if (delay > 128) throw busy;
                    try {
                        Thread.sleep(delay);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        busy.addSuppressed(interrupted);
                        throw busy;
                    }
                }
            }
        } finally {
            Files.deleteIfExists(pending);
        }
    }
}
