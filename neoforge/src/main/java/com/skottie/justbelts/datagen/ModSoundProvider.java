package com.skottie.justbelts.datagen;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.CargoShredderBlock;

import net.minecraft.data.PackOutput;
import net.neoforged.neoforge.common.data.SoundDefinitionsProvider;

final class ModSoundProvider extends SoundDefinitionsProvider {
    ModSoundProvider(PackOutput output) {
        super(output, JustBelts.MODID);
    }

    @Override
    public void registerSounds() {
        // the rolling minecart, slower and much quieter
        add(CargoShredderBlock.TURNING, definition().subtitle(CargoShredderBlock.TURNING_SUBTITLE)
                .with(sound("minecraft:minecart/base").volume(0.12).pitch(0.6).attenuationDistance(CargoShredderBlock.TURNING_RANGE)));
    }
}
