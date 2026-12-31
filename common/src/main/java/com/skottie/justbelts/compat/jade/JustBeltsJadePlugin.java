package com.skottie.justbelts.compat.jade;

import com.skottie.justbelts.client.compat.jade.JadeLines;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.warehouse.CargoWarehouseBlock;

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
        registration.registerBlockDataProvider(JadeData.JunctionProvider.INSTANCE, CargoJunctionBlock.class);
        registration.registerBlockDataProvider(JadeData.BeltProvider.INSTANCE, BeltBlock.class);
        registration.registerBlockDataProvider(JadeData.WarehouseProvider.INSTANCE, CargoWarehouseBlock.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        JadeLines.register(registration);
    }
}
