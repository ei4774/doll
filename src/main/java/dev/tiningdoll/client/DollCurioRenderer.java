package dev.tiningdoll.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.tiningdoll.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;
import top.theillusivec4.curios.api.client.ICurioRenderer;

final class DollCurioRenderer implements ICurioRenderer {
    static void register() {
        CuriosRendererRegistry.register(ModBlocks.DOLL_ITEM.get(), DollCurioRenderer::new);
    }

    @Override
    public <T extends LivingEntity, M extends EntityModel<T>> void render(ItemStack stack, SlotContext slot,
            PoseStack pose, RenderLayerParent<T, M> parent, MultiBufferSource buffers, int light,
            float limbSwing, float limbAmount, float partialTick, float age, float yaw, float pitch) {
        if (!slot.visible() || !(parent.getModel() instanceof HeadedModel model)) return;
        if (slot.entity().getItemBySlot(EquipmentSlot.HEAD).is(ModBlocks.DOLL_ITEM.get())) return;
        pose.pushPose();
        model.getHead().translateAndRotate(pose);
        CustomHeadLayer.translateToHead(pose, false);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.HEAD, light,
                OverlayTexture.NO_OVERLAY, pose, buffers, slot.entity().level(), 0);
        pose.popPose();
    }
}
