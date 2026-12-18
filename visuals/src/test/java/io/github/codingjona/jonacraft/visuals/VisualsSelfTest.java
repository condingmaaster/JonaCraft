package io.github.codingjona.jonacraft.visuals;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.codingjona.jonacraft.visuals.logic.VisualsConfig;
import io.github.codingjona.jonacraft.visuals.logic.VisualsMath;
import io.github.codingjona.jonacraft.visuals.logic.VisualsMath.FireTransform;
import io.github.codingjona.jonacraft.visuals.logic.VisualsMath.HeldTransform;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;

/**
 * Self-test in the house style: config parsing/clamping, transform arithmetic and static mod
 * metadata checks (client-only, mixin classes exist). Never starts Minecraft and never loads a
 * Minecraft or mixin class (class files are only read as resources).
 */
public final class VisualsSelfTest {
    private static int checks;
    private static final float EPS = 1.0e-5f;
    private static final String BASE = "io/github/codingjona/jonacraft/visuals/";

    public static void main(String[] args) throws Exception {
        defaults();
        parsing();
        clamping();
        ids();
        fileHandling();
        migration();
        heldTransform();
        fireTransform();
        metadata();
        purity();
        System.out.println("VisualsSelfTest passed: " + checks + " checks");
    }

    // --------------------------------------------------------------- config

    private static void defaults() throws IOException {
        VisualsConfig d = VisualsConfig.DEFAULTS;
        check(d.enabled() && d.heldItemsEnabled() && d.fireOverlayEnabled());
        near(0.8f, d.heldItemsScale());
        near(-0.10f, d.heldItemsOffsetY());
        equal(Set.of("minecraft:shield", "minecraft:totem_of_undying"), d.heldItemIds());
        near(0.33f, d.fireOverlayHeight());
        near(0.6f, d.fireOverlayOpacity());
        check(!d.fireOverlayHideWithFireResistance());
        check(d.heldItemsActive() && d.fireOverlayActive());

        equal(d, VisualsConfig.parse(null));
        equal(d, VisualsConfig.parse(new Properties()));
        // The generated default file must describe exactly the defaults.
        equal(d, VisualsConfig.parse(props(VisualsConfig.defaultFileText())));
        for (String key : List.of(VisualsConfig.KEY_FORMAT, VisualsConfig.KEY_ENABLED, VisualsConfig.KEY_HELD_ENABLED, VisualsConfig.KEY_HELD_SCALE,
                VisualsConfig.KEY_HELD_OFFSET_Y, VisualsConfig.KEY_HELD_IDS, VisualsConfig.KEY_FIRE_ENABLED,
                VisualsConfig.KEY_FIRE_HEIGHT, VisualsConfig.KEY_FIRE_OPACITY, VisualsConfig.KEY_FIRE_HIDE_WITH_RESISTANCE)) {
            check(props(VisualsConfig.defaultFileText()).containsKey(key));
        }
        equal("jonacraft_visuals.properties", VisualsConfig.FILE_NAME);
        equal("2", props(VisualsConfig.defaultFileText()).getProperty(VisualsConfig.KEY_FORMAT));

        VisualsConfig off = VisualsConfig.DISABLED;
        check(!off.enabled() && !off.heldItemsActive() && !off.fireOverlayActive());
    }

    private static void parsing() throws IOException {
        VisualsConfig c = VisualsConfig.parse(props(String.join("\n",
                "enabled = yes",
                "held_items.enabled=ON",
                "held_items.scale= 0,5 ",
                "held_items.offset_y=-0.2",
                "held_items.ids= Shield , minecraft:bow",
                "fire_overlay.enabled=1",
                "fire_overlay.height=0.25",
                "fire_overlay.opacity=0.4",
                "fire_overlay.hide_with_fire_resistance=true")));
        check(c.enabled() && c.heldItemsEnabled() && c.fireOverlayEnabled() && c.fireOverlayHideWithFireResistance());
        near(0.5f, c.heldItemsScale());
        near(-0.2f, c.heldItemsOffsetY());
        equal(Set.of("minecraft:shield", "minecraft:bow"), c.heldItemIds());
        near(0.25f, c.fireOverlayHeight());
        near(0.4f, c.fireOverlayOpacity());

        // Malformed values fall back to the defaults instead of throwing.
        VisualsConfig bad = VisualsConfig.parse(props(String.join("\n",
                "enabled=maybe",
                "held_items.enabled=",
                "held_items.scale=big",
                "held_items.offset_y=NaN",
                "fire_overlay.enabled=2",
                "fire_overlay.height=Infinity",
                "fire_overlay.opacity=1e999",
                "fire_overlay.hide_with_fire_resistance=???",
                "unknown.key=1")));
        VisualsConfig d = VisualsConfig.DEFAULTS;
        equal(d, bad);

        // Switches.
        VisualsConfig master = VisualsConfig.parse(props("enabled=false"));
        check(!master.heldItemsActive() && !master.fireOverlayActive());
        VisualsConfig heldOff = VisualsConfig.parse(props("held_items.enabled=off"));
        check(!heldOff.heldItemsActive() && heldOff.fireOverlayActive());
        VisualsConfig fireOff = VisualsConfig.parse(props("fire_overlay.enabled=no"));
        check(fireOff.heldItemsActive() && !fireOff.fireOverlayActive());
        // An explicitly empty id list changes no item.
        VisualsConfig noIds = VisualsConfig.parse(props("held_items.ids="));
        check(noIds.heldItemIds().isEmpty() && !noIds.heldItemsActive());
    }

    private static void clamping() throws IOException {
        VisualsConfig low = VisualsConfig.parse(props(
                "held_items.scale=-3\nheld_items.offset_y=-99\nfire_overlay.height=-1\nfire_overlay.opacity=-0.5"));
        near(VisualsConfig.MIN_SCALE, low.heldItemsScale());
        near(VisualsConfig.MIN_OFFSET_Y, low.heldItemsOffsetY());
        near(0.0f, low.fireOverlayHeight());
        near(0.0f, low.fireOverlayOpacity());

        VisualsConfig high = VisualsConfig.parse(props(
                "held_items.scale=7\nheld_items.offset_y=99\nfire_overlay.height=4\nfire_overlay.opacity=1.5"));
        near(VisualsConfig.MAX_SCALE, high.heldItemsScale());
        near(VisualsConfig.MAX_OFFSET_Y, high.heldItemsOffsetY());
        near(1.0f, high.fireOverlayHeight());
        near(1.0f, high.fireOverlayOpacity());

        // The record constructor clamps too, so no caller can build an out-of-range config.
        VisualsConfig direct = new VisualsConfig(true, true, Float.NaN, Float.POSITIVE_INFINITY, null, true, 9f, -9f, false);
        near(VisualsConfig.DEFAULT_SCALE, direct.heldItemsScale());
        near(VisualsConfig.DEFAULT_OFFSET_Y, direct.heldItemsOffsetY());
        check(direct.heldItemIds().isEmpty());
        near(1.0f, direct.fireOverlayHeight());
        near(0.0f, direct.fireOverlayOpacity());
        check(VisualsConfig.MIN_SCALE > 0.0f && VisualsConfig.MAX_SCALE == 1.0f);
    }

    private static void ids() {
        equal(Set.of("minecraft:shield"), VisualsConfig.parseIds("shield"));
        equal(Set.of("minecraft:shield"), VisualsConfig.parseIds(" SHIELD, minecraft:shield ,,"));
        equal(Set.of("mod_a:big.item/x-1"), VisualsConfig.parseIds("mod_a:big.item/x-1"));
        equal(Set.of("minecraft:bow"), VisualsConfig.parseIds("a:b:c, bad!id, :x, x:, minecraft:bow"));
        check(VisualsConfig.parseIds(null).isEmpty());
        check(VisualsConfig.parseIds("  ").isEmpty());
        equal(List.of("minecraft:b", "minecraft:a"), List.copyOf(VisualsConfig.parseIds("b;a b")));
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 500; i++) many.append("item_").append(i).append(',');
        equal(VisualsConfig.MAX_IDS, VisualsConfig.parseIds(many.toString()).size());
        boolean immutable = false;
        try {
            VisualsConfig.DEFAULTS.heldItemIds().add("minecraft:stick");
        } catch (UnsupportedOperationException expected) {
            immutable = true;
        }
        check(immutable);
    }

    private static void fileHandling() throws IOException {
        Path dir = Files.createTempDirectory("jonacraft-visuals-selftest");
        try {
            Path file = dir.resolve("config").resolve(VisualsConfig.FILE_NAME);
            // Missing file: defaults are returned and the commented default file is written.
            equal(VisualsConfig.DEFAULTS, VisualsConfig.load(file));
            check(Files.isRegularFile(file));
            equal(VisualsConfig.defaultFileText(), Files.readString(file, StandardCharsets.UTF_8));
            equal(VisualsConfig.DEFAULTS, VisualsConfig.load(file));

            Files.writeString(file, "enabled=false\nheld_items.scale=0.5\n", StandardCharsets.UTF_8);
            VisualsConfig loaded = VisualsConfig.load(file);
            check(!loaded.enabled());
            near(0.5f, loaded.heldItemsScale());

            // Garbage, invalid UTF-8/escapes and a directory in place of the file never throw.
            Files.write(file, new byte[] {(byte) 0xff, (byte) 0xfe, 0, 1, 2, '=', (byte) 0xc3, '\n'});
            equal(VisualsConfig.DEFAULTS, VisualsConfig.load(file));
            Files.writeString(file, "held_items.scale=\\u12\n", StandardCharsets.UTF_8);
            equal(VisualsConfig.DEFAULTS, VisualsConfig.load(file));
            equal(VisualsConfig.DEFAULTS, VisualsConfig.load(dir));
            equal(VisualsConfig.DEFAULTS, VisualsConfig.load(null));
            // Parent is a regular file: the default file cannot be created, still no exception.
            equal(VisualsConfig.DEFAULTS, VisualsConfig.load(file.resolve("child").resolve(VisualsConfig.FILE_NAME)));
        } finally {
            try (var paths = Files.walk(dir)) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    private static void migration() throws IOException {
        // Format-1 file exactly as the previous version wrote it: untouched defaults are upgraded.
        String legacy = String.join("\n",
                "enabled=true",
                "held_items.enabled=true",
                "held_items.scale=0.7",
                "held_items.offset_y=-0.12",
                "held_items.ids=minecraft:shield,minecraft:totem_of_undying",
                "fire_overlay.enabled=true",
                "fire_overlay.height=0.33",
                "fire_overlay.opacity=0.6",
                "fire_overlay.hide_with_fire_resistance=false");
        Properties p = props(legacy);
        check(VisualsConfig.migrate(p));
        equal("2", p.getProperty(VisualsConfig.KEY_FORMAT));
        equal(VisualsConfig.DEFAULTS, VisualsConfig.parse(p));
        // Second run: already format 2, nothing changes.
        check(!VisualsConfig.migrate(p));
        check(!VisualsConfig.migrate(null));

        // Hand-edited values stay; only the value still equal to the old default moves.
        Properties edited = props("held_items.scale=0.5\nheld_items.offset_y=-0,12\nfire_overlay.height=0.2");
        check(VisualsConfig.migrate(edited));
        VisualsConfig e = VisualsConfig.parse(edited);
        near(0.5f, e.heldItemsScale());
        near(VisualsConfig.DEFAULT_OFFSET_Y, e.heldItemsOffsetY());
        near(0.2f, e.fireOverlayHeight());
        Properties edited2 = props("held_items.scale=0.70\nheld_items.offset_y=-0.3");
        check(VisualsConfig.migrate(edited2));
        near(VisualsConfig.DEFAULT_SCALE, VisualsConfig.parse(edited2).heldItemsScale());
        near(-0.3f, VisualsConfig.parse(edited2).heldItemsOffsetY());
        // Malformed format numbers count as format 1; newer formats are left alone.
        Properties weird = props("format=abc\nheld_items.scale=0.7");
        check(VisualsConfig.migrate(weird));
        near(VisualsConfig.DEFAULT_SCALE, VisualsConfig.parse(weird).heldItemsScale());
        Properties newer = props("format=3\nheld_items.scale=0.7");
        check(!VisualsConfig.migrate(newer));
        near(0.7f, VisualsConfig.parse(newer).heldItemsScale());
        // A format-2 file keeps 0.7 when the player chose it deliberately.
        Properties chosen = props("format=2\nheld_items.scale=0.7\nheld_items.offset_y=-0.12");
        check(!VisualsConfig.migrate(chosen));
        near(0.7f, VisualsConfig.parse(chosen).heldItemsScale());
        near(-0.12f, VisualsConfig.parse(chosen).heldItemsOffsetY());

        Path dir = Files.createTempDirectory("jonacraft-visuals-migration");
        try {
            Path file = dir.resolve(VisualsConfig.FILE_NAME);
            Files.writeString(file, legacy + "\nheld_items.ids=minecraft:shield , bow\n", StandardCharsets.UTF_8);
            VisualsConfig.Loaded first = VisualsConfig.loadReport(file);
            check(first.migrated());
            near(VisualsConfig.DEFAULT_SCALE, first.config().heldItemsScale());
            near(VisualsConfig.DEFAULT_OFFSET_Y, first.config().heldItemsOffsetY());
            equal(Set.of("minecraft:shield", "minecraft:bow"), first.config().heldItemIds());
            // Rewritten once: format line present, hand-edited raw id text kept verbatim.
            Properties written = props(Files.readString(file, StandardCharsets.UTF_8));
            equal("2", written.getProperty(VisualsConfig.KEY_FORMAT));
            equal("minecraft:shield , bow", written.getProperty(VisualsConfig.KEY_HELD_IDS));
            equal(Float.toString(VisualsConfig.DEFAULT_SCALE), written.getProperty(VisualsConfig.KEY_HELD_SCALE));
            String afterFirst = Files.readString(file, StandardCharsets.UTF_8);
            VisualsConfig.Loaded second = VisualsConfig.loadReport(file);
            check(!second.migrated());
            equal(first.config(), second.config());
            equal(afterFirst, Files.readString(file, StandardCharsets.UTF_8));
            // Backslashes survive the rewrite.
            Files.writeString(file, "held_items.ids=minecraft:shield\\\\x\n", StandardCharsets.UTF_8);
            check(VisualsConfig.loadReport(file).migrated());
            equal("minecraft:shield\\x", props(Files.readString(file, StandardCharsets.UTF_8)).getProperty(VisualsConfig.KEY_HELD_IDS));
        } finally {
            try (var paths = Files.walk(dir)) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
        check(VisualsConfig.LEGACY_DEFAULT_SCALE != VisualsConfig.DEFAULT_SCALE);
        check(VisualsConfig.LEGACY_DEFAULT_OFFSET_Y != VisualsConfig.DEFAULT_OFFSET_Y);
    }

    // ----------------------------------------------------------- arithmetic

    private static void heldTransform() throws IOException {
        VisualsConfig d = VisualsConfig.DEFAULTS;
        HeldTransform idle = VisualsMath.held(d, true, false);
        near(0.8f, idle.scale());
        near(-0.10f, idle.offsetY());
        check(!idle.isIdentity());

        // Blocking: only half of the reduction, so the raised shield stays recognisable.
        HeldTransform blocking = VisualsMath.held(d, true, true);
        near(0.9f, blocking.scale());
        near(-0.05f, blocking.offsetY());
        check(blocking.scale() > idle.scale() && blocking.offsetY() > idle.offsetY());

        // Not listed, null config or any switch off: exact identity (vanilla).
        equal(HeldTransform.IDENTITY, VisualsMath.held(d, false, false));
        equal(HeldTransform.IDENTITY, VisualsMath.held(d, false, true));
        equal(HeldTransform.IDENTITY, VisualsMath.held(null, true, false));
        equal(HeldTransform.IDENTITY, VisualsMath.held(VisualsConfig.DISABLED, true, false));
        equal(HeldTransform.IDENTITY, VisualsMath.held(VisualsConfig.parse(props("enabled=false")), true, true));
        equal(HeldTransform.IDENTITY, VisualsMath.held(VisualsConfig.parse(props("held_items.enabled=false")), true, false));
        check(HeldTransform.IDENTITY.isIdentity());
        // Vanilla values in the file give an identity transform as well.
        check(VisualsMath.held(VisualsConfig.parse(props("held_items.scale=1\nheld_items.offset_y=0")), true, false).isIdentity());

        // Whole clamped range: scale stays in [MIN_SCALE, 1], blocking is never smaller than idle.
        for (float scale = -1.0f; scale <= 2.0f; scale += 0.05f) {
            for (float offset = -1.0f; offset <= 1.0f; offset += 0.25f) {
                VisualsConfig c = new VisualsConfig(true, true, scale, offset, Set.of("minecraft:shield"), true, 0.3f, 0.5f, false);
                HeldTransform a = VisualsMath.held(c, true, false);
                HeldTransform b = VisualsMath.held(c, true, true);
                check(a.scale() >= VisualsConfig.MIN_SCALE - EPS && a.scale() <= 1.0f);
                check(b.scale() >= a.scale() && b.scale() <= 1.0f);
                check(Math.abs(b.offsetY()) <= Math.abs(a.offsetY()));
                check(a.offsetY() >= VisualsConfig.MIN_OFFSET_Y && a.offsetY() <= VisualsConfig.MAX_OFFSET_Y);
            }
        }
    }

    private static void fireTransform() throws IOException {
        // Geometry of the vanilla quads under the fixed 70 degree hand projection.
        near(0.35010f, (float) VisualsMath.FIRE_HALF_VIEW);
        near(0.2f, (float) VisualsMath.FIRE_VANILLA_TOP);
        near(0.78563f, (float) VisualsMath.vanillaFireCoverage());

        near(0.0f, VisualsMath.fireOffsetY(1.0f));
        near(0.0f, VisualsMath.fireOffsetY((float) VisualsMath.vanillaFireCoverage()));
        near(0.0f, VisualsMath.fireOffsetY(Float.NaN));
        near(-0.55010f, VisualsMath.fireOffsetY(0.0f));
        near(-0.55010f, VisualsMath.fireOffsetY(-5.0f));
        near(-0.2f, VisualsMath.fireOffsetY(0.5f));
        float previous = VisualsMath.fireOffsetY(0.0f);
        for (float h = 0.0f; h <= 1.0f; h += 0.01f) {
            float offset = VisualsMath.fireOffsetY(h);
            check(offset <= 0.0f && offset >= previous - EPS);
            // The shifted top edge lands on the requested share of the screen (below vanilla coverage).
            if (h < VisualsMath.vanillaFireCoverage()) {
                double top = (VisualsMath.FIRE_VANILLA_TOP + offset + VisualsMath.FIRE_HALF_VIEW) / (2.0 * VisualsMath.FIRE_HALF_VIEW);
                near(h, (float) top);
            }
            previous = offset;
        }

        VisualsConfig d = VisualsConfig.DEFAULTS;
        FireTransform normal = VisualsMath.fire(d, false);
        check(normal.render() && !normal.isVanilla());
        near(VisualsMath.fireOffsetY(0.33f), normal.offsetY());
        near(-0.31903f, normal.offsetY());
        near(0.6f, normal.opacity());

        // Fire Resistance: half the height and half the opacity again.
        FireTransform resistant = VisualsMath.fire(d, true);
        check(resistant.render());
        near(VisualsMath.fireOffsetY(0.165f), resistant.offsetY());
        near(0.3f, resistant.opacity());
        check(resistant.offsetY() < normal.offsetY() && resistant.opacity() < normal.opacity());

        VisualsConfig hide = VisualsConfig.parse(props("fire_overlay.hide_with_fire_resistance=true"));
        equal(FireTransform.HIDDEN, VisualsMath.fire(hide, true));
        equal(normal, VisualsMath.fire(hide, false));
        check(!FireTransform.HIDDEN.render());

        // Zero height or opacity hides; switches off give exact vanilla.
        equal(FireTransform.HIDDEN, VisualsMath.fire(VisualsConfig.parse(props("fire_overlay.height=0")), false));
        equal(FireTransform.HIDDEN, VisualsMath.fire(VisualsConfig.parse(props("fire_overlay.opacity=0")), false));
        equal(FireTransform.VANILLA, VisualsMath.fire(null, true));
        equal(FireTransform.VANILLA, VisualsMath.fire(VisualsConfig.DISABLED, true));
        equal(FireTransform.VANILLA, VisualsMath.fire(VisualsConfig.parse(props("enabled=false")), true));
        equal(FireTransform.VANILLA, VisualsMath.fire(VisualsConfig.parse(props("fire_overlay.enabled=false")), false));
        check(FireTransform.VANILLA.isVanilla());
        check(VisualsMath.fire(VisualsConfig.parse(props("fire_overlay.height=1\nfire_overlay.opacity=1")), false).isVanilla());

        for (float h = -0.5f; h <= 1.5f; h += 0.1f) {
            for (float o = -0.5f; o <= 1.5f; o += 0.1f) {
                VisualsConfig c = new VisualsConfig(true, true, 0.7f, 0f, Set.of(), true, h, o, false);
                for (boolean fr : new boolean[] {false, true}) {
                    FireTransform t = VisualsMath.fire(c, fr);
                    check(t.opacity() >= 0.0f && t.opacity() <= 1.0f && t.offsetY() <= 0.0f && Float.isFinite(t.offsetY()));
                    check(t.render() == (c.fireOverlayHeight() > 0.0f && c.fireOverlayOpacity() > 0.0f));
                }
            }
        }
    }

    // ------------------------------------------------------------- metadata

    private static void metadata() throws IOException {
        JsonObject mod = json("fabric.mod.json");
        equal("jonacraft_visuals", mod.get("id").getAsString());
        equal("MIT", mod.get("license").getAsString());
        // Client-only mod: a dedicated server's Fabric Loader skips it entirely.
        equal("client", mod.get("environment").getAsString());

        JsonObject entrypoints = mod.getAsJsonObject("entrypoints");
        equal(Set.of("client"), entrypoints.keySet());
        JsonArray client = entrypoints.getAsJsonArray("client");
        equal(1, client.size());
        String entry = client.get(0).getAsString();
        equal("io.github.codingjona.jonacraft.visuals.client.JonaCraftVisualsClient", entry);
        check(classExists(entry));

        JsonObject depends = mod.getAsJsonObject("depends");
        equal("1.21.1", depends.get("minecraft").getAsString());
        equal(">=21", depends.get("java").getAsString());
        check(depends.has("fabric-api") && depends.has("fabricloader"));

        JsonArray mixinConfigs = mod.getAsJsonArray("mixins");
        equal(1, mixinConfigs.size());
        JsonObject mixinEntry = mixinConfigs.get(0).getAsJsonObject();
        equal("client", mixinEntry.get("environment").getAsString());
        String configName = mixinEntry.get("config").getAsString();
        equal("jonacraft_visuals.mixins.json", configName);

        JsonObject mixins = json(configName);
        check(mixins.get("required").getAsBoolean());
        equal("JAVA_21", mixins.get("compatibilityLevel").getAsString());
        equal("jonacraft_visuals.refmap.json", mixins.get("refmap").getAsString());
        String pkg = mixins.get("package").getAsString();
        equal("io.github.codingjona.jonacraft.visuals.client.mixin", pkg);
        // No common or server-side mixins at all; everything sits in the client list.
        check(!mixins.has("mixins") || mixins.getAsJsonArray("mixins").isEmpty());
        check(!mixins.has("server") || mixins.getAsJsonArray("server").isEmpty());
        JsonArray clientMixins = mixins.getAsJsonArray("client");
        equal(2, clientMixins.size());
        Set<String> names = new java.util.HashSet<>();
        for (JsonElement element : clientMixins) {
            String name = element.getAsString();
            check(names.add(name));
            check(classExists(pkg + "." + name));
            // Each listed class really is a mixin (annotation descriptor is in its constant pool).
            check(classBytes(pkg + "." + name).contains("Lorg/spongepowered/asm/mixin/Mixin;"));
        }
        equal(Set.of("ItemInHandRendererMixin", "ScreenEffectRendererMixin"), names);
        check(mixins.getAsJsonObject("injectors").get("defaultRequire").getAsInt() >= 1);

        // Targets named in the mixin classes are the ones verified with javap and documented.
        String held = classBytes(pkg + ".ItemInHandRendererMixin");
        check(held.contains("net/minecraft/client/renderer/ItemInHandRenderer"));
        check(held.contains("renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"));
        String fire = classBytes(pkg + ".ScreenEffectRendererMixin");
        check(fire.contains("net/minecraft/client/renderer/ScreenEffectRenderer"));
        check(fire.contains("renderFire(Lnet/minecraft/client/Minecraft;Lcom/mojang/blaze3d/vertex/PoseStack;)V"));
        check(!fire.contains("renderWater") && !fire.contains("renderTex"));
    }

    /** The tested logic package must stay free of Minecraft, Fabric and mixin references. */
    private static void purity() throws IOException {
        for (String name : List.of("VisualsConfig", "VisualsMath", "VisualsMath$HeldTransform", "VisualsMath$FireTransform")) {
            String bytes = classBytes("io.github.codingjona.jonacraft.visuals.logic." + name);
            check(!bytes.contains("net/minecraft") && !bytes.contains("com/mojang"));
            check(!bytes.contains("net/fabricmc") && !bytes.contains("org/spongepowered"));
        }
        check(BASE.equals("io/github/codingjona/jonacraft/visuals/"));
    }

    // -------------------------------------------------------------- helpers

    private static Properties props(String text) throws IOException {
        Properties properties = new Properties();
        properties.load(new StringReader(text));
        return properties;
    }

    private static JsonObject json(String resource) throws IOException {
        try (InputStream in = VisualsSelfTest.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) throw new AssertionError("Missing resource " + resource);
            return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static boolean classExists(String className) {
        return VisualsSelfTest.class.getClassLoader().getResource(className.replace('.', '/') + ".class") != null;
    }

    /** Class file read as a resource (never loaded), decoded so constant-pool strings can be searched. */
    private static String classBytes(String className) throws IOException {
        String path = className.replace('.', '/') + ".class";
        try (InputStream in = VisualsSelfTest.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) throw new AssertionError("Missing class file " + path);
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Check failed (after " + checks + " passed checks)");
        checks++;
    }

    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("Expected " + expected + " but got " + actual + " (after " + checks + " passed checks)");
        }
        checks++;
    }

    private static void near(float expected, float actual) {
        if (!(Math.abs(expected - actual) <= EPS)) {
            throw new AssertionError("Expected " + expected + " but got " + actual + " (after " + checks + " passed checks)");
        }
        checks++;
    }
}
