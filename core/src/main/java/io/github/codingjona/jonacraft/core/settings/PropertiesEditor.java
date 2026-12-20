package io.github.codingjona.jonacraft.core.settings;

import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Changes single keys of an existing {@code .properties} file and nothing else. The line of the key is replaced in
 * place (with its own line ending) or, if the key is absent, appended; comments, blank lines, order, unknown keys
 * and every other byte stay as they are.
 *
 * <ul>
 * <li><b>Refused, file untouched:</b> a file that does not exist (never regenerated), is read-only, is not a regular
 * file, is over {@link #MAX_BYTES}, contains NUL (so UTF-16 too) or has a malformed {@code \}u escape.</li>
 * <li><b>Charset:</b> bytes that are valid UTF-8 are UTF-8, otherwise ISO-8859-1 (the format of
 * {@link Properties#load(java.io.InputStream)}); the file is written back in the same one. A UTF-8 byte order mark is
 * kept and not treated as part of the first key.</li>
 * <li><b>Symlinks:</b> the link is followed and the real file is replaced; the link itself stays a link.</li>
 * <li><b>Writing:</b> a temporary file in the real file's directory gets the original permissions, is written and
 * fsynced, then moved over the file atomically; it is deleted again if anything fails.</li>
 * <li>All edits of one call happen in one read-modify-write; calls on the same real file are serialised inside the
 * JVM. Another process editing at the same moment is not guarded against.</li>
 * </ul>
 */
public final class PropertiesEditor {
    public static final int MAX_BYTES = 256 * 1024;
    private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final ConcurrentHashMap<Path, Object> LOCKS = new ConcurrentHashMap<>();

    private PropertiesEditor() {}

    /** {@code configDir/file}, normalised; throws if it would leave the config directory. */
    public static Path resolveInside(Path configDir, String file) throws IOException {
        Path base = configDir.toAbsolutePath().normalize();
        Path resolved = base.resolve(file).normalize();
        if (!resolved.startsWith(base) || resolved.equals(base)) {
            throw new IOException("config file is outside the config directory: " + file);
        }
        return resolved;
    }

    /** Text, charset and BOM flag of a file as read. */
    record Doc(String text, Charset charset, boolean bom) {}

    /** Value of {@code key} (the last one wins, as in {@link Properties}); empty if absent. Refuses unparsable files. */
    public static Optional<String> read(Path file, String key) throws IOException {
        Doc doc = load(realFile(file));
        return Optional.ofNullable(parse(doc.text()).getProperty(key));
    }

    /** Applies all {@code changes} (key to value) in one atomic write. */
    public static void edit(Path file, Map<String, String> changes) throws IOException {
        if (changes.isEmpty()) return;
        Path real = realFile(file);
        if (!Files.isWritable(real)) throw new IOException("config file is read-only: " + real.getFileName());
        Object lock = LOCKS.computeIfAbsent(real, p -> new Object());
        synchronized (lock) {
            Doc doc = load(real);
            parse(doc.text());
            String result = apply(doc.text(), changes);
            if (result.equals(doc.text())) return;
            parse(result);                                   // never write something we could not read back
            byte[] body = encode(result, doc.charset());
            byte[] bytes = body;
            if (doc.bom()) {
                bytes = new byte[BOM.length + body.length];
                System.arraycopy(BOM, 0, bytes, 0, BOM.length);
                System.arraycopy(body, 0, bytes, BOM.length, body.length);
            }
            writeAtomically(real, bytes);
        }
    }

    private static void writeAtomically(Path real, byte[] bytes) throws IOException {
        Path tmp = Files.createTempFile(real.getParent(), real.getFileName() + ".", ".jctmp");
        try {
            try {
                Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(real);
                Files.setPosixFilePermissions(tmp, permissions);
            } catch (UnsupportedOperationException notPosix) {
                // no POSIX permissions on this file system: nothing to copy
            }
            try (FileChannel channel = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            try {
                Files.move(tmp, real, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException atomicUnsupported) {
                Files.move(tmp, real, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Follows symlinks; the target must be an existing regular file within the size limit. */
    private static Path realFile(Path file) throws IOException {
        Path real;
        try {
            real = file.toRealPath();
        } catch (NoSuchFileException e) {
            throw new IOException("config file does not exist: " + file.getFileName(), e);
        }
        if (!Files.isRegularFile(real)) throw new IOException("config file is not a regular file: " + file.getFileName());
        if (Files.size(real) > MAX_BYTES) throw new IOException("config file too large: " + file.getFileName());
        return real;
    }

    static Doc load(Path real) throws IOException {
        byte[] bytes = Files.readAllBytes(real);
        if (bytes.length > MAX_BYTES) throw new IOException("config file too large");
        for (byte b : bytes) if (b == 0) throw new IOException("config file contains NUL (UTF-16 is not supported)");
        boolean bom = bytes.length >= 3 && bytes[0] == BOM[0] && bytes[1] == BOM[1] && bytes[2] == BOM[2];
        int offset = bom ? 3 : 0;
        ByteBuffer content = ByteBuffer.wrap(bytes, offset, bytes.length - offset);
        try {
            return new Doc(StandardCharsets.UTF_8.newDecoder().decode(content).toString(), StandardCharsets.UTF_8, bom);
        } catch (CharacterCodingException notUtf8) {
            // The classic properties format: every byte is a character.
            return new Doc(new String(bytes, offset, bytes.length - offset, StandardCharsets.ISO_8859_1),
                    StandardCharsets.ISO_8859_1, bom);
        }
    }

    private static byte[] encode(String text, Charset charset) throws IOException {
        if (!charset.newEncoder().canEncode(text)) throw new IOException("text cannot be written in " + charset);
        return text.getBytes(charset);
    }

    /** Pure text transformation behind {@link #edit}. */
    public static String apply(String text, Map<String, String> changes) {
        for (Map.Entry<String, String> e : changes.entrySet()) {
            if (!e.getKey().matches("[A-Za-z0-9_.\\-]+")) throw new IllegalArgumentException("bad key " + e.getKey());
            String v = e.getValue();
            if (v == null || v.chars().anyMatch(c -> c < 0x20 || c == 0x7f || c == '\\' || c > 0x7e)) {
                throw new IllegalArgumentException("bad value for " + e.getKey());
            }
        }
        String eol = text.contains("\r\n") ? "\r\n" : "\n";
        List<String> out = new ArrayList<>(splitKeepingEndings(text));
        for (Map.Entry<String, String> e : changes.entrySet()) {
            String key = e.getKey();
            int last = -1;
            for (int i = 0; i < out.size(); i++) {
                int span = logicalLineSpan(out, i);
                if (key.equals(keyOf(out.get(i)))) last = i;
                i += span - 1;
            }
            String replacement = key + "=" + e.getValue();
            if (last >= 0) {
                int span = logicalLineSpan(out, last);
                String ending = endingOf(out.get(last + span - 1));
                for (int k = 1; k < span; k++) out.remove(last + 1);
                out.set(last, replacement + ending);
            } else {
                if (!out.isEmpty()) {
                    int n = out.size() - 1;
                    if (endingOf(out.get(n)).isEmpty()) out.set(n, out.get(n) + eol);
                }
                out.add(replacement + eol);
            }
        }
        return String.join("", out);
    }

    /** Number of physical lines of the logical line starting at {@code i} (backslash continuation). */
    private static int logicalLineSpan(List<String> lines, int i) {
        String first = stripEnding(lines.get(i)).stripLeading();
        if (first.startsWith("#") || first.startsWith("!")) return 1;
        int span = 1;
        while (i + span < lines.size() && endsWithOddBackslashes(stripEnding(lines.get(i + span - 1)))) span++;
        return span;
    }

    private static boolean endsWithOddBackslashes(String s) {
        int n = 0;
        for (int i = s.length() - 1; i >= 0 && s.charAt(i) == '\\'; i--) n++;
        return n % 2 == 1;
    }

    /** Key of a physical line that starts a logical line, or null for comments and blank lines. */
    private static String keyOf(String line) {
        String s = stripEnding(line).stripLeading();
        if (s.isEmpty() || s.startsWith("#") || s.startsWith("!")) return null;
        int end = 0;
        while (end < s.length()) {
            char c = s.charAt(end);
            if (c == '=' || c == ':' || c == ' ' || c == '\t' || c == '\f') break;
            if (c == '\\') end++;
            end++;
        }
        return s.substring(0, Math.min(end, s.length()));
    }

    private static List<String> splitKeepingEndings(String text) {
        List<String> lines = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                lines.add(text.substring(start, i + 1));
                start = i + 1;
            }
        }
        if (start < text.length()) lines.add(text.substring(start));
        return lines;
    }

    private static String endingOf(String line) {
        if (line.endsWith("\r\n")) return "\r\n";
        if (line.endsWith("\n")) return "\n";
        if (line.endsWith("\r")) return "\r";
        return "";
    }

    private static String stripEnding(String line) {
        return line.substring(0, line.length() - endingOf(line).length());
    }

    private static Properties parse(String text) throws IOException {
        Properties p = new Properties();
        try {
            p.load(new StringReader(text));
        } catch (IllegalArgumentException e) {
            throw new IOException("config file cannot be parsed: " + e.getMessage(), e);
        }
        return p;
    }
}
