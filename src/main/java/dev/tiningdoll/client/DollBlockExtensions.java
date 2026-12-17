package dev.tiningdoll.client;

import dev.tiningdoll.DollBlock;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.extensions.common.IClientBlockExtensions;

final class DollBlockExtensions implements IClientBlockExtensions {
    static final DollBlockExtensions INSTANCE = new DollBlockExtensions();

    private DollBlockExtensions() {
    }

    @Override
    public boolean addHitEffects(BlockState state, Level level, HitResult target, ParticleEngine manager) {
        return state.getBlock() instanceof DollBlock
                && level instanceof ClientLevel clientLevel
                && DollParticles.hit(state, clientLevel, target, manager);
    }

    @Override
    public boolean addDestroyEffects(BlockState state, Level level, BlockPos pos, ParticleEngine manager) {
        if (!(state.getBlock() instanceof DollBlock) || !(level instanceof ClientLevel clientLevel)) return false;
        DollParticles.destroy(state, clientLevel, pos, manager);
        return true;
    }
}
