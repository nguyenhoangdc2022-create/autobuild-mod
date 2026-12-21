package com.example.autobuild;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.util.math.BlockPos;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class LitematicReader {
    public record SchematicBlock(BlockPos relativePos, String blockId) {}

    public static List<SchematicBlock> read(File file) throws IOException {
        List<SchematicBlock> blocks = new ArrayList<>();

        NbtCompound root;
        try (FileInputStream fis = new FileInputStream(file)) {
            root = NbtIo.readCompressed(fis, NbtSizeTracker.ofUnlimitedBytes());
        }

        NbtCompound regions = root.getCompound("Regions");
        if (regions.isEmpty()) return blocks;

        String firstRegionName = regions.getKeys().iterator().next();
        NbtCompound region = regions.getCompound(firstRegionName);

        NbtCompound size = region.getCompound("Size");
        int sizeX = Math.abs(size.getInt("x"));
        int sizeY = Math.abs(size.getInt("y"));
        int sizeZ = Math.abs(size.getInt("z"));

        NbtList palette = region.getList("BlockStatePalette", 10);
        long[] blockStates = region.getLongArray("BlockStates");

        int bitsPerEntry = Math.max(2, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
        long mask = (1L << bitsPerEntry) - 1L;

        int index = 0;
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    int paletteIndex = getPackedValue(blockStates, index, bitsPerEntry, mask);
                    if (paletteIndex >= 0 && paletteIndex < palette.size()) {
                        String blockName = palette.getCompound(paletteIndex).getString("Name");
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
