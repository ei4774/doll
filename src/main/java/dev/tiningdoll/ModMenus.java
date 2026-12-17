package dev.tiningdoll;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    private static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, DollMod.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<DollConfigMachineMenu>> CONFIG_MACHINE =
            MENUS.register("config_machine", () -> IMenuTypeExtension.create(DollConfigMachineMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<DollVisualizerMenu>> MUSIC_VISUALIZER =
            MENUS.register("music_visualizer", () -> IMenuTypeExtension.create(DollVisualizerMenu::new));

    private ModMenus() {
    }

    public static void register(IEventBus bus) {
        MENUS.register(bus);
    }
}
