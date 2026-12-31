package com.skottie.justbelts.client.compat.jade;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.common.ColorLanguage;
import com.skottie.justbelts.compat.jade.JadeData;
import com.skottie.justbelts.compat.jade.JadeTexts;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.client.filter.ItemCounts;
import com.skottie.justbelts.filter.FilterKeys;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.TankContent;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.justbelts.warehouse.CargoWarehouseBlock;
import com.skottie.linecore.Stock;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.JadeIds;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.theme.IThemeHelper;
import snownee.jade.api.ui.Element;
import snownee.jade.api.ui.JadeUI;

/** Jade lines for our blocks. Server-only values come from {@link JadeData}. */
public final class JadeLines {
    private JadeLines() {
    }

    public static void register(IWailaClientRegistration registration) {
        registration.registerBlockComponent(Port.INSTANCE, CargoPortBlock.class);
        registration.registerBlockComponent(Junction.INSTANCE, CargoJunctionBlock.class);
        registration.registerBlockComponent(Belt.INSTANCE, BeltBlock.class);
        registration.registerBlockComponent(Warehouse.INSTANCE, CargoWarehouseBlock.class);
        registration.registerBlockComponent(PortOnBelt.INSTANCE, BeltBlock.class);
        registration.registerBlockIcon(PortOnBelt.INSTANCE, BeltBlock.class);
    }

    private static Component value(Component value) {
        return value.copy().withColor(ColorLanguage.TEXT_HIGHLIGHT & 0xFFFFFF);
    }

    private static void line(ITooltip tooltip, String key, Object... args) {
        tooltip.add(Component.translatable(key, args).withStyle(ChatFormatting.GRAY));
    }

    private static Component itemName(ItemStack stack) {
        return value(stack.getHoverName());
    }

    enum Port implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            // a port with a belt is a belt block and handled by PortOnBelt
            line(tooltip, JadeTexts.ROLE_NEUTRAL);
        }

        @Override
        public Identifier getUid() {
            return JadeData.PORT;
        }
    }

    /** Shows the port's name, role and icon when looking at the port part of a belt block, or those of a sensor. */
    enum PortOnBelt implements IBlockComponentProvider {
        INSTANCE;

        private static boolean onPort(BlockAccessor accessor) {
            return accessor.getHitResult() instanceof BlockHitResult hit
                    && BeltBlock.hitsPort(accessor.getBlockState(), accessor.getPosition(), hit);
        }

        private static boolean onSensor(BlockAccessor accessor) {
            return accessor.getHitResult() instanceof BlockHitResult hit
                    && BeltBlock.hitsSensor(accessor.getBlockState(), accessor.getPosition(), hit);
        }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (onSensor(accessor)) {
                tooltip.replace(JadeIds.CORE_OBJECT_NAME, IThemeHelper.get().title(ModItems.CARGO_SENSOR.get().getDefaultInstance().getHoverName()));
            }
            if (onPort(accessor)) {
                // runs after Jade's name line and replaces it, same style as ObjectNameProvider.addName
                String title = accessor.getBlockState().getValue(BeltBlock.UNLINKED) ? JadeTexts.PORT_UNLINKED
                        : BeltBlock.feedsStore(accessor.getBlockState()) ? JadeTexts.PORT_IN : JadeTexts.PORT_OUT;
                tooltip.replace(JadeIds.CORE_OBJECT_NAME, IThemeHelper.get().title(Component.translatable(title, ModBlocks.CARGO_PORT.get().getName())));
            }
        }

        @Override
        public @Nullable Element getIcon(BlockAccessor accessor, IPluginConfig config, Element currentIcon) {
            return onPort(accessor) ? JadeUI.item(new ItemStack(ModItems.CARGO_PORT.get()))
                    : onSensor(accessor) ? JadeUI.item(new ItemStack(ModItems.CARGO_SENSOR.get())) : null;
        }

        @Override
        public Identifier getUid() {
            return JadeData.PORT_ON_BELT;
        }
    }

    enum Junction implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            JadeData.JunctionProvider.INSTANCE.decodeFromData(accessor).ifPresent(data -> {
                tooltip.replace(JadeIds.CORE_OBJECT_NAME, IThemeHelper.get().title(CargoJunctionBlock.title(accessor.getBlockState(), data.filtered())));
                if (data.buffered() > 0) {
                    line(tooltip, JadeTexts.HOLDING, value(Component.literal(Integer.toString(data.buffered()))));
                }
            });
        }

        @Override
        public Identifier getUid() {
            return JadeData.JUNCTION;
        }
    }

    enum Belt implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            JadeData.BeltProvider.INSTANCE.decodeFromData(accessor).ifPresent(data -> {
                for (ItemStack stack : data.cargo()) {
                    if (ItemKey.of(stack).tank() != null) {
                        line(tooltip, JadeTexts.AMOUNT, TankContent.amount(stack.getCount()), itemName(stack));
                        continue;
                    }
                    tooltip.add(stack.getCount() > 1 ? Component.translatable(JadeTexts.COUNT, stack.getCount(), itemName(stack)).withStyle(ChatFormatting.GRAY)
                            : itemName(stack));
                }
                if (data.signal() > 0 && PortOnBelt.onSensor(accessor)) {
                    line(tooltip, JadeTexts.COMPARATOR, value(Component.literal(Integer.toString(data.signal()))));
                }
            });
            if (PortOnBelt.onSensor(accessor) && accessor.getBlockState().getValue(BeltBlock.UNLINKED)) {
                line(tooltip, JadeTexts.LOCKED);
            }
        }

        @Override
        public Identifier getUid() {
            return JadeData.BELT;
        }
    }

    enum Warehouse implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            JadeData.WarehouseProvider.INSTANCE.decodeFromData(accessor).ifPresent(data -> {
                line(tooltip, FilterKeys.key("warehouse.used"), value(Component.literal(ItemCounts.exact(data.used()))), ItemCounts.exact(Stock.STACKS));
                data.most().forEach(goods -> line(tooltip, JadeTexts.COUNT, ItemCounts.exact(goods.count()), itemName(goods.item())));
                if (data.more() > 0) {
                    line(tooltip, "item.container.more_items", data.more());
                }
            });
        }

        @Override
        public Identifier getUid() {
            return JadeData.WAREHOUSE;
        }
    }
}
