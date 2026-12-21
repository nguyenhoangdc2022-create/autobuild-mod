package com.example.autobuild;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public class AutoPilot {
    // Lưu danh sách kính tạm đã bắc để xây xong thì phá đi
    private static final List<BlockPos> tempBlocks = new ArrayList<>();
    private static boolean cleanupMode = false;

    public static void stop(Minecraft client) {
        if (client != null && client.options != null) {
            client.options.keyUp.setDown(false);
            client.options.keyJump.setDown(false);
            client.options.keyShift.setDown(false);
        }
    }

    public static void reset() {
        tempBlocks.clear();
        cleanupMode = false;
    }

    public static boolean hasTempBlocks() {
        return !tempBlocks.isEmpty();
    }

    public static void startCleanup() {
        cleanupMode = true;
    }

    public static boolean isCleanupMode() {
        return cleanupMode;
    }

    /**
     * Tự di chuyển tới vị trí targetPos. Nếu hụt chân hoặc cao hơn -> tự bắc kính tạm.
     */
    public static void moveToward(Minecraft client, BlockPos targetPos) {
        if (client.player == null || client.level == null || client.gameMode == null) return;

        Vec3 playerPos = client.player.position();
        Vec3 targetVec = Vec3.atCenterOf(targetPos);
        double dx = targetVec.x - playerPos.x;
        double dy = targetVec.y - playerPos.y;
        double dz = targetVec.z - playerPos.z;
        double horizDist = Math.sqrt(dx * dx + dz * dz);

        // Xoay mặt về phía mục tiêu
        float yaw = (float) (Math.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        client.player.setYRot(yaw);

        if (horizDist > 2.8) {
            client.options.keyUp.setDown(true);

            // Kiểm tra phía trước có bị vướng block không -> tự nhảy
            BlockPos frontPos = client.player.blockPosition().relative(client.player.getDirection());
            if (!client.level.getBlockState(frontPos).canBeReplaced()) {
                client.options.keyJump.setDown(true);
            } else {
                client.options.keyJump.setDown(false);
            }

            // Nếu bước tiếp theo bị hụt chân (không khí) -> tự đặt kính tạm làm cầu
            BlockPos belowFront = frontPos.below();
            if (client.level.getBlockState(belowFront).canBeReplaced()) {
                placeTempBlock(client, belowFront);
            }
        } else {
            client.options.keyUp.setDown(false);
            client.options.keyJump.setDown(false);
        }

        // Nếu mục tiêu cao hơn người > 2.5 block -> nhảy lên đặt kính dưới chân (tower up)
        if (dy > 2.5 && client.player.onGround()) {
            BlockPos feetPos = client.player.blockPosition();
            client.options.keyJump.setDown(true);
            if (placeTempBlock(client, feetPos)) {
                client.player.setDeltaMovement(client.player.getDeltaMovement().x, 0.42, client.player.getDeltaMovement().z);
            }
        }
    }

    /**
     * Phá dần các khối kính tạm đã bắc khi xây xong (ưu tiên phá từ trên xuống dưới).
     * Trả về true nếu đang dọn dẹp, false khi đã dọn sạch.
     */
    public static boolean tickCleanup(Minecraft client) {
        if (!cleanupMode || client.player == null || client.level == null || client.gameMode == null) {
            return false;
        }

        if (tempBlocks.isEmpty()) {
            cleanupMode = false;
            stop(client);
            return false;
        }

        // Sắp xếp phá block cao nhất trước để không bị hụt chân
        tempBlocks.sort((a, b) -> Integer.compare(b.getY(), a.getY()));
        BlockPos pos = tempBlocks.get(0);

        if (client.level.getBlockState(pos).isAir()) {
            tempBlocks.remove(0);
            return true;
        }

        double dist = client.player.getEyePosition().distanceTo(Vec3.atCenterOf(pos));
        if (dist > 4.5) {
            moveToward(client, pos);
            return true;
        }

        stop(client);
        client.gameMode.continueDestroyBlock(pos, Direction.UP);
        client.player.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    private static boolean placeTempBlock(Minecraft client, BlockPos pos) {
        if (client.player == null || client.level == null || client.gameMode == null) return false;
        if (!client.level.getBlockState(pos).canBeReplaced()) return false;

        // Chỉ chọn kính (glass) trên thanh hotbar
        int slot = findScaffoldSlot(client);
        if (slot == -1) return false;
        client.player.getInventory().setSelectedSlot(slot);

        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.relative(dir);
            BlockState state = client.level.getBlockState(neighbor);
            if (!state.isAir() && !state.canBeReplaced()) {
                Direction hitSide = dir.getOpposite();
                Vec3 hitVec = Vec3.atCenterOf(neighbor).add(
                        hitSide.getStepX() * 0.5,
                        hitSide.getStepY() * 0.5,
                        hitSide.getStepZ() * 0.5
                );
                BlockHitResult hit = new BlockHitResult(hitVec, hitSide, neighbor, false);
                client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hit);
                client.player.swing(InteractionHand.MAIN_HAND);
                tempBlocks.add(pos.immutable());
                return true;
            }
        }
        return false;
    }

    private static int findScaffoldSlot(Minecraft client) {
        if (client.player == null) return -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = client.player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem) {
                String id = BuiltInRegistries.BLOCK.getKey(blockItem.getBlock()).getPath();
                if (id.contains("glass") && !id.contains("pane")) {
                    return i;
                }
            }
        }
        return -1;
    }
}
