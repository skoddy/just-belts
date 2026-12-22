package com.skottie.justbelts.datagen;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.CompletableFuture;

import com.google.common.hash.Hashing;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.dev.gametest.ModGameTests;

import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;

/** Writes the empty structures used by the GameTests ({@code justbelts:empty_<size>}). */
public class TestStructureProvider implements DataProvider {
    /** Edge lengths. */
    private static final int[] SIZES = {9, 13, 21};

    private final PackOutput.PathProvider structures;

    public TestStructureProvider(PackOutput output) {
        this.structures = output.createPathProvider(PackOutput.Target.DATA_PACK, "structure");
    }

    @Override
    public CompletableFuture<?> run(CachedOutput cache) {
        return CompletableFuture.runAsync(() -> {
            for (int size : SIZES) {
                write(cache, size);
            }
        });
    }

    @SuppressWarnings("deprecation") // same hash as DataProvider#saveStable
    private void write(CachedOutput cache, int size) {
        CompoundTag tag = new CompoundTag();
        ListTag sizeTag = new ListTag();
        sizeTag.add(IntTag.valueOf(size));
        sizeTag.add(IntTag.valueOf(size));
        sizeTag.add(IntTag.valueOf(size));
        tag.put("size", sizeTag);
        CompoundTag air = new CompoundTag();
        air.putString("Name", "minecraft:air");
        ListTag palette = new ListTag();
        palette.add(air);
        tag.put("palette", palette);
        tag.put("blocks", new ListTag());
        tag.put("entities", new ListTag());
        NbtUtils.addCurrentDataVersion(tag);

        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            NbtIo.writeCompressed(tag, bytes);
            byte[] payload = bytes.toByteArray();
            cache.writeIfNeeded(structures.file(JustBelts.id(ModGameTests.emptyName(size)), "nbt"), payload, Hashing.sha1().hashBytes(payload));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String getName() {
        return "Test structures - " + JustBelts.MODID;
    }
}
