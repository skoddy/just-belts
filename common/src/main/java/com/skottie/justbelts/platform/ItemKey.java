package com.skottie.justbelts.platform;

import java.util.Objects;
import java.util.Optional;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import com.skottie.justbelts.registry.ModDataComponents;
import com.skottie.justbelts.registry.ModItems;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

/**
 * Item type with components, but without a count. Loader independent equivalent of NeoForge's resource and Fabric's
 * variant. Equal keys can be stacked.
 * <p>The content of a tank is an item as well ({@link TankPackageItem}), so packages, saves and packets need no second
 * kind of key.
 * <p>Components at their default value are removed from the patch, so equality works regardless of how the key was
 * created.
 */
public final class ItemKey {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final ItemKey EMPTY = new ItemKey(Items.AIR, DataComponentPatch.EMPTY);

    private static final Codec<ItemKey> PRESENT_CODEC = Codec.lazyInitialized(() -> RecordCodecBuilder.create(instance -> instance.group(
            Item.CODEC.fieldOf("id").forGetter(key -> BuiltInRegistries.ITEM.wrapAsHolder(key.item)),
            DataComponentPatch.CODEC.optionalFieldOf("components", DataComponentPatch.EMPTY).forGetter(ItemKey::patch)
    ).apply(instance, ItemKey::decoded)));

    /**
     * The empty key is stored as {@code {}}. Compatible with NeoForge's {@code ItemResource.OPTIONAL_CODEC}, which
     * older saves use. Items with invalid components are read as empty, also like NeoForge.
     */
    public static final Codec<ItemKey> CODEC = ExtraCodecs.optionalEmptyMap(PRESENT_CODEC).xmap(
            optional -> optional.orElse(EMPTY),
            key -> key.isEmpty() ? Optional.empty() : Optional.of(key));

    private final Item item;
    private final DataComponentPatch patch;

    private ItemKey(Item item, DataComponentPatch patch) {
        this.item = item;
        this.patch = patch;
    }

    public static ItemKey of(ItemLike item) {
        Item value = item.asItem();
        return value == Items.AIR ? EMPTY : new ItemKey(value, DataComponentPatch.EMPTY);
    }

    /** Drops components that match the item's defaults. */
    public static ItemKey of(ItemLike item, DataComponentPatch patch) {
        if (item.asItem() == Items.AIR || patch.isEmpty()) {
            return of(item);
        }
        ItemStack stack = new ItemStack(item);
        stack.applyComponents(patch);
        return of(stack);
    }

    public static ItemKey of(ItemStack stack) {
        DataComponentPatch patch = stack.getComponentsPatch();
        if (stack.isEmpty() || patch.isEmpty()) {
            return of(stack.getItem());
        }
        return new ItemKey(stack.getItem(), patch);
    }

    public static ItemKey of(TankContent content) {
        return new ItemKey(ModItems.TANK_PACKAGE.get(), DataComponentPatch.builder().set(ModDataComponents.TANK_CONTENT.get(), content).build());
    }

    /** Returns the empty key if the components are not valid for the item, e.g. a stackable sword. */
    private static ItemKey decoded(Holder<Item> item, DataComponentPatch patch) {
        if (item.value() == Items.AIR || patch.isEmpty()) {
            return of(item.value());
        }
        ItemStack stack = new ItemStack(item, 1, patch);
        Optional<String> error = ItemStack.validateStrict(stack).error().map(failure -> failure.message());
        if (error.isPresent()) {
            LOGGER.warn("Can't read item '{}' with components {}, it loads as empty: {}", item.getRegisteredName(), patch, error.get());
            return EMPTY;
        }
        return of(stack);
    }

    public Item item() {
        return item;
    }

    public DataComponentPatch patch() {
        return patch;
    }

    public boolean isEmpty() {
        return item == Items.AIR;
    }

    /** Null for items. */
    public @Nullable TankContent tank() {
        return patch.isEmpty() ? null : patch.get(DataComponentMap.EMPTY, ModDataComponents.TANK_CONTENT.get());
    }

    /** Without the components that filters ignore. */
    public ItemKey kind() {
        TankContent content = tank();
        return content != null ? of(content.kind()) : patch.isEmpty() ? this : of(item);
    }

    /** Whether {@link #kind} is the same. */
    public boolean sameKind(ItemKey other) {
        if (item != other.item) {
            return false;
        }
        TankContent own = tank();
        TankContent its = other.tank();
        return own == null || its == null ? own == its : own.sameKind(its);
    }

    /** Empty if the key is empty or {@code count} is below 1. */
    public ItemStack toStack(int count) {
        if (isEmpty() || count <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(item, count);
        stack.applyComponents(patch);
        return stack;
    }

    /** Can depend on the components. */
    public int maxStackSize() {
        return toStack(1).getMaxStackSize();
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return this == other || other instanceof ItemKey key && item == key.item && patch.equals(key.patch);
    }

    @Override
    public int hashCode() {
        return Objects.hash(item, patch);
    }

    @Override
    public String toString() {
        return isEmpty() ? "empty" : BuiltInRegistries.ITEM.getKey(item) + (patch.isEmpty() ? "" : " " + patch);
    }
}
