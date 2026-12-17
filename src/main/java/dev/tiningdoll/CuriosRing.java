package dev.tiningdoll;

import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

final class CuriosRing {
    private CuriosRing() {
    }

    private static final class CurioDoll extends DollItem implements ICurioItem {
        private CurioDoll(Block block, Item.Properties properties) {
            super(block, properties);
        }
    }

    static DollItem createDoll(Block block, Item.Properties properties) {
        return new CurioDoll(block, properties);
    }
}
