package dev.tiningdoll;

import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    private static final DeferredRegister<BlockEntityType<?>> TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, DollMod.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DollBlockEntity>> DOLL =
            TYPES.register("doll", () -> new BlockEntityType<>(DollBlockEntity::new, Set.of(ModBlocks.DOLL.get()), null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DollConfigMachineBlockEntity>> CONFIG_MACHINE =
            TYPES.register("config_machine", () -> new BlockEntityType<>(DollConfigMachineBlockEntity::new,
                    Set.of(ModBlocks.CONFIG_MACHINE.get()), null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DollVisualizerBlockEntity>> MUSIC_VISUALIZER =
            TYPES.register("music_visualizer", () -> new BlockEntityType<>(DollVisualizerBlockEntity::new,
                    Set.of(ModBlocks.MUSIC_VISUALIZER.get()), null));

    private ModBlockEntities() {
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
    }
}
