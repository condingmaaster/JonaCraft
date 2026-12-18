import java.io.PrintWriter;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.OverworldBiomeBuilder;

public class DumpOverworldBiomes {
    public static void main(String[] args) throws Exception {
        try (PrintWriter out = new PrintWriter(args[0])) {
            java.lang.reflect.Method m = OverworldBiomeBuilder.class.getDeclaredMethod("addBiomes", java.util.function.Consumer.class);
            m.setAccessible(true);
            m.invoke(new OverworldBiomeBuilder(), (java.util.function.Consumer<com.mojang.datafixers.util.Pair<Climate.ParameterPoint, net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome>>>) pair -> {
                Climate.ParameterPoint p = pair.getFirst();
                StringBuilder b = new StringBuilder(pair.getSecond().location().toString());
                for (Climate.Parameter q : new Climate.Parameter[] {p.temperature(), p.humidity(), p.continentalness(),
                        p.erosion(), p.depth(), p.weirdness()}) {
                    b.append(' ').append(q.min()).append(' ').append(q.max());
                }
                b.append(' ').append(p.offset());
                out.println(b);
            });
        }
    }
}
