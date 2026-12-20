package io.github.codingjona.jonacraft.core;

import io.github.codingjona.jonacraft.core.settings.PropertiesEditor;
import io.github.codingjona.jonacraft.core.settings.SettingDescriptor;
import io.github.codingjona.jonacraft.core.settings.SettingType;
import io.github.codingjona.jonacraft.core.settings.SettingsLayout;
import io.github.codingjona.jonacraft.core.settings.SettingsRegistry;
import io.github.codingjona.jonacraft.core.settings.SettingsSession;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

/** Dependency-free self-test of the settings registry, descriptors, file editor, session and layout. */
public final class SettingsSelfTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        clamping();
        parity();
        choicesAliasesAndBooleans();
        registry();
        wrongTypes();
        filePaths();
        editorKeepsEverythingElse();
        editorRefusals();
        editorCharsets();
        editorFileSystem();
        twoKeysAndConcurrency();
        sessionRoundTrip();
        sessionRobustness();
        sessionCancelAndRetry();
        dependencies();
        layout();
        modMenuIsolation();
        System.out.println("SettingsSelfTest passed: " + checks + " checks");
    }

    private static Map<String, Object> map(String id, String module, String type, String def, String file, String key) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("module", module); m.put("label", module + ".label." + id);
        m.put("type", type); m.put("default", def);
        if (file != null) { m.put("file", file); m.put("key", key); }
        return m;
    }

    private static void clamping() {
        Map<String, Object> m = map("a", "m", "int", "10", "m.properties", "a");
        m.put("min", 2); m.put("max", 40); m.put("auto", true);
        SettingDescriptor d = SettingDescriptor.fromMap(m);
        eq("2", d.normalize("-5"));
        eq("2", d.normalize("0"));
        eq("40", d.normalize("999"));
        eq("17", d.normalize(" 17 "));
        eq("auto", d.normalize("AUTO"));
        eq("auto", d.normalize(""));                                    // furniture-style readers: blank and profile are auto
        eq("auto", d.normalize("profile"));
        eq("10", d.valueOrDefault("junk"));
        eq("10", d.valueOrDefault(null));
        throwsIae(() -> d.normalize("abc"));
        throwsIae(() -> d.normalize("5.5"));                            // a reader's parseInt rejects a fraction
        SettingDescriptor dec = SettingDescriptor.fromMap(map("b", "m", "decimal", "0.5", "m.properties", "b"));
        eq("1", dec.normalize("7"));
        eq("0", dec.normalize("-1"));
        eq("0.33", dec.normalize("0.333"));
        eq("1", dec.normalize("Infinity"));                             // building's reader clamps infinity
        eq("0", dec.normalize("-Infinity"));
        throwsIae(() -> dec.normalize("NaN"));
        Map<String, Object> noAuto = map("c", "m", "int", "5", "m.properties", "c");
        noAuto.put("min", 1); noAuto.put("max", 9);
        throwsIae(() -> SettingDescriptor.fromMap(noAuto).normalize("auto"));
        throwsIae(() -> SettingDescriptor.fromMap(noAuto).normalize(""));
        throwsIae(() -> SettingDescriptor.fromMap(map("d", "m", "int", "x", "m.properties", "d")));
    }

    /** What the screen shows must be what the module's reader makes of the file. */
    private static void parity() {
        SettingDescriptor strict = SettingDescriptor.fromMap(map("s", "m", "boolean", "true", "m.properties", "s"));
        for (String bad : List.of("on", "off", "yes", "no", "1", "0", "", "maybe", "tru")) {
            check(strict.unreadable(bad));
            eq("true", strict.valueOrDefault(bad));                      // shows the default
        }
        eq("false", strict.valueOrDefault(" FALSE "));
        check(!strict.unreadable(null));
        Map<String, Object> lenientMap = map("l", "m", "boolean", "true", "m.properties", "l");
        lenientMap.put("lenient", true);
        SettingDescriptor lenient = SettingDescriptor.fromMap(lenientMap);
        eq("false", lenient.normalize("off"));
        eq("false", lenient.normalize("0"));
        eq("true", lenient.normalize("Yes"));
        throwsIae(() -> lenient.normalize("maybe"));
        SettingDescriptor dec = SettingDescriptor.fromMap(map("b", "m", "decimal", "0.5", "m.properties", "b"));
        check(dec.unreadable("0,7"));                                     // the readers' parseDouble rejects a comma
        eq("0.5", dec.valueOrDefault("0,7"));
        // plain digits only, whatever the JVM default locale is
        java.util.Locale before = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.GERMANY);
            eq("0.7", dec.normalize("0.7"));
            eq("0.33", dec.normalize("0.333"));
        } finally {
            java.util.Locale.setDefault(before);
        }
    }

    private static void choicesAliasesAndBooleans() {
        Map<String, Object> m = map("p", "core", "choice", "balanced", "core.properties", "profile");
        m.put("choices", List.of("performance", "balanced", "ultra")); m.put("restart", true);
        m.put("aliases", Map.of("low", "performance", "medium", "balanced", "default", "balanced", "high", "ultra"));
        SettingDescriptor d = SettingDescriptor.fromMap(m);
        check(d.needsRestart());
        eq("ultra", d.normalize("ULTRA"));
        eq("performance", d.normalize("low"));
        eq("ultra", d.normalize(" High "));
        eq("balanced", d.normalize("default"));
        throwsIae(() -> d.normalize("fast"));
        eq("balanced", d.valueOrDefault("fast"));
        check(d.unreadable("fast"));
        check(!d.unreadable("low"));
        Map<String, Object> badAlias = new LinkedHashMap<>(m);
        badAlias.put("aliases", Map.of("low", "nowhere"));
        throwsIae(() -> SettingDescriptor.fromMap(badAlias));
        SettingDescriptor b = SettingDescriptor.fromMap(map("q", "core", "boolean", "true", "core.properties", "q"));
        check(!b.needsRestart());
        Map<String, Object> noChoices = map("r", "core", "choice", "x", "core.properties", "r");
        throwsIae(() -> SettingDescriptor.fromMap(noChoices));
    }

    private static void registry() {
        List<Object> shared = new CopyOnWriteArrayList<>();
        shared.add(map("one", "alpha", "boolean", "true", "a.properties", "one"));
        shared.add(map("two", "beta", "boolean", "true", "b.properties", "two"));
        shared.add(map("three", "alpha", "boolean", "false", "a.properties", "three"));
        shared.add(map("one", "alpha", "boolean", "true", "a.properties", "one2"));       // duplicate id
        shared.add("not a map");
        shared.add(map("bad", "alpha", "wat", "x", "a.properties", "bad"));
        shared.add(map("evil", "alpha", "boolean", "true", "../outside.properties", "k"));
        shared.add(map("evil2", "alpha", "boolean", "true", "/etc/passwd", "k"));
        shared.add(map("evil3", "alpha", "boolean", "true", "a/../../x.properties", "k"));
        shared.add(map("txt", "alpha", "boolean", "true", "notes.txt", "k"));
        shared.add(map("same", "gamma", "boolean", "true", "a.properties", "one"));        // same file and key as "one"
        shared.add(map("norm", "gamma", "boolean", "true", "./a.properties", "three"));    // same after normalising
        SettingsRegistry r = SettingsRegistry.fromShared(shared);
        eq(3, r.all().size());
        eq(9, r.warnings().size());
        eq("[alpha, beta]", r.byModule().keySet().toString());
        eq(2, r.byModule().get("alpha").size());
        check(r.warnings().stream().anyMatch(w -> w.startsWith("gamma: ") && w.contains("already uses")));
        check(r.warnings().stream().allMatch(w -> w.startsWith("alpha: ") || w.startsWith("gamma: ")
                || w.startsWith("unknown module: ") || w.startsWith("the shared") || w.contains("not a map")));
        check(SettingsRegistry.fromShared(null).all().isEmpty());
        eq(1, SettingsRegistry.fromShared("something else").warnings().size());       // not a list: skipped with one message
        eq(1, SettingsRegistry.fromShared(Map.of()).warnings().size());
    }

    /** A present key with the wrong type rejects that descriptor only, and names the key and the module. */
    private static void wrongTypes() {
        List<Map<String, Object>> broken = new ArrayList<>();
        for (String[] change : new String[][] {{"id", "int"}, {"module", "int"}, {"label", "int"}, {"default", "bool"},
                {"restart", "str"}, {"auto", "str"}, {"lenient", "str"}, {"min", "str"}, {"max", "str"},
                {"file", "int"}, {"key", "int"}, {"dependsOn", "int"}, {"choices", "str"}, {"aliases", "str"},
                {"get", "str"}, {"set", "str"}, {"persist", "str"}}) {
            Map<String, Object> m = map("w", "mod", "int", "5", "m.properties", "w");
            m.put("min", 1); m.put("max", 9); m.put("choices", List.of("x")); m.put("aliases", Map.of("y", "x"));
            Object wrong = switch (change[1]) {
                case "int" -> 7;
                case "bool" -> true;
                default -> "text";
            };
            m.put(change[0], wrong);
            broken.add(m);
        }
        for (Map<String, Object> m : broken) throwsIae(() -> SettingDescriptor.fromMap(m));
        Map<String, Object> badList = map("w2", "mod", "choice", "x", "m.properties", "w2");
        badList.put("choices", List.of("x", 3));
        throwsIae(() -> SettingDescriptor.fromMap(badList));
        // one bad descriptor does not break the others, and the warning names the module and the key
        List<Object> shared = new ArrayList<>();
        Map<String, Object> badRestart = map("r1", "modx", "boolean", "true", "m.properties", "r1");
        badRestart.put("restart", "yes");
        shared.add(badRestart);
        shared.add(map("ok", "mody", "boolean", "true", "m.properties", "ok"));
        SettingsRegistry r = SettingsRegistry.fromShared(shared);
        eq(1, r.all().size());
        eq(1, r.warnings().size());
        check(r.warnings().get(0).startsWith("modx: ") && r.warnings().get(0).contains("'restart'"));
    }

    private static void filePaths() throws Exception {
        eq("a.properties", SettingDescriptor.fromMap(map("f1", "m", "boolean", "true", "./a.properties", "k")).file());
        eq("jonacraft/core.properties", SettingDescriptor.fromMap(map("f2", "m", "boolean", "true", "jonacraft//core.properties", "k")).file());
        for (String bad : List.of("a.txt", "a", "../a.properties", "a/../../a.properties", "..", "/a.properties",
                "C:\\x.properties", "a\\b.properties", "a:b.properties", "a.properties/..")) {
            throwsIae(() -> SettingDescriptor.fromMap(map("fx", "m", "boolean", "true", bad, "k")));
        }
        Path dir = Files.createTempDirectory("jc-settings");
        try {
            eq(dir.toAbsolutePath().normalize().resolve("a.properties"), PropertiesEditor.resolveInside(dir, "a.properties"));
            throwsIo(() -> PropertiesEditor.resolveInside(dir, "../a.properties"));
            throwsIo(() -> PropertiesEditor.resolveInside(dir, "x/../../a.properties"));
            throwsIo(() -> PropertiesEditor.resolveInside(dir, "."));
        } finally {
            deleteAll(dir);
        }
    }

    private static final String SAMPLE = "# header comment\r\n\r\nfirst=1\r\n! other comment\r\nunknown.key = keep me # not a comment\r\n"
            + "profile=balanced\r\n#commented=1\r\nlast=z";

    private static void editorKeepsEverythingElse() throws Exception {
        String out = PropertiesEditor.apply(SAMPLE, Map.of("profile", "ultra"));
        eq(SAMPLE.replace("profile=balanced", "profile=ultra"), out);
        String spaced = "a : 1\nb   2\n";
        eq("a=9\nb   2\n", PropertiesEditor.apply(spaced, Map.of("a", "9")));
        eq("a : 1\nb=9\n", PropertiesEditor.apply(spaced, Map.of("b", "9")));
        eq(SAMPLE + "\r\nnew=7\r\n", PropertiesEditor.apply(SAMPLE, Map.of("new", "7")));
        eq("#k=1\nk=2\n", PropertiesEditor.apply("#k=1\n", Map.of("k", "2")));
        eq("a=3\nb=2\n", PropertiesEditor.apply("a=x\\\n  y\nb=2\n", Map.of("a", "3")));
        eq("k=1\nk=5\n", PropertiesEditor.apply("k=1\nk=2\n", Map.of("k", "5")));
        eq("k=1\n", PropertiesEditor.apply("", Map.of("k", "1")));
        throwsIae(() -> PropertiesEditor.apply("a=1\n", Map.of("a", "x\ny")));
        throwsIae(() -> PropertiesEditor.apply("a=1\n", Map.of("a", "\u00e4")));
        throwsIae(() -> PropertiesEditor.apply("a=1\n", Map.of("bad key", "x")));

        Path dir = Files.createTempDirectory("jc-settings");
        try {
            Path f = dir.resolve("m.properties");
            byte[] original = ("# umlaut \u00e4\u00f6\u00fc\nkeep=1\nswitch=true\n# tail\n").getBytes(StandardCharsets.UTF_8);
            Files.write(f, original);
            PropertiesEditor.edit(f, Map.of("switch", "false"));
            eq("# umlaut \u00e4\u00f6\u00fc\nkeep=1\nswitch=false\n# tail\n", Files.readString(f));
            eq("false", PropertiesEditor.read(f, "switch").orElseThrow());
            check(PropertiesEditor.read(f, "nope").isEmpty());
            eq(List.of("m.properties"), listNames(dir));                            // no temp file left behind
        } finally {
            deleteAll(dir);
        }
    }

    private static void editorRefusals() throws Exception {
        Path dir = Files.createTempDirectory("jc-settings");
        try {
            Path missing = dir.resolve("missing.properties");
            throwsIo(() -> PropertiesEditor.edit(missing, Map.of("a", "1")));
            check(!Files.exists(missing));                                     // never regenerated
            Path badEscape = dir.resolve("esc.properties");
            byte[] b2 = "a=\\uZZZZ\nb=2\n".getBytes(StandardCharsets.UTF_8);
            Files.write(badEscape, b2);
            throwsIo(() -> PropertiesEditor.edit(badEscape, Map.of("b", "1")));
            throwsIo(() -> PropertiesEditor.read(badEscape, "b"));
            check(Arrays.equals(b2, Files.readAllBytes(badEscape)));
            Path nul = dir.resolve("nul.properties");
            byte[] b3 = {'a', '=', '1', 0, '\n'};
            Files.write(nul, b3);
            throwsIo(() -> PropertiesEditor.edit(nul, Map.of("a", "2")));
            check(Arrays.equals(b3, Files.readAllBytes(nul)));
            Path utf16 = dir.resolve("utf16.properties");
            byte[] b4 = "a=1\n".getBytes(StandardCharsets.UTF_16LE);
            Files.write(utf16, b4);
            throwsIo(() -> PropertiesEditor.edit(utf16, Map.of("a", "2")));
            check(Arrays.equals(b4, Files.readAllBytes(utf16)));
            Path big = dir.resolve("big.properties");
            Files.write(big, new byte[PropertiesEditor.MAX_BYTES + 1]);
            throwsIo(() -> PropertiesEditor.edit(big, Map.of("a", "2")));
            Path directory = dir.resolve("dir.properties");
            Files.createDirectory(directory);
            throwsIo(() -> PropertiesEditor.edit(directory, Map.of("a", "2")));
        } finally {
            deleteAll(dir);
        }
    }

    /** UTF-8, ISO-8859-1 (not valid UTF-8) and a byte order mark all survive an edit unchanged except the line. */
    private static void editorCharsets() throws Exception {
        Path dir = Files.createTempDirectory("jc-settings");
        try {
            Path latin = dir.resolve("latin.properties");
            byte[] latinBytes = "# M\u00e4rz-Einstellung\r\nkeep=gr\u00fc\u00dfen\r\nswitch=true\r\n".getBytes(StandardCharsets.ISO_8859_1);
            check(!isValidUtf8(latinBytes));
            Files.write(latin, latinBytes);
            eq("true", PropertiesEditor.read(latin, "switch").orElseThrow());
            PropertiesEditor.edit(latin, Map.of("switch", "false", "added", "1"));
            eq("# M\u00e4rz-Einstellung\r\nkeep=gr\u00fc\u00dfen\r\nswitch=false\r\nadded=1\r\n",
                    new String(Files.readAllBytes(latin), StandardCharsets.ISO_8859_1));
            check(!isValidUtf8(Files.readAllBytes(latin)));                    // still ISO-8859-1, not converted

            Path bom = dir.resolve("bom.properties");
            byte[] withBom = concat(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF},
                    "profile=balanced\n# \u00e4\nother=1\n".getBytes(StandardCharsets.UTF_8));
            Files.write(bom, withBom);
            eq("balanced", PropertiesEditor.read(bom, "profile").orElseThrow());   // BOM is not part of the first key
            PropertiesEditor.edit(bom, Map.of("profile", "ultra"));
            byte[] after = Files.readAllBytes(bom);
            check(after[0] == (byte) 0xEF && after[1] == (byte) 0xBB && after[2] == (byte) 0xBF);
            eq("profile=ultra\n# \u00e4\nother=1\n", new String(after, 3, after.length - 3, StandardCharsets.UTF_8));
            check(Arrays.equals(Arrays.copyOfRange(after, 0, 3), Arrays.copyOfRange(withBom, 0, 3)));

            Path bomLatin = dir.resolve("bomlatin.properties");
            byte[] bl = concat(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}, "a=1\n# M\u00e4rz\n".getBytes(StandardCharsets.ISO_8859_1));
            Files.write(bomLatin, bl);
            PropertiesEditor.edit(bomLatin, Map.of("a", "2"));
            byte[] bla = Files.readAllBytes(bomLatin);
            eq("a=2\n# M\u00e4rz\n", new String(bla, 3, bla.length - 3, StandardCharsets.ISO_8859_1));
        } finally {
            deleteAll(dir);
        }
    }

    /** Symlinks, permissions, read-only files, an unwritable directory and no leftover temp files. */
    private static void editorFileSystem() throws Exception {
        Path dir = Files.createTempDirectory("jc-settings");
        try {
            Path real = dir.resolve("real.properties");
            Files.writeString(real, "# c\nswitch=true\n");
            setMode(real, "rw-r-----");
            Path link = dir.resolve("link.properties");
            if (symlink(link, "real.properties")) {
                PropertiesEditor.edit(link, Map.of("switch", "false"));
                check(Files.isSymbolicLink(link));                              // still a link, not replaced by a copy
                eq("real.properties", Files.readSymbolicLink(link).toString());
                eq("# c\nswitch=false\n", Files.readString(real));
                eqMode("rw-r-----", real);
                Path mid = dir.resolve("mid.properties");                       // link to a link
                check(symlink(mid, "link.properties"));
                PropertiesEditor.edit(mid, Map.of("switch", "true"));
                check(Files.isSymbolicLink(mid) && Files.isSymbolicLink(link));
                eq("# c\nswitch=true\n", Files.readString(real));
                eq(List.of("link.properties", "mid.properties", "real.properties"), listNames(dir));
            } else {
                System.out.println("(this system does not let the test create symbolic links: link checks skipped)");
            }

            setMode(real, "rwxrwxr-x");
            PropertiesEditor.edit(real, Map.of("switch", "false"));
            eqMode("rwxrwxr-x", real);

            Path ro = dir.resolve("ro.properties");
            Files.writeString(ro, "a=1\n");
            setMode(ro, "r--r--r--");
            if (Files.isWritable(ro)) {
                System.out.println("(running as a user that can write read-only files: read-only checks skipped)");
            } else {
                IOException e = expectIo(() -> PropertiesEditor.edit(ro, Map.of("a", "2")));
                check(e.getMessage().contains("read-only"));
                eq("a=1\n", Files.readString(ro));
                eqMode("r--r--r--", ro);
                check(!Files.isWritable(ro));                                   // still read-only on every system
                if (POSIX) {                                                    // a directory cannot be locked this way elsewhere
                    Path lockedDir = Files.createDirectory(dir.resolve("locked"));
                    Path inside = lockedDir.resolve("x.properties");
                    Files.writeString(inside, "a=1\n");
                    setMode(lockedDir, "r-xr-xr-x");
                    try {
                        throwsIo(() -> PropertiesEditor.edit(inside, Map.of("a", "2")));   // no temp file can be made
                        eq("a=1\n", Files.readString(inside));
                        eq(List.of("x.properties"), listNames(lockedDir));
                    } finally {
                        setMode(lockedDir, "rwxr-xr-x");
                    }
                } else {
                    System.out.println("(no POSIX permissions here: the unwritable-directory check is skipped)");
                }
            }
        } finally {
            makeWritable(dir);
            deleteAll(dir);
        }
    }

    private static void twoKeysAndConcurrency() throws Exception {
        Path dir = Files.createTempDirectory("jc-settings");
        try {
            Path f = dir.resolve("m.properties");
            Files.writeString(f, "# c\na=1\nb=2\nc=3\n");
            Map<String, String> two = new LinkedHashMap<>();
            two.put("a", "10"); two.put("c", "30");
            PropertiesEditor.edit(f, two);
            eq("# c\na=10\nb=2\nc=30\n", Files.readString(f));
            AtomicReference<Throwable> failure = new AtomicReference<>();
            Thread t1 = new Thread(() -> loop(f, "a", failure));
            Thread t2 = new Thread(() -> loop(f, "b", failure));
            t1.start(); t2.start(); t1.join(); t2.join();
            check(failure.get() == null);
            eq("49", PropertiesEditor.read(f, "a").orElseThrow());
            eq("49", PropertiesEditor.read(f, "b").orElseThrow());
            eq("30", PropertiesEditor.read(f, "c").orElseThrow());
            eq("# c\n", Files.readString(f).substring(0, 4));
            // through a symlink and the real path at the same time: one lock for both
            Path made = dir.resolve("l.properties");
            Path link = symlink(made, "m.properties") ? made : f;               // without links: two threads on the real path
            Thread t3 = new Thread(() -> loop(link, "a", failure));
            Thread t4 = new Thread(() -> loop(f, "b", failure));
            t3.start(); t4.start(); t3.join(); t4.join();
            check(failure.get() == null);
            eq("49", PropertiesEditor.read(f, "a").orElseThrow());
            eq("49", PropertiesEditor.read(f, "b").orElseThrow());
        } finally {
            deleteAll(dir);
        }
    }

    private static void loop(Path f, String key, AtomicReference<Throwable> failure) {
        try {
            for (int i = 0; i < 50; i++) PropertiesEditor.edit(f, Map.of(key, Integer.toString(i)));
        } catch (Throwable t) {
            failure.set(t);
        }
    }

    private static void sessionRoundTrip() throws Exception {
        Path dir = Files.createTempDirectory("jc-settings");
        try {
            Path f = dir.resolve("m.properties");
            Files.writeString(f, "# mine\nswitch=true\nunknown=x\n");
            List<Object> shared = new ArrayList<>();
            Map<String, Object> sw = map("m.switch", "m", "boolean", "true", "m.properties", "switch");
            Map<String, Object> rs = map("m.restart", "m", "boolean", "false", "m.properties", "restart_key");
            rs.put("restart", true);
            Map<String, Object> dist = map("m.dist", "m", "int", "auto", "m.properties", "dist");
            dist.put("min", 8); dist.put("max", 128); dist.put("auto", true);
            AtomicReference<String> live = new AtomicReference<>("50");
            AtomicInteger persisted = new AtomicInteger();
            Runnable persist = persisted::incrementAndGet;
            Map<String, Object> vol = map("m.vol", "m", "int", "50", null, null);
            vol.put("min", 0); vol.put("max", 100);
            vol.put("get", (Supplier<String>) live::get);
            vol.put("set", (Function<String, String>) v -> { live.set(v); return null; });
            vol.put("persist", persist);
            shared.add(sw); shared.add(rs); shared.add(dist); shared.add(vol);
            SettingsSession s = new SettingsSession(SettingsRegistry.fromShared(shared), dir);
            SettingDescriptor dSw = s.registry().get("m.switch"), dRs = s.registry().get("m.restart"),
                    dDist = s.registry().get("m.dist"), dVol = s.registry().get("m.vol");
            eq("true", s.value(dSw));
            eq("false", s.value(dRs));
            eq("auto", s.value(dDist));
            check(!s.restartNeeded());
            eq(null, s.set(dSw, "false"));
            eq(null, s.set(dDist, "1000"));
            check(s.set(dVol, "oops") != null);
            eq("50", live.get());
            eq(null, s.set(dVol, "75"));
            eq("75", live.get());
            check(!s.restartNeeded());
            eq(null, s.set(dRs, "true"));
            check(s.restartNeeded());
            eq(null, s.set(dRs, "false"));
            check(!s.restartNeeded());
            eq(null, s.set(dRs, "true"));
            SettingsSession.CommitResult result = s.commit();
            check(result.ok());
            eq("# mine\nswitch=false\nunknown=x\nrestart_key=true\ndist=128\n", Files.readString(f));
            eq(1, persisted.get());
            check(!s.restartNeeded());
            check(s.resetAll().isEmpty());
            eq("auto", s.value(dDist));
            eq("50", live.get());
            check(s.commit().ok());
            eq("# mine\nswitch=true\nunknown=x\nrestart_key=false\ndist=auto\n", Files.readString(f));
            eq(2, persisted.get());
            byte[] bad = {'x', '=', (byte) 0xff, 0, '\n'};                      // NUL: refused
            Files.write(f, bad);
            SettingsSession s2 = new SettingsSession(SettingsRegistry.fromShared(shared), dir);
            check(!s2.errors().isEmpty());
            s2.set(s2.registry().get("m.switch"), "false");
            SettingsSession.CommitResult r2 = s2.commit();
            check(!r2.ok() && r2.failed().get(0).startsWith("m.properties: "));
            check(Arrays.equals(bad, Files.readAllBytes(f)));
        } finally {
            deleteAll(dir);
        }
    }

    private static void sessionRobustness() throws Exception {
        Path dir = Files.createTempDirectory("jc-settings");
        try {
            Files.writeString(dir.resolve("m.properties"),
                    "strict=yes\nlenient=yes\nprofile=low\npreset=hard\nratio=0,7\nshelf=profile\nunk=1\n");
            Map<String, Object> strict = map("strict", "m", "boolean", "true", "m.properties", "strict");
            Map<String, Object> lenient = map("lenient", "m", "boolean", "false", "m.properties", "lenient");
            lenient.put("lenient", true);
            Map<String, Object> profile = map("profile", "m", "choice", "balanced", "m.properties", "profile");
            profile.put("choices", List.of("performance", "balanced", "ultra"));
            profile.put("aliases", Map.of("low", "performance"));
            Map<String, Object> preset = map("preset", "m", "choice", "gentle", "m.properties", "preset");
            preset.put("choices", List.of("gentle", "standard", "harsh"));
            preset.put("aliases", Map.of("hard", "harsh"));
            Map<String, Object> ratio = map("ratio", "m", "decimal", "0.5", "m.properties", "ratio");
            Map<String, Object> shelf = map("shelf", "m", "int", "auto", "m.properties", "shelf");
            shelf.put("min", 8); shelf.put("max", 128); shelf.put("auto", true);
            AtomicInteger calls = new AtomicInteger();
            Map<String, Object> boom = map("boom", "m", "boolean", "true", null, null);
            boom.put("set", (Function<String, String>) v -> { calls.incrementAndGet(); throw new IllegalStateException("kaput"); });
            Map<String, Object> npe = map("npe", "m", "boolean", "true", null, null);
            npe.put("set", (Function<String, String>) v -> { throw new NullPointerException(); });
            Map<String, Object> refuses = map("refuses", "m", "boolean", "true", null, null);
            refuses.put("set", (Function<String, String>) v -> "not now");
            SettingsSession s = new SettingsSession(SettingsRegistry.fromShared(
                    List.of(strict, lenient, profile, preset, ratio, shelf, boom, npe, refuses)), dir);
            eq("true", s.value(s.registry().get("strict")));                  // "yes" is not a value for a strict reader
            check(s.unreadable(s.registry().get("strict")));
            eq("true", s.value(s.registry().get("lenient")));                 // but it is for a lenient one
            check(!s.unreadable(s.registry().get("lenient")));
            eq("performance", s.value(s.registry().get("profile")));          // aliases show the canonical choice
            check(!s.unreadable(s.registry().get("profile")));
            eq("harsh", s.value(s.registry().get("preset")));
            eq("0.5", s.value(s.registry().get("ratio")));                    // decimal comma: default, with the note
            check(s.unreadable(s.registry().get("ratio")));
            eq("auto", s.value(s.registry().get("shelf")));                   // "profile" means auto, like the reader
            check(!s.unreadable(s.registry().get("shelf")));
            check(!s.changed(s.registry().get("strict")));
            // a throwing setter is an error message, never an exception; the value stays as it was
            eq("kaput", s.set(s.registry().get("boom"), "false"));
            eq("true", s.value(s.registry().get("boom")));
            check(!s.changed(s.registry().get("boom")));
            check(s.set(s.registry().get("npe"), "false") != null);
            eq("not now", s.set(s.registry().get("refuses"), "false"));
            List<String> resets = s.resetAll();
            eq(3, resets.size());                                              // the three refusing setters, reported
            check(s.commit().ok());
        } finally {
            deleteAll(dir);
        }
    }

    /** Cancel restores live values and forgets file edits; a failed save lists saved and failed and can be retried. */
    private static void sessionCancelAndRetry() throws Exception {
        Path dir = Files.createTempDirectory("jc-settings");
        try {
            Path a = dir.resolve("a.properties"), b = dir.resolve("b.properties");
            Files.writeString(a, "x=true\n");
            Files.writeString(b, "# keep\ny=true\n");
            AtomicReference<String> live1 = new AtomicReference<>("1"), live2 = new AtomicReference<>("2");
            AtomicInteger persists = new AtomicInteger();
            Runnable shared = persists::incrementAndGet;                       // one callback for both settings
            AtomicInteger otherPersists = new AtomicInteger();
            Runnable other = otherPersists::incrementAndGet;
            List<Object> maps = new ArrayList<>();
            maps.add(map("ax", "m", "boolean", "true", "a.properties", "x"));
            maps.add(map("by", "m", "boolean", "true", "b.properties", "y"));
            for (Object[] row : new Object[][] {{"l1", live1, shared}, {"l2", live2, shared}}) {
                Map<String, Object> m = map((String) row[0], "m", "int", "0", null, null);
                m.put("min", 0); m.put("max", 100);
                @SuppressWarnings("unchecked") AtomicReference<String> ref = (AtomicReference<String>) row[1];
                m.put("get", (Supplier<String>) ref::get);
                m.put("set", (Function<String, String>) v -> { ref.set(v); return null; });
                m.put("persist", row[2]);
                maps.add(m);
            }
            Map<String, Object> l3 = map("l3", "m", "int", "0", null, null);
            l3.put("min", 0); l3.put("max", 100);
            l3.put("set", (Function<String, String>) v -> null);
            l3.put("persist", other);
            maps.add(l3);

            SettingsSession s = new SettingsSession(SettingsRegistry.fromShared(maps), dir);
            SettingDescriptor ax = s.registry().get("ax"), by = s.registry().get("by"), d1 = s.registry().get("l1"),
                    d2 = s.registry().get("l2"), d3 = s.registry().get("l3");
            // cancel
            s.set(ax, "false"); s.set(by, "false"); s.set(d1, "50"); s.set(d2, "60");
            eq("50", live1.get());
            check(s.cancel().isEmpty());
            eq("1", live1.get()); eq("2", live2.get());                          // live values back to opening
            eq("true", s.value(ax));
            check(!s.changed(ax) && !s.changed(d1));
            eq("x=true\n", Files.readString(a));                                 // nothing was written
            eq("# keep\ny=true\n", Files.readString(b));
            eq(0, persists.get());
            // done with a failure on b: a is saved, b is reported, nothing is dropped
            s.set(ax, "false"); s.set(by, "false"); s.set(d1, "50"); s.set(d2, "60"); s.set(d3, "5");
            setMode(b, "r--r--r--");
            if (Files.isWritable(b)) {
                System.out.println("(running as a user that can write read-only files: retry checks use a refusing file instead)");
                setMode(b, "rw-r--r--");
                Files.write(b, new byte[] {'y', '=', 0, '\n'});               // NUL: refused
            }
            SettingsSession.CommitResult first = s.commit();
            check(!first.ok());
            check(first.saved().contains("a.properties"));
            check(first.saved().contains("m"));                                  // module group of the live settings
            eq(1, first.failed().size());
            check(first.failed().get(0).startsWith("b.properties: "));
            eq("x=false\n", Files.readString(a));
            eq(1, persists.get());                                               // the shared callback ran once for two settings
            eq(1, otherPersists.get());
            check(s.changed(by) && !s.changed(ax) && !s.changed(d1));            // only the failed one is still pending
            SettingsSession.CommitResult again = s.commit();                     // still failing: reported again, every time
            check(!again.ok() && again.saved().isEmpty() && again.failed().size() == 1);
            eq(1, persists.get());                                               // saved parts are not redone
            // repair and retry
            setMode(b, "rw-r--r--");
            Files.writeString(b, "# keep\ny=true\n");
            SettingsSession.CommitResult retry = s.commit();
            check(retry.ok());
            eq(List.of("b.properties"), retry.saved());
            eq("# keep\ny=false\n", Files.readString(b));
            eq("x=false\n", Files.readString(a));
        } finally {
            makeWritable(dir);
            deleteAll(dir);
        }
    }

    private static void dependencies() throws Exception {
        Path dir = Files.createTempDirectory("jc-settings");
        try {
            Files.writeString(dir.resolve("m.properties"), "master=true\nchild=true\n");
            Map<String, Object> master = map("master", "m", "boolean", "true", "m.properties", "master");
            Map<String, Object> child = map("child", "m", "boolean", "true", "m.properties", "child");
            child.put("dependsOn", "master");
            Map<String, Object> orphan = map("orphan", "m", "boolean", "true", "m.properties", "orphan");
            orphan.put("dependsOn", "nobody");
            SettingsSession s = new SettingsSession(SettingsRegistry.fromShared(List.of(master, child, orphan)), dir);
            SettingDescriptor m = s.registry().get("master"), c = s.registry().get("child"), o = s.registry().get("orphan");
            check(!s.inactive(m) && !s.inactive(c) && !s.inactive(o));
            s.set(m, "false");
            check(s.inactive(c));
            check(!s.inactive(o));                                              // unknown master: never greyed out
            eq("true", s.value(c));                                             // the stored value is kept
            s.set(m, "true");
            check(!s.inactive(c));
            Map<String, Object> self = map("self", "m", "boolean", "true", "m.properties", "self");
            self.put("dependsOn", "self");
            throwsIae(() -> SettingDescriptor.fromMap(self));
        } finally {
            deleteAll(dir);
        }
    }

    private static void layout() {
        SettingsLayout l = SettingsLayout.of(240);
        check(l.buttonY() + SettingsLayout.WIDGET_HEIGHT <= 240 - SettingsLayout.BOTTOM_MARGIN);
        check(l.listBottom() <= l.noticeY());
        check(l.noticeY() + SettingsLayout.NOTICE_HEIGHT <= l.buttonY());
        check(l.listHeight() >= 6 * SettingsLayout.ROW_HEIGHT);
        check(l.listTop() >= SettingsLayout.TITLE_SPACE);
        // every height: no overlap, nothing negative, list below the title once the screen is big enough
        for (int h = -5; h <= 600; h++) {
            SettingsLayout x = SettingsLayout.of(h);
            check(0 <= x.listTop() && x.listTop() <= x.listBottom() && x.listBottom() <= x.noticeY()
                    && x.noticeY() <= x.buttonY());
            check(x.listHeight() >= 0);
            if (h >= 28) check(x.buttonY() + SettingsLayout.WIDGET_HEIGHT <= h - SettingsLayout.BOTTOM_MARGIN);
            if (h >= 90) check(x.listTop() == SettingsLayout.TITLE_SPACE && x.noticeY() + SettingsLayout.NOTICE_HEIGHT <= x.buttonY());
            if (h >= 120) check(x.listHeight() >= SettingsLayout.ROW_HEIGHT);
        }
    }

    /** Nothing but the Mod Menu entry class may name Mod Menu; the client command has its own root. */
    private static void modMenuIsolation() throws Exception {
        Path root = Path.of("src/main/java");
        check(Files.isDirectory(root));
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path p : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                String name = p.toString().replace('\\', '/');
                String text = Files.readString(p);
                boolean mentions = text.contains("terraformersmc") || text.contains("ModMenuEntry");
                if (mentions && !name.endsWith("/client/ModMenuEntry.java")) offenders.add(name);
            }
        }
        eq("[]", offenders.toString());
        String manifest = Files.readString(Path.of("src/main/resources/fabric.mod.json"));
        check(manifest.contains("\"modmenu\""));
        check(!Files.exists(Path.of("src/main/java/com/terraformersmc")));
        check(Files.exists(Path.of("src/modmenuStub/java/com/terraformersmc/modmenu/api/ModMenuApi.java")));
        String client = Files.readString(Path.of("src/main/java/io/github/codingjona/jonacraft/core/client/JonaCraftCoreClient.java"));
        check(client.contains("COMMAND = \"jcsettings\""));
        check(!client.contains("literal(\"jonacraft\")"));                       // the server's root stays the server's
    }

    private static List<String> listNames(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    private static boolean isValidUtf8(byte[] bytes) {
        try {
            StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes));
            return true;
        } catch (java.nio.charset.CharacterCodingException e) {
            return false;
        }
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    /** Whether this file system has POSIX permissions; Windows has only a read-only flag. */
    private static final boolean POSIX = java.nio.file.FileSystems.getDefault().supportedFileAttributeViews().contains("posix");

    /** Sets a POSIX mode; without POSIX permissions only the owner's write bit is applied, as the read-only flag. */
    private static void setMode(Path p, String mode) throws IOException {
        if (POSIX) {
            Files.setPosixFilePermissions(p, PosixFilePermissions.fromString(mode));
        } else if (!Files.isDirectory(p)) {
            boolean writable = mode.charAt(1) == 'w';
            if (!p.toFile().setWritable(writable)) throw new IOException("cannot change the read-only flag of " + p);
        }
    }

    /** Compares the POSIX mode where there is one; elsewhere only the owner's write bit can be compared. */
    private static void eqMode(String mode, Path p) throws IOException {
        if (POSIX) eq(mode, PosixFilePermissions.toString(Files.getPosixFilePermissions(p)));
        else eq(mode.charAt(1) == 'w', Files.isWritable(p));
    }

    /** Creates a symbolic link; false where the system refuses (Windows without the privilege). */
    private static boolean symlink(Path link, String target) {
        try {
            Files.createSymbolicLink(link, Path.of(target));
            return true;
        } catch (IOException | UnsupportedOperationException | SecurityException refused) {
            return false;
        }
    }

    private static void makeWritable(Path dir) throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                if (!Files.isSymbolicLink(p)) {
                    try { setMode(p, Files.isDirectory(p) ? "rwxr-xr-x" : "rw-r--r--"); }
                    catch (IOException ignored) { }
                }
            }
        }
    }

    private static void deleteAll(Path dir) throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path p : (Iterable<Path>) s.sorted(java.util.Comparator.reverseOrder())::iterator) Files.deleteIfExists(p);
        }
    }

    private static void check(boolean ok) {
        checks++;
        if (!ok) throw new AssertionError("check " + checks + " failed");
    }

    private static void eq(Object expected, Object actual) {
        checks++;
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError("check " + checks + ": expected [" + expected + "] but was [" + actual + "]");
        }
    }

    private static void throwsIae(Runnable r) {
        checks++;
        try { r.run(); } catch (IllegalArgumentException e) { return; }
        throw new AssertionError("check " + checks + ": expected IllegalArgumentException");
    }

    private interface IoRun { void run() throws Exception; }

    private static IOException expectIo(IoRun r) {
        checks++;
        try { r.run(); } catch (IOException e) { return e; } catch (Exception e) {
            throw new AssertionError("check " + checks + ": wrong exception " + e);
        }
        throw new AssertionError("check " + checks + ": expected IOException");
    }

    private static void throwsIo(IoRun r) {
        expectIo(r);
    }

    static { if (SettingType.values().length != 4) throw new AssertionError(); }
}
