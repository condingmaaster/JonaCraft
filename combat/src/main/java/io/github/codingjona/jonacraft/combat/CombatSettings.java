package io.github.codingjona.jonacraft.combat;

import io.github.codingjona.jonacraft.combat.logic.CombatConfig;
import io.github.codingjona.jonacraft.combat.logic.Move;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Publishes the master switch and the move switches to the JonaCraft settings screen (object share
 * {@code jonacraft_core:settings}, plain JDK maps, no compile dependency on Core). The file is read once at startup,
 * so every entry needs a restart; the screen edits only the one line of {@code jonacraft_combat.properties}. The
 * module's reader takes only {@code true} and {@code false}. A moves switch has no effect while the master is off.
 */
final class CombatSettings {
    private static final String SHARE_KEY = "jonacraft_core:settings";
    private static final String FILE = JonaCraftCombat.MOD_ID + ".properties";
    private static final Logger LOG = LoggerFactory.getLogger("jonacraft_combat");

    private CombatSettings() {}

    static void publish() {
        List<Map<String, Object>> maps = new ArrayList<>();
        maps.add(entry("combat.enabled", "enabled", null));
        for (Move move : CombatConfig.SWITCHABLE) {
            String key = move == Move.COMBO_1 ? "combo" : move.id();
            maps.add(entry("combat.moves." + key, "moves." + key, "combat.enabled"));
        }
        add(maps);
    }

    @SuppressWarnings("unchecked")
    private static void add(List<Map<String, Object>> maps) {
        try {
            var share = FabricLoader.getInstance().getObjectShare();
            Object existing = share.get(SHARE_KEY);
            List<Object> list;
            if (existing == null) {
                list = new CopyOnWriteArrayList<>();
                share.put(SHARE_KEY, list);
            } else if (existing instanceof List<?> l) {
                list = (List<Object>) l;
            } else {
                LOG.warn("settings screen: object share key {} holds a {}, not a list; Combat settings not published",
                        SHARE_KEY, existing.getClass().getName());
                return;
            }
            list.addAll(maps);
        } catch (RuntimeException e) {
            LOG.warn("settings screen: could not publish Combat settings: {}", e.toString());
        }
    }

    private static Map<String, Object> entry(String id, String key, String dependsOn) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("module", JonaCraftCombat.MOD_ID);
        m.put("label", JonaCraftCombat.MOD_ID + ".setting." + key);
        m.put("type", "boolean");
        m.put("default", "true");
        m.put("restart", true);
        if (dependsOn != null) m.put("dependsOn", dependsOn);
        m.put("file", FILE);
        m.put("key", key);
        return m;
    }
}
