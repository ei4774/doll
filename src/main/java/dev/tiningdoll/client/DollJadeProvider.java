package dev.tiningdoll.client;

import dev.tiningdoll.DollBlock;
import dev.tiningdoll.DollBlockEntity;
import dev.tiningdoll.DollItem;
import dev.tiningdoll.DollMod;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.JadeIds;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.config.IWailaConfig;
import snownee.jade.api.ui.IElement;
import snownee.jade.api.ui.IElementHelper;

public enum DollJadeProvider implements IBlockComponentProvider {
    INSTANCE;

    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(DollMod.MOD_ID, "doll_details");

    public static void register(IWailaClientRegistration registration) {
        registration.registerBlockIcon(INSTANCE, DollBlock.class);
        registration.registerBlockComponent(INSTANCE, DollBlock.class);
        registration.addTooltipCollectedCallback((box, accessor) -> {
            if (accessor instanceof BlockAccessor block && block.getBlockEntity() instanceof DollBlockEntity) {
                box.getTooltip().remove(JadeIds.CORE_MOD_NAME);
            }
        });
    }

    @Override
    public IElement getIcon(BlockAccessor accessor, IPluginConfig config, IElement currentIcon) {
        if (!(accessor.getBlockEntity() instanceof DollBlockEntity doll)) return currentIcon;
        // Jade only inserts its ItemStackElement into the inline title layout.
        if (IWailaConfig.get().getOverlay().getIconMode() == IWailaConfig.IconMode.INLINE) {
            return IElementHelper.get().item(doll.createItemStack());
        }
        return new DollJadeIcon(doll);
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        if (!(accessor.getBlockEntity() instanceof DollBlockEntity doll)) return;
        var stack = doll.createItemStack();
        tooltip.add(Component.translatable("tooltip.doll.skin", DollItem.skinName(stack)).withStyle(ChatFormatting.GRAY));
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }
}
