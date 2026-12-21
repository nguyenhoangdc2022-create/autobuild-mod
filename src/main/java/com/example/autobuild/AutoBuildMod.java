package com.example.autobuild;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.io.IOException;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;

public class AutoBuildMod implements ClientModInitializer {
    private static final Queue<BuildTask> buildQueue = new LinkedList<>();
    private static int tickCooldown = 0;
    private static KeyMapping openMenuKey;

    public record BuildTask(BlockPos pos, String blockId) {}

    @Override
    public void onInitializeClient() {
        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.autobuild.open_menu",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_B,
                KeyMapping.Category.MISC
        ));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("autobuild")
                    .then(ClientCommandManager.literal("menu")
                            .executes(context -> {
                                Minecraft client = context.getSource().getClient();
                                client.execute(() -> client.setScreen(new AutoBuildScreen()));
                                return 1;
                            }))
                    .then(ClientCommandManager.literal("wall")
                            .executes(context -> {
                                queueWall(context.getSource().getClient());
                                context.getSource().sendFeedback(Component.literal("§a[AutoBuild] Đã thêm tường 5x3!"));
                                return 1;
                            }))
                    .then(ClientCommandManager.literal("stop")
                            .executes(context -> {
                                stopBuilding();
                                context.getSource().sendFeedback(Component.literal("§e[AutoBuild] Đã dừng xây."));
                                return 1;
                            }))
            );
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenuKey.consumeClick()) {
                if (client.screen == null) {
                    client.setScreen(new AutoBuildScreen());
                }
            }

            if (client.player == null || client.level == null || buildQueue.isEmpty()) return;

            if (tickCooldown > 0) {
                tickCooldown--;
                return;
            }

            BuildTask task = buildQueue.peek();
            if (task == null) return;

            if (client.player.getEyePosition().distanceTo(Vec3.atCenterOf(task.pos())) <= 4.5) {
                if (client.level.getBlockState(task.pos()).canBeReplaced()) {
                    if (placeBlock(client, task)) {
                        tickCooldown = 2;
                    }
                }
            }
            buildQueue.poll();
        });
    }

    public static void queueWall(Minecraft client) {
        if (client == null || client.player == null) return;
        buildQueue.clear();
        BlockPos startPos = client.player.blockPosition().relative(client.player.getDirection(), 2);
        Direction right = client.player.getDirection().getClockWise();

        for (int y = 0; y < 3; y++) {
            for (int x = -2; x <= 2; x++) {
                buildQueue.add(new BuildTask(startPos.relative(right, x).above(y), null));
            }
        }
    }

    public static void queueFloor(Minecraft client, int width, int length) {
        if (client == null || client.player == null) return;
        buildQueue.clear();
        BlockPos startPos = client.player.blockPosition().below();
        int halfW = width / 2;
        int halfL = length / 2;

        for (int x = -halfW; x <= halfW; x++) {
            for (int z = -halfL; z <= halfL; z++) {
                buildQueue.add(new BuildTask(startPos.offset(x, 0, z), null));
            }
        }
    }

    public static void queueHollowBox(Minecraft client, int width, int height, int length) {
        if (client == null || client.player == null) return;
        buildQueue.clear();
        BlockPos origin = client.player.blockPosition().relative(client.player.getDirection(), 2);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < length; z++) {
                    boolean isEdge = (x == 0 || x == width - 1 || z == 0 || z == length - 1 || y == 0 || y == height - 1);
                    if (isEdge) {
                        buildQueue.add(new BuildTask(origin.offset(x, y, z), null));
                    }
                }
            }
        }
    }

    public static boolean loadLitematic(Minecraft client, String fileName) {
        if (client == null || client.player == null) return false;
        String cleanName = fileName.endsWith(".litematic") ? fileName : fileName + ".litematic";
        File file = new File(client.gameDirectory, "schematics/" + cleanName);
        if (!file.exists()) return false;

        try {
            List<LitematicReader.SchematicBlock> blocks = LitematicReader.read(file);
            BlockPos origin = client.player.blockPosition().relative(client.player.getDirection(), 2);
            buildQueue.clear();
            for (LitematicReader.SchematicBlock sb : blocks) {
                buildQueue.add(new BuildTask(origin.offset(sb.relativePos()), sb.blockId()));
            }
            return !blocks.isEmpty();
        } catch (IOException e) {
            return false;
        }
    }

    public static void stopBuilding() {
        buildQueue.clear();
    }

    private static boolean placeBlock(Minecraft client, BuildTask task) {
        if (client.player == null || client.level == null || client.gameMode == null) return false;

        if (task.blockId() != null) {
            if (!selectHotbarBlock(client, task.blockId())) return false;
        } else {
            if (!(client.player.getMainHandItem().getItem() instanceof BlockItem)) return false;
        }

        BlockPos targetPos = task.pos();
        for (Direction dir : Direction.values()) {
            BlockPos neighborPos = targetPos.relative(dir);
            BlockState neighborState = client.level.getBlockState(neighborPos);

            if (!neighborState.isAir() && !neighborState.canBeReplaced()) {
                Direction hitSide = dir.getOpposite();
                Vec3 hitVec = Vec3.atCenterOf(neighborPos).add(
                        hitSide.getStepX() * 0.5,
                        hitSide.getStepY() * 0.5,
                        hitSide.getStepZ() * 0.5
                );

                BlockHitResult hitResult = new BlockHitResult(hitVec, hitSide, neighborPos, false);
                client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hitResult);
                client.player.swing(InteractionHand.MAIN_HAND);
                return true;
            }
        }
        return false;
    }

    private static boolean selectHotbarBlock(Minecraft client, String blockId) {
        if (client.player == null) return false;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = client.player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem) {
                String currentId = BuiltInRegistries.BLOCK.getKey(blockItem.getBlock()).toString();
                if (currentId.equals(blockId)) {
                    client.player.getInventory().setSelectedSlot(i);
                    return true;
                }
            }
        }
        return false;
    }
}
