package dev.tiningdoll.client;

import dev.tiningdoll.DollMod;
import dev.tiningdoll.ModBlocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

@Mod(value = DollMod.MOD_ID, dist = Dist.CLIENT)
public final class DollClient {
    public DollClient(IEventBus modBus) {
        modBus.addListener(DollClient::registerRenderers);
        modBus.addListener(DollClient::registerModels);
        modBus.addListener(DollClient::registerExtensions);
        modBus.addListener(DollClient::registerScreens);
        modBus.addListener(DollClient::registerCurios);
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(dev.tiningdoll.ModBlockEntities.DOLL.get(), DollRenderer::new);
    }

    private static void registerModels(ModelEvent.RegisterAdditional event) {
        event.register(DollSkinRenderer.BODY_MODEL);
    }

    private static void registerExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(DollItemRenderer.EXTENSIONS, ModBlocks.DOLL_ITEM.get());
        event.registerBlock(DollBlockExtensions.INSTANCE, ModBlocks.DOLL.get());
    }

    private static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(dev.tiningdoll.ModMenus.CONFIG_MACHINE.get(), DollConfigMachineScreen::new);
        event.register(dev.tiningdoll.ModMenus.MUSIC_VISUALIZER.get(), DollVisualizerScreen::new);
    }

    private static void registerCurios(FMLClientSetupEvent event) {
        if (dev.tiningdoll.CuriosCompat.isLoaded()) event.enqueueWork(DollCurioRenderer::register);
    }
}
