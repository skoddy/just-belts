package com.skottie.justbelts.compat.jade;

import com.skottie.justbelts.client.compat.jade.JadeLines;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.MergerBlock;
import com.skottie.justbelts.conveyor.SplitterBlock;

import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/**
 * Jade plugin, found by annotation and only loaded with Jade installed. Client providers are in {@code
 * client.compat.jade}.
 */
@WailaPlugin
public class JustBeltsJadePlugin implements IWailaPlugin {
    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(JadeData.JunctionProvider.INSTANCE, SplitterBlock.class);
        registration.registerBlockDataProvider(JadeData.JunctionProvider.INSTANCE, MergerBlock.class);
        registration.registerBlockDataProvider(JadeData.BeltProvider.INSTANCE, BeltBlock.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        JadeLines.register(registration);
    }
}
