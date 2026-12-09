package com.destroystokyo.paper.block;

import net.minecraft.core.Holder;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import org.bukkit.Sound;
import org.bukkit.craftbukkit.CraftSound;

@Deprecated(forRemoval = true)
public class CraftBlockSoundGroup implements BlockSoundGroup {
    private final BlockSoundSet soundEffectType;

    public CraftBlockSoundGroup(BlockSoundSet soundEffectType) {
        this.soundEffectType = soundEffectType;
    }

    @Override
    public Sound getBreakSound() {
        return CraftSound.minecraftToBukkit(soundEffectType.breakSound().map(Holder::value).orElse(null));
    }

    @Override
    public Sound getStepSound() {
        return CraftSound.minecraftToBukkit(soundEffectType.stepSound().map(Holder::value).orElse(null));
    }

    @Override
    public Sound getPlaceSound() {
        return CraftSound.minecraftToBukkit(soundEffectType.placeSound().map(Holder::value).orElse(null));
    }

    @Override
    public Sound getHitSound() {
        return CraftSound.minecraftToBukkit(soundEffectType.hitSound().map(Holder::value).orElse(null));
    }

    @Override
    public Sound getFallSound() {
        return CraftSound.minecraftToBukkit(soundEffectType.fallSound().map(Holder::value).orElse(null));
    }
}
