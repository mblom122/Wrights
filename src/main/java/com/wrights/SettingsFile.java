package com.wrights;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.jetbrains.annotations.Nullable;

/** Remembers a settings file as it was last read, to tell whether somebody has edited it since. */
final class SettingsFile {
    @Nullable
    private Path file;
    @Nullable
    private byte[] last;

    synchronized void read(@Nullable Path file) {
        this.file = file;
        last = bytes();
    }

    /** Also when there is no file, or it can't be read. */
    synchronized boolean edited() {
        byte[] now = bytes();
        return now == null || !Arrays.equals(now, last);
    }

    @Nullable
    private byte[] bytes() {
        try {
            return file == null ? null : Files.readAllBytes(file);
        } catch (IOException unreadable) {
            return null;
        }
    }
}
