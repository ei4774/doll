package dev.tiningdoll;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

final class DollTags {
    static final TagKey<Item> WOOL = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(DollMod.MOD_ID, "wool"));

    private DollTags() {
    }
}
