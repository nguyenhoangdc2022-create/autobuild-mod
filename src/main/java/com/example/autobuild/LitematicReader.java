package com.example.autobuild;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class LitematicReader {
    public record SchematicBlock(BlockPos relativePos, String blockId) {}

    public static List<SchematicBlock> read(File file) throws IOException {
        List<SchematicBlock> blocks = new ArrayList<>();

        CompoundTag root;
        try (FileInputStream fis = new FileInputStream(file)) {
            root = NbtIo.readCompressed(fis, NbtAccounter.unlimitedHeap());
        }

        CompoundTag regions = root.getCompoundOrEmpty("Regions");
        if (regions.isEmpty()) return blocks;

        String firstRegionName = regions.keySet().iterator().next();
        CompoundTag region = regions.getCompoundOrEmpty(firstRegionName);

        CompoundTag size = region.getCompoundOrEmpty("Size");
        int sizeX = Math.abs(size.getIntOr("x", 0));
        int sizeY = Math.abs(size.getIntOr("y", 0));
        int sizeZ = Math.abs(size.getIntOr("z", 0));

        ListTag palette = region.getListOrEmpty("BlockStatePalette");
        long[] blockStates = region.getLongArray("BlockStates").orElse(new long[0]);

        int bitsPerEntry = Math.max(2, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
        long mask = (1L << bitsPerEntry) - 1L;

        int index = 0;
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    int paletteIndex = getPackedValue(blockStates, index, bitsPerEntry, mask);
                    if (paletteIndex >= 0 && paletteIndex < palette.size()) {
                        String blockName = palette.getCompoundOrEmpty(paletteIndex).getStringOr("Name", "minecraft:air");
                        if (!blockName.equals("minecraft:air")) {
                            blocks.add(new SchematicBlock(new BlockPos(x, y, z), blockName));
                        }
                    }
                    index++;
                }
            }
        }
        return blocks;
    }

    private static int getPackedValue(long[] data, int index, int bitsPerEntry, long mask) {
        long startOffset = (long) index * bitsPerEntry;
        int startArrIndex = (int) (startOffset >>> 6);
        int endArrIndex = (int) (((long) (index + 1) * bitsPerEntry - 1) >>> 6);
        int startBitOffset = (int) (startOffset & 63);

        if (startArrIndex >= data.length) return 0;

        if (startArrIndex == endArrIndex) {
            return (int) ((data[startArrIndex] >>> startBitOffset) & mask);
        } else {
            int endBitOffset = 64 - startBitOffset;
            return (int) (((data[startArrIndex] >>> startBitOffset) | (data[endArrIndex] << endBitOffset)) & mask);
        }
    }
}
