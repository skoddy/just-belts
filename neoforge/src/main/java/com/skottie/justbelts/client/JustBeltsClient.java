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
import com.skottie.justbelts.client.filter.StoreBlockState;
import com.skottie.justbelts.client.model.NeoForgeBeltModel;
import com.skottie.justbelts.client.platform.NeoForgeClientPlatform;
import com.skottie.justbelts.client.render.OutlineDrawer;
import com.skottie.justbelts.client.tooltip.TooltipParts.Carrier;
import com.skottie.justbelts.registry.ModMenuTypes;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractBlockOutlineRenderStateEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;

/** NeoForge client entry point. Forwards NeoForge events to {@link ClientHooks}. */
@Mod(value = JustBelts.MODID, dist = Dist.CLIENT)
public class JustBeltsClient {
    public JustBeltsClient(IEventBus modEventBus, ModContainer modContainer) {
        // config screen in the mod list, server values can only be edited in singleplayer
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modEventBus.addListener(JustBeltsClient::registerPayloadHandlers);
        modEventBus.addListener(JustBeltsClient::registerScreens);
        modEventBus.addListener(JustBeltsClient::registerPictureInPicture);
        modEventBus.addListener(JustBeltsClient::registerPipelines);
        modEventBus.addListener(JustBeltsClient::registerStandaloneModels);
        modEventBus.addListener(NeoForgeBeltModel::register);
        modEventBus.addListener(JustBeltsClient::registerKeys);
        modEventBus.addListener(JustBeltsClient::registerTints);
        modEventBus.addListener(JustBeltsClient::onModelsBaked);
        modEventBus.addListener(JustBeltsClient::registerTooltipComponents);
        NeoForge.EVENT_BUS.addListener(JustBeltsClient::onTooltip);
        NeoForge.EVENT_BUS.addListener(JustBeltsClient::onGatherTooltip);
        NeoForge.EVENT_BUS.addListener(JustBeltsClient::onExtractOutline);
        NeoForge.EVENT_BUS.addListener(JustBeltsClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(JustBeltsClient::onChunkLoaded);
        NeoForge.EVENT_BUS.addListener(JustBeltsClient::onExtract);
        NeoForge.EVENT_BUS.addListener(JustBeltsClient::onSubmit);
    }

    private static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenuTypes.CARGO_JUNCTION.get(), CargoJunctionScreen::new);
        event.register(ModMenuTypes.CARGO_PORT.get(), CargoPortScreen::new);
        event.register(ModMenuTypes.CARGO_WAREHOUSE.get(), WarehouseScreen::new);
    }

    private static void registerPayloadHandlers(RegisterClientPayloadHandlersEvent event) {
        ClientPayloads.ALL.forEach(handler -> register(event, handler));
    }

    private static <P extends CustomPacketPayload> void register(RegisterClientPayloadHandlersEvent event, ClientPayloads.Handler<P> handler) {
        event.register(handler.type(), (payload, context) -> handler.handler().accept(payload));
    }

    private static void registerPictureInPicture(RegisterPictureInPictureRenderersEvent event) {
        event.register(StoreBlockState.class, StoreBlockRenderer::new);
    }

    private static void registerPipelines(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(StoreBlockRenderer.SOLID_PIPELINE);
    }

    private static void registerStandaloneModels(ModelEvent.RegisterStandalone event) {
        for (List<Identifier> models : List.of(CargoPortModels.MODELS, JamLamps.MODELS, BeltItems.MODELS, List.of(BeltRenderer.TRAY))) {
            for (Identifier model : models) {
                event.register(NeoForgeClientPlatform.standaloneKey(model), SimpleUnbakedStandaloneModel.simpleModelWrapper(model));
            }
        }
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        event.registerCategory(BeltBendControl.CATEGORY);
        event.register(BeltBendControl.BEND);
    }

    private static void registerTints(RegisterColorHandlersEvent.BlockTintSources event) {
        BeltTint.register(event::register);
    }

    private static void onModelsBaked(ModelEvent.BakingCompleted event) {
        ClientHooks.onModelsBaked();
    }

    private static void registerTooltipComponents(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(Carrier.class, Carrier::part);
    }

    private static void onTooltip(ItemTooltipEvent event) {
        ItemTooltips.addLines(event.getItemStack(), event.getToolTip());
    }

    private static void onGatherTooltip(RenderTooltipEvent.GatherComponents event) {
        ItemTooltips.gather(event.getItemStack(), event.getTooltipElements());
    }

    /** Called for the solid and the translucent pass, only one of them matches the block. */
    private static void onExtractOutline(ExtractBlockOutlineRenderStateEvent event) {
        for (OutlineDrawer drawer : ClientHooks.outlines(event.getLevel(), event.getBlockPos(), event.getBlockState())) {
            event.addCustomRenderer((outline, buffers, pose, translucentPass, levelState) -> {
                if (translucentPass == outline.isTranslucent()) {
                    drawer.draw(outline, buffers, pose, levelState);
                }
                return true;
            });
        }
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        ClientHooks.onClientTick();
    }

    /** In singleplayer the server's chunks come here too, on its own thread. */
    private static void onChunkLoaded(ChunkEvent.Load event) {
        if (event.getLevel().isClientSide()) {
            ClientHooks.onChunkLoaded(event.getChunk().getPos());
        }
    }

    private static void onExtract(ExtractLevelRenderStateEvent event) {
        ClientHooks.onExtract(event.getRenderState(), event.getDeltaTracker());
    }

    private static void onSubmit(SubmitCustomGeometryEvent event) {
        ClientHooks.onSubmit(event.getLevelRenderState(), event.getPoseStack(), event.getSubmitNodeCollector());
    }
}
