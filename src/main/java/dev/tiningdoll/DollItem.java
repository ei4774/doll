package dev.tiningdoll;

import com.mojang.authlib.properties.PropertyMap;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;

public class DollItem extends BlockItem implements Equipable {
    public static final int MAX_LAYERS = 3;
    private static final Pattern SKIN_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    public DollItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    public static Optional<String> nameTagSkin(ItemStack stack) {
        if (!stack.is(Items.NAME_TAG)) return Optional.empty();
        Component customName = stack.get(DataComponents.CUSTOM_NAME);
        if (customName == null) return Optional.empty();
        String name = customName.getString().trim();
        return isValidSkinName(name) ? Optional.of(name) : Optional.empty();
    }

    public static boolean isValidSkinName(String name) {
        return name != null && SKIN_NAME.matcher(name).matches();
    }

    public static void setSkin(ItemStack stack, String name) {
        if (name != null && name.isEmpty()) {
            stack.remove(DataComponents.PROFILE);
            return;
        }
        if (!isValidSkinName(name)) throw new IllegalArgumentException("Invalid skin player name");
        ResolvableProfile current = stack.get(DataComponents.PROFILE);
        if (current != null && current.name().filter(name::equals).isPresent()) return;
        stack.set(DataComponents.PROFILE,
                new ResolvableProfile(Optional.of(name), Optional.empty(), new PropertyMap()));
    }

    public static String skinName(ItemStack stack) {
        ResolvableProfile profile = stack.get(DataComponents.PROFILE);
        return profile == null ? "Steve" : profile.name().filter(name -> !name.isBlank()).orElse("Steve");
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.doll.skin", skinName(stack)).withStyle(ChatFormatting.GRAY));
    }

    public static ItemStack held(ItemStack doll) {
        return doll.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne();
    }

    public static boolean canDisplay(ItemStack stack) {
        for (int layer = 1; stack.getItem() instanceof DollItem; layer++) {
            if (layer >= MAX_LAYERS) return false;
            stack = held(stack);
        }
        return true;
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        return canDisplay(held(context.getItemInHand())) ? super.place(context) : InteractionResult.FAIL;
    }
}
