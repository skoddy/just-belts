package com.skottie.justbelts.client;

import java.util.List;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.conveyor.BeltBendControl;
import com.skottie.justbelts.client.conveyor.BeltTint;
import com.skottie.justbelts.client.conveyor.BeltItems;
import com.skottie.justbelts.client.conveyor.BeltRenderer;
import com.skottie.justbelts.client.conveyor.JamLamps;
import com.skottie.justbelts.client.filter.CargoPortModels;
import com.skottie.justbelts.client.filter.CargoJunctionScreen;
import com.skottie.justbelts.client.filter.CargoPortScreen;
import com.skottie.justbelts.client.warehouse.WarehouseScreen;
import com.skottie.justbelts.client.filter.StoreBlockRenderer;
import com.skottie.justbelts.client.model.FabricBeltModel;
import com.skottie.justbelts.client.model.NeoForgeModels;
import com.skottie.justbelts.client.model.VanillaQuads;
import com.skottie.justbelts.client.platform.FabricClientPlatform;
import com.skottie.justbelts.client.render.OutlineDrawer;
import com.skottie.justbelts.registry.ModMenuTypes;

import fuzs.forgeconfigapiport.fabric.api.v5.client.ConfigScreenFactoryRegistry;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.SimpleUnbakedExtraModel;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.ResourceReloaderKeys;
import net.fabricmc.fabric.api.resource.v1.reloader.SimpleReloadListener;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

/** Fabric client entry point. Forwards Fabric events to {@link ClientHooks}. */
public final class JustBeltsFabricClient implements ClientModInitializer {
    private static final RenderStateDataKey<List<OutlineDrawer>> OUTLINES = RenderStateDataKey.create(() -> JustBelts.MODID + ":outlines");
    private static final Identifier MODELS_BAKED = JustBelts.id("models_baked");

    @Override
    public void onInitializeClient() {
        // config screen for Mod Menu, server values can only be edited in singleplayer
        ConfigScreenFactoryRegistry.INSTANCE.register(JustBelts.MODID, ConfigurationScreen::new);
        MenuScreens.register(ModMenuTypes.CARGO_JUNCTION.get(), CargoJunctionScreen::new);
        MenuScreens.register(ModMenuTypes.CARGO_PORT.get(), CargoPortScreen::new);
        MenuScreens.register(ModMenuTypes.CARGO_WAREHOUSE.get(), WarehouseScreen::new);
        ClientPayloads.ALL.forEach(JustBeltsFabricClient::receive);
        PictureInPictureRendererRegistry.register(context -> new StoreBlockRenderer());
        RenderPipelines.register(StoreBlockRenderer.SOLID_PIPELINE);
        NeoForgeModels.register();
        FabricBeltModel.register();
        // standalone models for the store view, the jam lamps and the lift's trays
        ModelLoadingPlugin.register(plugin -> {
            for (List<Identifier> models : List.of(CargoPortModels.MODELS, JamLamps.MODELS, BeltItems.MODELS, List.of(BeltRenderer.TRAY))) {
                for (Identifier model : models) {
                    plugin.addModel(FabricClientPlatform.standaloneKey(model), new SimpleUnbakedExtraModel<>(model, (resolved, baker) ->
                            VanillaQuads.of(SimpleModelWrapper.bake(baker, model, BlockModelRotation.IDENTITY), baker)));
                }
            }
        });
        // registered with the game so the controls screen sorts it correctly
        KeyMapping.Category.register(BeltBendControl.CATEGORY.id());
        KeyMappingHelper.registerKeyMapping(BeltBendControl.BEND);
        BeltTint.register(BlockColorRegistry::register);
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> ItemTooltips.addLines(stack, lines));
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> ClientHooks.onClientTick());
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> ClientHooks.onChunkLoaded(chunk.getPos()));
        LevelExtractionEvents.END_EXTRACTION.register(context -> ClientHooks.onExtract(context.levelState(), context.deltaTracker()));
        LevelRenderEvents.COLLECT_SUBMITS.register(
                context -> ClientHooks.onSubmit(context.levelState(), context.poseStack(), context.submitNodeCollector()));
        LevelExtractionEvents.AFTER_BLOCK_OUTLINE_EXTRACTION.register(JustBeltsFabricClient::extractOutlines);
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register(JustBeltsFabricClient::drawOutlines);
        ResourceLoader resources = ResourceLoader.get(PackType.CLIENT_RESOURCES);
        resources.registerReloadListener(MODELS_BAKED, new ModelsBaked());
        resources.addListenerOrdering(ResourceReloaderKeys.Client.MODELS, MODELS_BAKED);
    }

    /** Handlers run on the render thread. */
    private static <P extends CustomPacketPayload> void receive(ClientPayloads.Handler<P> handler) {
        ClientPlayNetworking.registerGlobalReceiver(handler.type(), (payload, context) -> handler.handler().accept(payload));
    }

    /** Stores our outlines for {@link #drawOutlines}. */
    private static void extractOutlines(LevelExtractionContext context, HitResult hit) {
        BlockOutlineRenderState outline = context.levelState().blockOutlineRenderState;
        if (outline == null) {
            return;
        }
        List<OutlineDrawer> drawers = ClientHooks.outlines(context.level(), outline.pos(), context.level().getBlockState(outline.pos()));
        if (!drawers.isEmpty()) {
            outline.setData(OUTLINES, drawers);
        }
    }

    /** Draws our outlines instead of the vanilla one. Called once per frame. */
    private static boolean drawOutlines(LevelRenderContext context, BlockOutlineRenderState outline) {
        List<OutlineDrawer> drawers = outline.getData(OUTLINES);
        if (drawers == null) {
            return true;
        }
        for (OutlineDrawer drawer : drawers) {
            drawer.draw(outline, context.submitNodeCollector(), context.poseStack(), context.levelState());
        }
        return false;
    }

    /** Calls {@link ClientHooks#onModelsBaked} after the model manager was updated. */
    private static final class ModelsBaked extends SimpleReloadListener<Void> {
        @Override
        protected Void prepare(SharedState state) {
            return null;
        }

        @Override
        protected void apply(Void prepared, SharedState state) {
            ClientHooks.onModelsBaked();
        }
    }
}
