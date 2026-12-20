package io.github.codingjona.jonacraft.core.settings;

import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Changes single keys of an existing {@code .properties} file and nothing else. The line of the key is replaced in
 * place (with its own line ending) or, if the key is absent, appended; comments, blank lines, order, unknown keys
 * and every other byte stay as they are. A file that cannot be parsed (invalid UTF-8, NUL bytes, a malformed escape,
 * too large) or that does not exist is refused and left untouched; a file is never regenerated. All edits of one
 * call happen in one read-modify-write, and calls on the same file are serialised inside the JVM.
 */
public final class PropertiesEditor {
    public static final int MAX_BYTES = 256 * 1024;
    private static final ConcurrentHashMap<Path, Object> LOCKS = new ConcurrentHashMap<>();

    private PropertiesEditor() {}

    /** Value of {@code key} (the last one wins, as in {@link Properties}); empty if absent. Refuses unparsable files. */
    public static Optional<String> read(Path file, String key) throws IOException {
        Properties p = parse(decode(Files.readAllBytes(checkSize(file))));
        return Optional.ofNullable(p.getProperty(key));
    }

    /** Applies all {@code changes} (key to value) in one atomic write. */
    public static void edit(Path file, Map<String, String> changes) throws IOException {
        if (changes.isEmpty()) return;
        Object lock = LOCKS.computeIfAbsent(file.toAbsolutePath().normalize(), p -> new Object());
        synchronized (lock) {
            String text = decode(Files.readAllBytes(checkSize(file)));
            parse(text);
            String result = apply(text, changes);
            if (result.equals(text)) return;
            parse(result);                                   // never write something we could not read back
            byte[] bytes = result.getBytes(StandardCharsets.UTF_8);
            Path tmp = file.resolveSibling(file.getFileName() + ".jctmp");
            Files.write(tmp, bytes);
            try {
                Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /** Pure text transformation behind {@link #edit}. */
    public static String apply(String text, Map<String, String> changes) {
        for (Map.Entry<String, String> e : changes.entrySet()) {
            if (!e.getKey().matches("[A-Za-z0-9_.\\-]+")) throw new IllegalArgumentException("bad key " + e.getKey());
            String v = e.getValue();
            if (v == null || v.chars().anyMatch(c -> c < 0x20 || c == 0x7f || c == '\\')) {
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

    private static Path checkSize(Path file) throws IOException {
        if (!Files.isRegularFile(file)) throw new IOException("config file does not exist: " + file.getFileName());
        if (Files.size(file) > MAX_BYTES) throw new IOException("config file too large: " + file.getFileName());
        return file;
    }

    private static String decode(byte[] bytes) throws IOException {
        if (bytes.length > MAX_BYTES) throw new IOException("config file too large");
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw new IOException("config file is not valid UTF-8", e);
        }
    }

    private static Properties parse(String text) throws IOException {
        if (text.indexOf('\0') >= 0) throw new IOException("config file contains NUL");
        Properties p = new Properties();
        try {
            p.load(new StringReader(text));
        } catch (IllegalArgumentException e) {
            throw new IOException("config file cannot be parsed: " + e.getMessage(), e);
        }
        return p;
    }
}
