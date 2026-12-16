package com.cactuslauncher.game;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32C;

/**
 * Incremental log reader: returns only complete lines appended after {@code offset}.
 * A shorter file than the offset means the log was truncated by a new launch, so reading restarts.
 */
public final class LogTail {
    public record Chunk(List<String> lines, long nextOffset, boolean reset, long checkpoint) {
        public Chunk { lines = List.copyOf(lines); }
    }

    private static final int CHECKPOINT_BYTES = 128;
    private static final System.Logger LOG = System.getLogger(LogTail.class.getName());

    private LogTail() {}

    static void capture(Process process, Path file) {
        try (var reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            try (var writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND, StandardOpenOption.WRITE)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    writer.write(line);
                    writer.newLine();
                    writer.flush();
                }
            } catch (IOException e) {
                LOG.log(System.Logger.Level.WARNING, "Не удалось записать лог игры: " + file, e);
                reader.transferTo(Writer.nullWriter());
            }
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Не удалось прочитать вывод процесса игры.", e);
        }
    }

    public static Chunk read(Path file, long offset, int maxBytes) throws IOException {
        return read(file, offset, maxBytes, -1);
    }

    public static Chunk read(Path file, long offset, int maxBytes, long checkpoint) throws IOException {
        if (maxBytes < 1) throw new IllegalArgumentException("Лимит чтения должен быть положительным.");
        try {
            var attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (attributes.isSymbolicLink()) throw new IOException("Файл лога не должен быть символической ссылкой.");
            if (!attributes.isRegularFile()) return new Chunk(List.of(), 0, offset != 0, -1);
            try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
                return read(channel, attributes.fileKey(), offset, maxBytes, checkpoint);
            }
        } catch (NoSuchFileException e) {
            return new Chunk(List.of(), 0, offset != 0, -1);
        }
    }

    private static Chunk read(FileChannel channel, Object fileKey, long offset, int maxBytes, long checkpoint)
            throws IOException {
        long size = channel.size();
        boolean reset = offset < 0 || offset > size
                || checkpoint >= 0 && checkpoint != checkpoint(channel, fileKey, offset);
        long start = reset ? 0 : offset;
        boolean skipPartialLine = false;
        if (size - start > maxBytes) {
            start = size - maxBytes;
            reset = true;
            skipPartialLine = !endsLine(channel, start);
        }
        int length = (int) (size - start);
        if (length == 0) {
            long marker = !reset && checkpoint >= 0 ? checkpoint : checkpoint(channel, fileKey, start);
            return new Chunk(List.of(), start, reset, marker);
        }
        ByteBuffer buffer = ByteBuffer.allocate(length);
        while (buffer.hasRemaining() && channel.read(buffer, start + buffer.position()) > 0) { }
        byte[] bytes = buffer.array();
        int read = buffer.position();
        int from = 0;
        if (skipPartialLine) {
            while (from < read && bytes[from] != '\n') from++;
            from = Math.min(read, from + 1);
        }
        int lastNewline = -1;
        for (int index = read - 1; index >= from; index--) if (bytes[index] == '\n') { lastNewline = index; break; }
        int end = lastNewline >= 0 ? lastNewline + 1 : (read - from >= maxBytes ? read : from);
        var decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE);
        String text = decoder.decode(ByteBuffer.wrap(bytes, from, end - from)).toString();
        List<String> lines = new ArrayList<>();
        if (!text.isEmpty()) {
            for (String line : text.split("\n", -1)) lines.add(line.endsWith("\r") ? line.substring(0, line.length() - 1) : line);
            if (text.endsWith("\n")) lines.remove(lines.size() - 1);
        }
        long nextOffset = start + end;
        return new Chunk(lines, nextOffset, reset, checkpoint(channel, fileKey, nextOffset));
    }

    private static long checkpoint(FileChannel channel, Object fileKey, long offset) throws IOException {
        if (offset == 0) return -1;
        CRC32C checksum = new CRC32C();
        if (fileKey != null) checksum.update(fileKey.toString().getBytes(StandardCharsets.UTF_8));
        ByteBuffer sample = ByteBuffer.allocate((int) Math.min(CHECKPOINT_BYTES, offset));
        updateCheckpoint(channel, sample, 0, checksum);
        if (offset > CHECKPOINT_BYTES) {
            sample.clear();
            updateCheckpoint(channel, sample, offset - CHECKPOINT_BYTES, checksum);
        }
        return checksum.getValue();
    }

    private static void updateCheckpoint(FileChannel channel, ByteBuffer sample, long start, CRC32C checksum) throws IOException {
        while (sample.hasRemaining() && channel.read(sample, start + sample.position()) > 0) { }
        checksum.update(sample.flip());
    }

    private static boolean endsLine(FileChannel channel, long position) throws IOException {
        if (position == 0) return true;
        ByteBuffer previous = ByteBuffer.allocate(1);
        return channel.read(previous, position - 1) == 1 && previous.get(0) == '\n';
    }
}
