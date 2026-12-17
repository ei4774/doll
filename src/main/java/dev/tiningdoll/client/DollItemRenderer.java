package dev.tiningdoll.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.tiningdoll.DollItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

final class DollItemRenderer extends BlockEntityWithoutLevelRenderer {
    static final IClientItemExtensions EXTENSIONS = new IClientItemExtensions() {
        private BlockEntityWithoutLevelRenderer renderer;

        @Override
        public BlockEntityWithoutLevelRenderer getCustomRenderer() {
            if (renderer == null) renderer = new DollItemRenderer(Minecraft.getInstance());
            return renderer;
        }
    };

    private final Minecraft minecraft;

    private DollItemRenderer(Minecraft minecraft) {
        super(minecraft.getBlockEntityRenderDispatcher(), minecraft.getEntityModels());
        this.minecraft = minecraft;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay) {
        if (context == ItemDisplayContext.HEAD) DollVisual.onHead(pose);
        DollVisual.render(minecraft.getItemRenderer(), stack, DollItem.held(stack), minecraft.level,
                pose, buffers, light, overlay);
    }
}
