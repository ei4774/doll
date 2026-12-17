package dev.tiningdoll;

import java.io.IOException;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

@Mod(DollMod.MOD_ID)
public final class DollMod {
    public static final String MOD_ID = "doll";
    private static final Logger LOGGER = LogUtils.getLogger();

    public DollMod(IEventBus modBus) {
        try {
            DollConfigFiles.createDirectories(FMLPaths.CONFIGDIR.get());
        } catch (IOException error) {
            LOGGER.warn("Could not create Doll configuration folders", error);
        }
        ModBlocks.register(modBus);
        ModBlockEntities.register(modBus);
        ModMenus.register(modBus);
        ModSounds.register(modBus);
        ModRecipes.register(modBus);
        modBus.addListener(DollAudioPayloads::register);
        modBus.addListener(DollSkinPayloads::register);
        modBus.addListener(DollVisualizerPayloads::register);
        modBus.addListener(DollMod::addCreativeItems);
        NeoForge.EVENT_BUS.addListener(DollBlock::onRightClick);
    }

    private static void addCreativeItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(ModBlocks.DOLL_ITEM.get());
            event.accept(ModBlocks.CONFIG_MACHINE_ITEM.get());
            event.accept(ModBlocks.MUSIC_VISUALIZER_ITEM.get());
        }
    }

}
