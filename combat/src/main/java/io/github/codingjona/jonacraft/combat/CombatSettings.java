package io.github.codingjona.jonacraft.combat;

import io.github.codingjona.jonacraft.combat.logic.CombatConfig;
import io.github.codingjona.jonacraft.combat.logic.Move;
import net.fabricmc.loader.api.FabricLoader;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Publishes the master switch and the move switches to the JonaCraft settings screen (object share
 * {@code jonacraft_core:settings}, plain JDK maps, no compile dependency on Core). The file is read once at startup,
 * so every entry needs a restart; the screen edits only the one line of {@code jonacraft_combat.properties}.
 */
final class CombatSettings {
    private static final String SHARE_KEY = "jonacraft_core:settings";
    private static final String FILE = JonaCraftCombat.MOD_ID + ".properties";

    private CombatSettings() {}

    @SuppressWarnings("unchecked")
    static void publish() {
        var share = FabricLoader.getInstance().getObjectShare();
        Object existing = share.get(SHARE_KEY);
        List<Object> list;
        if (existing instanceof List<?> l) {
            list = (List<Object>) l;
        } else {
            list = new CopyOnWriteArrayList<>();
            share.put(SHARE_KEY, list);
        }
        list.add(entry("combat.enabled", "enabled"));
        for (Move move : CombatConfig.SWITCHABLE) {
            String key = move == Move.COMBO_1 ? "combo" : move.id();
            list.add(entry("combat.moves." + key, "moves." + key));
        }
    }

    private static Map<String, Object> entry(String id, String key) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("module", JonaCraftCombat.MOD_ID);
        m.put("label", JonaCraftCombat.MOD_ID + ".setting." + key);
        m.put("type", "boolean");
        m.put("default", "true");
        m.put("restart", true);
        m.put("file", FILE);
        m.put("key", key);
        return m;
    }
}
