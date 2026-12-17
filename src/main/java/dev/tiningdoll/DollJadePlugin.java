package dev.tiningdoll;

import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

@WailaPlugin(DollMod.MOD_ID)
public final class DollJadePlugin implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registration) {
        dev.tiningdoll.client.DollJadeProvider.register(registration);
    }
}
