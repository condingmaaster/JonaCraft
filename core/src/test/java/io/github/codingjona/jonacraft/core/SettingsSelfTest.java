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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

/** Dependency-free self-test of the settings registry, descriptors, file editor, session and layout. */
public final class SettingsSelfTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        clamping();
        choicesAndBooleans();
        registry();
        editorKeepsEverythingElse();
        editorRefusals();
        twoKeysAndConcurrency();
        sessionRoundTrip();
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
        eq("10", d.valueOrDefault("junk"));
        eq("10", d.valueOrDefault(null));
        throwsIae(() -> d.normalize("abc"));
        Map<String, Object> dm = map("b", "m", "decimal", "0.5", "m.properties", "b");
        SettingDescriptor dec = SettingDescriptor.fromMap(dm);
        eq("1", dec.normalize("7"));
        eq("0", dec.normalize("-1"));
        eq("0.33", dec.normalize("0,333"));
        throwsIae(() -> dec.normalize("NaN"));
        Map<String, Object> noAuto = map("c", "m", "int", "5", "m.properties", "c");
        noAuto.put("min", 1); noAuto.put("max", 9);
        throwsIae(() -> SettingDescriptor.fromMap(noAuto).normalize("auto"));
        Map<String, Object> badDefault = map("d", "m", "int", "x", "m.properties", "d");
        throwsIae(() -> SettingDescriptor.fromMap(badDefault));
    }

    private static void choicesAndBooleans() {
        Map<String, Object> m = map("p", "core", "choice", "balanced", "core.properties", "profile");
        m.put("choices", List.of("performance", "balanced", "ultra")); m.put("restart", true);
        SettingDescriptor d = SettingDescriptor.fromMap(m);
        check(d.needsRestart());
        eq("ultra", d.normalize("ULTRA"));
        throwsIae(() -> d.normalize("fast"));
        eq("balanced", d.valueOrDefault("fast"));
        SettingDescriptor b = SettingDescriptor.fromMap(map("q", "core", "boolean", "true", "core.properties", "q"));
        check(!b.needsRestart());
        eq("false", b.normalize("off"));
        throwsIae(() -> b.normalize("maybe"));
        Map<String, Object> noChoices = map("r", "core", "choice", "x", "core.properties", "r");
        throwsIae(() -> SettingDescriptor.fromMap(noChoices));
    }

    private static void registry() {
        List<Object> shared = new CopyOnWriteArrayList<>();
        shared.add(map("one", "alpha", "boolean", "true", "a.properties", "one"));
        shared.add(map("two", "beta", "boolean", "true", "b.properties", "two"));
        shared.add(map("three", "alpha", "boolean", "false", "a.properties", "three"));
        shared.add(map("one", "alpha", "boolean", "true", "a.properties", "one"));      // duplicate
        shared.add("not a map");
        shared.add(map("bad", "alpha", "wat", "x", "a.properties", "bad"));
        shared.add(map("evil", "alpha", "boolean", "true", "../outside.properties", "k"));
        shared.add(map("evil2", "alpha", "boolean", "true", "/etc/passwd", "k"));
        SettingsRegistry r = SettingsRegistry.fromShared(shared);
        eq(3, r.all().size());
        eq(5, r.warnings().size());
        eq("[alpha, beta]", r.byModule().keySet().toString());
        eq(2, r.byModule().get("alpha").size());
        check(SettingsRegistry.fromShared(null).all().isEmpty());
    }

    private static final String SAMPLE = "# header comment\r\n\r\nfirst=1\r\n! other comment\r\nunknown.key = keep me # not a comment\r\n"
            + "profile=balanced\r\n#commented=1\r\nlast=z";

    private static void editorKeepsEverythingElse() throws Exception {
        String out = PropertiesEditor.apply(SAMPLE, Map.of("profile", "ultra"));
        eq(SAMPLE.replace("profile=balanced", "profile=ultra"), out);
        // key with spaces around the separator and a different separator
        String spaced = "a : 1\nb   2\n";
        eq("a=9\nb   2\n", PropertiesEditor.apply(spaced, Map.of("a", "9")));
        eq("a : 1\nb=9\n", PropertiesEditor.apply(spaced, Map.of("b", "9")));
        // absent key is appended; a last line without a line ending gets one first
        eq(SAMPLE + "\r\nnew=7\r\n", PropertiesEditor.apply(SAMPLE, Map.of("new", "7")));
        // a commented-out key is left alone and the real key appended
        eq("#k=1\nk=2\n", PropertiesEditor.apply("#k=1\n", Map.of("k", "2")));
        // continuation lines of the edited value are replaced together
        eq("a=x\\\n  y\nb=2\n".replace("a=x\\\n  y\n", "a=3\n"), PropertiesEditor.apply("a=x\\\n  y\nb=2\n", Map.of("a", "3")));
        // the last duplicate wins, as in java.util.Properties
        eq("k=1\nk=5\n", PropertiesEditor.apply("k=1\nk=2\n", Map.of("k", "5")));
        // empty file
        eq("k=1\n", PropertiesEditor.apply("", Map.of("k", "1")));
        throwsIae(() -> PropertiesEditor.apply("a=1\n", Map.of("a", "x\ny")));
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
            check(!Files.exists(dir.resolve("m.properties.jctmp")));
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
            Path badUtf8 = dir.resolve("utf.properties");
            byte[] b1 = {'a', '=', (byte) 0xc3, 0x28, '\n'};
            Files.write(badUtf8, b1);
            throwsIo(() -> PropertiesEditor.edit(badUtf8, Map.of("a", "1")));
            check(java.util.Arrays.equals(b1, Files.readAllBytes(badUtf8)));
            Path badEscape = dir.resolve("esc.properties");
            byte[] b2 = "a=\\uZZZZ\nb=2\n".getBytes(StandardCharsets.UTF_8);
            Files.write(badEscape, b2);
            throwsIo(() -> PropertiesEditor.edit(badEscape, Map.of("b", "1")));
            throwsIo(() -> PropertiesEditor.read(badEscape, "b"));
            check(java.util.Arrays.equals(b2, Files.readAllBytes(badEscape)));
            Path nul = dir.resolve("nul.properties");
            byte[] b3 = {'a', '=', '1', 0, '\n'};
            Files.write(nul, b3);
            throwsIo(() -> PropertiesEditor.edit(nul, Map.of("a", "2")));
            check(java.util.Arrays.equals(b3, Files.readAllBytes(nul)));
            Path big = dir.resolve("big.properties");
            Files.write(big, new byte[PropertiesEditor.MAX_BYTES + 1]);
            throwsIo(() -> PropertiesEditor.edit(big, Map.of("a", "2")));
        } finally {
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
            // two threads, each editing its own key many times: neither edit may be lost
            AtomicReference<Throwable> failure = new AtomicReference<>();
            Thread t1 = new Thread(() -> loop(f, "a", failure));
            Thread t2 = new Thread(() -> loop(f, "b", failure));
            t1.start(); t2.start(); t1.join(); t2.join();
            check(failure.get() == null);
            eq("49", PropertiesEditor.read(f, "a").orElseThrow());
            eq("49", PropertiesEditor.read(f, "b").orElseThrow());
            eq("30", PropertiesEditor.read(f, "c").orElseThrow());
            eq("# c\n", Files.readString(f).substring(0, 4));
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
            int[] persisted = {0};
            Map<String, Object> vol = map("m.vol", "m", "int", "50", null, null);
            vol.put("min", 0); vol.put("max", 100);
            vol.put("get", (java.util.function.Supplier<String>) live::get);
            vol.put("set", (java.util.function.Function<String, String>) v -> { live.set(v); return null; });
            vol.put("persist", (Runnable) () -> persisted[0]++);
            shared.add(sw); shared.add(rs); shared.add(dist); shared.add(vol);
            SettingsSession s = new SettingsSession(SettingsRegistry.fromShared(shared), dir);
            SettingDescriptor dSw = s.registry().get("m.switch"), dRs = s.registry().get("m.restart"),
                    dDist = s.registry().get("m.dist"), dVol = s.registry().get("m.vol");
            eq("true", s.value(dSw));
            eq("false", s.value(dRs));                                          // absent key: default
            eq("auto", s.value(dDist));
            check(!s.restartNeeded());
            eq(null, s.set(dSw, "false"));
            eq(null, s.set(dDist, "1000"));
            check(s.set(dVol, "oops") != null);
            eq("50", live.get());
            eq(null, s.set(dVol, "75"));
            eq("75", live.get());                                              // live: applied before commit
            check(!s.restartNeeded());                                         // switch has no restart flag
            eq(null, s.set(dRs, "true"));
            check(s.restartNeeded());
            eq(null, s.set(dRs, "false"));
            check(!s.restartNeeded());                                         // back at the opening value
            eq(null, s.set(dRs, "true"));
            check(s.commit().isEmpty());
            eq("# mine\nswitch=false\nunknown=x\nrestart_key=true\ndist=128\n", Files.readString(f));
            eq(1, persisted[0]);
            check(!s.restartNeeded());                                         // committed
            // reset restores the defaults
            s.resetAll();
            eq("auto", s.value(dDist));
            eq("50", live.get());
            check(s.commit().isEmpty());
            eq("# mine\nswitch=true\nunknown=x\nrestart_key=false\ndist=auto\n", Files.readString(f));
            // an unparsable file: error reported, file untouched, other files still written
            byte[] bad = {'x', '=', (byte) 0xff, '\n'};
            Files.write(f, bad);
            SettingsSession s2 = new SettingsSession(SettingsRegistry.fromShared(shared), dir);
            check(!s2.errors().isEmpty());
            s2.set(s2.registry().get("m.switch"), "false");
            check(!s2.commit().isEmpty());
            check(java.util.Arrays.equals(bad, Files.readAllBytes(f)));
        } finally {
            deleteAll(dir);
        }
    }

    private static void layout() {
        SettingsLayout l = SettingsLayout.of(240);
        check(l.buttonY() + SettingsLayout.WIDGET_HEIGHT <= 240 - SettingsLayout.BOTTOM_MARGIN);
        check(l.listBottom() <= l.noticeY());
        check(l.noticeY() + SettingsLayout.NOTICE_HEIGHT <= l.buttonY());
        check(l.listHeight() >= 5 * SettingsLayout.ROW_HEIGHT);
        check(SettingsLayout.of(120).listHeight() >= SettingsLayout.ROW_HEIGHT);
    }

    /** Nothing but the Mod Menu entry class (and its metadata line) may name Mod Menu; common code never does. */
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
        // the stub lives in its own source set, outside src/main
        check(!Files.exists(Path.of("src/main/java/com/terraformersmc")));
        check(Files.exists(Path.of("src/modmenuStub/java/com/terraformersmc/modmenu/api/ModMenuApi.java")));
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

    private static void throwsIo(IoRun r) {
        checks++;
        try { r.run(); } catch (IOException e) { return; } catch (Exception e) {
            throw new AssertionError("check " + checks + ": wrong exception " + e);
        }
        throw new AssertionError("check " + checks + ": expected IOException");
    }

    static { if (SettingType.values().length != 4) throw new AssertionError(); }
}
