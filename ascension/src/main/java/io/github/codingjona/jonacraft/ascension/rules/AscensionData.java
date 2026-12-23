package io.github.codingjona.jonacraft.ascension.rules;

import com.mojang.serialization.Codec;
import io.github.codingjona.jonacraft.ascension.JonaCraftAscension;
import io.github.codingjona.jonacraft.ascension.logic.PlayerSkills;
import io.github.codingjona.jonacraft.ascension.logic.Skill;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** Per-player skills as a persistent Fabric data attachment: saved with the player and kept on death. */
public final class AscensionData {
    private AscensionData() {}

    public static final Codec<PlayerSkills> CODEC = CompoundTag.CODEC.xmap(AscensionData::read, AscensionData::write);
    private static AttachmentType<PlayerSkills> type;

    public static void register() {
        if (type == null) {
            type = AttachmentRegistry.<PlayerSkills>create(
                    ResourceLocation.fromNamespaceAndPath(JonaCraftAscension.MOD_ID, "skills"),
                    b -> b.persistent(CODEC).copyOnDeath().initializer(PlayerSkills::new));
        }
    }

    public static PlayerSkills of(Player player) {
        return player.getAttachedOrCreate(type);
    }

    public static CompoundTag write(PlayerSkills skills) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("v", 1);
        for (Skill skill : Skill.values()) tag.putInt(skill.id(), skills.xp(skill));
        return tag;
    }

    /** Unknown or missing keys read as 0; the values are clamped by {@link PlayerSkills#set}. */
    public static PlayerSkills read(CompoundTag tag) {
        PlayerSkills skills = new PlayerSkills();
        for (Skill skill : Skill.values()) skills.set(skill, tag.getInt(skill.id()));
        return skills;
    }
}
