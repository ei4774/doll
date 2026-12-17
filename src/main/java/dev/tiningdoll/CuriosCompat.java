package dev.tiningdoll;

import net.neoforged.fml.ModList;

public final class CuriosCompat {
    private CuriosCompat() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded("curios");
    }

}
