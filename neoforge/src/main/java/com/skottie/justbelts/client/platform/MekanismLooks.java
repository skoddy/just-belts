package com.skottie.justbelts.client.platform;

import com.skottie.justbelts.client.render.TankLook;
import com.skottie.justbelts.platform.MekanismChemicals;
import com.skottie.justbelts.platform.TankContent;

import mekanism.api.chemical.Chemical;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Holder;
import net.minecraft.data.AtlasIds;

/** Apart, because Mekanism's classes are missing without the mod. */
final class MekanismLooks {
    private MekanismLooks() {
    }

    static TankLook of(TankContent content) {
        Minecraft minecraft = Minecraft.getInstance();
        Holder<Chemical> chemical = MekanismChemicals.holder(content, minecraft.level.registryAccess()).orElseThrow();
        TextureAtlas atlas = minecraft.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        TextureAtlasSprite sprite = atlas.getSprite(chemical.value().icon());
        return new TankLook(sprite, chemical.value().tint(), MekanismChemicals.gas(chemical), chemical.value().lightLevel());
    }
}
