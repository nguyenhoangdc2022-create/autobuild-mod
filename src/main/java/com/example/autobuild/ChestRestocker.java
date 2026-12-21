package com.example.autobuild;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public class ChestRestocker {
    private static final int SEARCH_RADIUS = 5;
    private static final Set<BlockPos> checkedChests = new HashSet<>();
    private static int totalNearbyChests = 0;
    private static String targetBlockId = null;
    private static boolean active = false;
    private static int waitTicks = 0;

    public static boolean isActive() {
        return active;
    }

    public static int getCheckedCount() {
        return checkedChests.size();
    }

    public static int getTotalNearbyChests() {
        return totalNearbyChests;
    }

    public static void startRestock(Minecraft client, String blockId) {
        if (client.player == null || client.level == null) return;
        targetBlockId = blockId;
        active = true;
        waitTicks = 0;
        checkedChests.clear();
        totalNearbyChests = findNearbyChests(client).size();
    }

    public static void stop() {
        active = false;
        targetBlockId = null;
    }

    /**
     * Trả về true nếu đang trong quá trình quét/lấy đồ (để AutoBuildMod tạm chờ).
     */
    public static boolean tick(Minecraft client) {
        if (!active || client.player == null || client.level == null || client.gameMode == null) {
            return false;
        }

        if (waitTicks > 0) {
            waitTicks--;
            return true;
        }

        // Nếu đang mở màn hình rương -> lấy đồ ra rồi đóng rương
        if (client.screen instanceof ContainerScreen && client.player.containerMenu instanceof ChestMenu menu) {
            int chestSlots = menu.getRowCount() * 9;
            boolean tookAny = false;

            for (int i = 0; i < chestSlots; i++) {
                Slot slot = menu.slots.get(i);
                ItemStack stack = slot.getItem();
                if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem) {
                    String id = BuiltInRegistries.BLOCK.getKey(blockItem.getBlock()).toString();
                    if (id.equals(targetBlockId)) {
                        client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, client.player);
                        tookAny = true;
                    }
                }
            }

            client.player.closeContainer();
            waitTicks = 5;

            if (tookAny) {
                stop();
                return false; // Đã lấy được đồ, quay lại xây tiếp
            }
            return true;
        }

        // Tìm rương gần đó chưa kiểm tra
        List<BlockPos> chests = findNearbyChests(client);
        totalNearbyChests = chests.size();

        for (BlockPos chestPos : chests) {
            if (checkedChests.contains(chestPos)) continue;
            checkedChests.add(chestPos);

            double dist = client.player.getEyePosition().distanceTo(Vec3.atCenterOf(chestPos));
            if (dist <= 4.5) {
                Vec3 hitVec = Vec3.atCenterOf(chestPos);
                BlockHitResult hit = new BlockHitResult(hitVec, Direction.UP, chestPos, false);
                client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hit);
                waitTicks = 8; // Chờ rương mở
                return true;
            }
        }

        // Đã kiểm hết rương gần đó mà không có đồ -> dừng để báo thiếu
        stop();
        return false;
    }

    private static List<BlockPos> findNearbyChests(Minecraft client) {
        List<BlockPos> result = new ArrayList<>();
        BlockPos center = client.player.blockPosition();

        for (int x = -SEARCH_RADIUS; x <= SEARCH_RADIUS; x++) {
            for (int y = -3; y <= 3; y++) {
                for (int z = -SEARCH_RADIUS; z <= SEARCH_RADIUS; z++) {
                    BlockPos pos = center.offset(x, y, z);
                    if (client.level.getBlockState(pos).getBlock() instanceof ChestBlock) {
                        BlockEntity be = client.level.getBlockEntity(pos);
                        if (be instanceof ChestBlockEntity) {
                            result.add(pos);
                        }
                    }
                }
            }
        }
        return result;
    }
}
