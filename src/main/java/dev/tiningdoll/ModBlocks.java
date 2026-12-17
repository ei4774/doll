package dev.tiningdoll;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(DollMod.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(DollMod.MOD_ID);

    public static final DeferredBlock<Block> DOLL = BLOCKS.register("doll",
            () -> new DollBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOL)
                    .strength(0.65F)
                    .noOcclusion()
                    .sound(SoundType.WOOL)));

    public static final DeferredBlock<Block> CONFIG_MACHINE = BLOCKS.register("config_machine",
            () -> new DollConfigMachineBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0F)
                    .sound(SoundType.METAL)));

    public static final DeferredBlock<Block> MUSIC_VISUALIZER = BLOCKS.register("music_visualizer",
            () -> new DollVisualizerBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD).strength(2.0F).sound(SoundType.WOOD)));

    public static final DeferredHolder<Item, BlockItem> DOLL_ITEM = ITEMS.register("doll",
            () -> CuriosCompat.isLoaded()
                    ? CuriosRing.createDoll(DOLL.get(), new Item.Properties())
                    : new DollItem(DOLL.get(), new Item.Properties()));

    public static final DeferredHolder<Item, BlockItem> CONFIG_MACHINE_ITEM = ITEMS.register("config_machine",
            () -> new BlockItem(CONFIG_MACHINE.get(), new Item.Properties()));

    public static final DeferredHolder<Item, BlockItem> MUSIC_VISUALIZER_ITEM = ITEMS.register("music_visualizer",
            () -> new BlockItem(MUSIC_VISUALIZER.get(), new Item.Properties()));

    private ModBlocks() {
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
    }
}
