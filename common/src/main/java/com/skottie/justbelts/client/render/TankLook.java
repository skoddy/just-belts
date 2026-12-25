package com.skottie.justbelts.client.render;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.platform.TankContent;
import com.skottie.justbelts.registry.ModDataComponents;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

/**
 * How the content of a tank is drawn.
 * @param sprite on the block atlas
 * @param color  ARGB
 * @param gas    fills its container whatever the amount
 * @param light  0 to 15, given off by itself
 */
public record TankLook(TextureAtlasSprite sprite, int color, boolean gas, int light) {
    private static final TagKey<Fluid> GASEOUS = TagKey.create(Registries.FLUID, Identifier.fromNamespaceAndPath("c", "gaseous"));

    /** Null for items. */
    public static @Nullable TankLook of(ItemStack stack) {
        TankContent content = stack.get(ModDataComponents.TANK_CONTENT.get());
        return content == null ? null : ClientPlatform.INSTANCE.tankLook(content);
    }

    public static TankLook ofFluid(TankContent content, int color, int light) {
        FluidState fluid = content.fluid().defaultFluidState();
        TextureAtlasSprite sprite = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(fluid).stillMaterial().sprite();
        return new TankLook(sprite, color, fluid.is(GASEOUS), light);
    }

    /** Draws an item, or the texture of what is in a tank. */
    public static void icon(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y) {
        TankLook look = of(stack);
        if (look == null) {
            graphics.item(stack, x, y);
        } else {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, look.sprite, x, y, 16, 16, look.color);
        }
    }
}
