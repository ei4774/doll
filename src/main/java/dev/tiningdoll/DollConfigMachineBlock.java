package dev.tiningdoll;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public final class DollConfigMachineBlock extends BaseEntityBlock {
    public static final MapCodec<DollConfigMachineBlock> CODEC = simpleCodec(DollConfigMachineBlock::new);

    public DollConfigMachineBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DollConfigMachineBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (level.getBlockEntity(pos) instanceof DollConfigMachineBlockEntity machine) {
            player.openMenu(machine, machine::writeOpeningData);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof DollConfigMachineBlockEntity machine) {
            if (!level.isClientSide) {
                ItemStack stack = machine.inventory().getItem(0);
                if (!stack.isEmpty()) popResource(level, pos, stack);
            }
            super.onRemove(state, level, pos, newState, movedByPiston);
        } else {
            super.onRemove(state, level, pos, newState, movedByPiston);
        }
    }
}
