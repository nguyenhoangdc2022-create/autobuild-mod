package com.example.autobuild;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.io.IOException;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;

public class AutoBuildMod implements ClientModInitializer {
    private static final Queue<BuildTask> buildQueue = new LinkedList<>();
    private static int tickCooldown = 0;
    private static KeyBinding openMenuKey;

    public record BuildTask(BlockPos pos, String blockId) {}

    @Override
    public void onInitializeClient() {
        // 1. Đăng ký phím tắt mở Menu (mặc định: phím B)
        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.autobuild.open_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_B,
                "category.autobuild"
        ));

        // 2. Đăng ký lệnh phụ /autobuild menu & /autobuild stop
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("autobuild")
                    .then(ClientCommandManager.literal("menu")
                            .executes(context -> {
                                MinecraftClient client = context.getSource().getClient();
                                client.execute(() -> client.setScreen(new AutoBuildScreen()));
                                return 1;
                            }))
                    .then(ClientCommandManager.literal("wall")
                            .executes(context -> {
                                queueWall(context.getSource().getClient());
                                context.getSource().sendFeedback(Text.literal("§a[AutoBuild] Đã thêm tường 5x3!"));
                                return 1;
                            }))
                    .then(ClientCommandManager.literal("stop")
                            .executes(context -> {
                                stopBuilding();
                                context.getSource().sendFeedback(Text.literal("§e[AutoBuild] Đã dừng xây."));
                                return 1;
                            }))
            );
        });

        // 3. Vòng lặp xử lý từng tick (20 lần/giây)
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenuKey.wasPressed()) {
                if (client.currentScreen == null) {
                    client.setScreen(new AutoBuildScreen());
                }
            }

            if (client.player == null || client.world == null || buildQueue.isEmpty()) return;

            if (tickCooldown > 0) {
                tickCooldown--;
                return;
            }

            BuildTask task = buildQueue.peek();
            if (task == null) return;

            // Kiểm tra tầm với <= 4.5 block để an toàn trên multiplayer
            if (client.player.getEyePos().distanceTo(Vec3d.ofCenter(task.pos())) <= 4.5) {
                if (client.world.getBlockState(task.pos()).isReplaceable()) {
                    if (placeBlock(client, task)) {
                        tickCooldown = 2; // Delay 2 tick (~0.1s) mỗi block
                    }
                }
            }
            buildQueue.poll();
        });
    }

    public static void queueWall(MinecraftClient client) {
        if (client == null || client.player == null) return;
        buildQueue.clear();
        BlockPos startPos = client.player.getBlockPos().offset(client.player.getHorizontalFacing(), 2);
        Direction right = client.player.getHorizontalFacing().rotateYClockwise();

        for (int y = 0; y < 3; y++) {
            for (int x = -2; x <= 2; x++) {
                buildQueue.add(new BuildTask(startPos.offset(right, x).up(y), null));
            }
        }
    }

    public static void queueFloor(MinecraftClient client, int width, int length) {
        if (client == null || client.player == null) return;
        buildQueue.clear();
        BlockPos startPos = client.player.getBlockPos().down();
        int halfW = width / 2;
        int halfL = length / 2;

        for (int x = -halfW; x <= halfW; x++) {
            for (int z = -halfL; z <= halfL; z++) {
                buildQueue.add(new BuildTask(startPos.add(x, 0, z), null));
            }
        }
    }

    public static void queueHollowBox(MinecraftClient client, int width, int height, int length) {
        if (client == null || client.player == null) return;
        buildQueue.clear();
        BlockPos origin = client.player.getBlockPos().offset(client.player.getHorizontalFacing(), 2);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < length; z++) {
                    boolean isEdge = (x == 0 || x == width - 1 || z == 0 || z == length - 1 || y == 0 || y == height - 1);
                    if (isEdge) {
                        buildQueue.add(new BuildTask(origin.add(x, y, z), null));
                    }
                }
            }
        }
    }

    public static boolean loadLitematic(MinecraftClient client, String fileName) {
        if (client == null || client.player == null) return false;
        String cleanName = fileName.endsWith(".litematic") ? fileName : fileName + ".litematic";
        File file = new File(client.runDirectory, "schematics/" + cleanName);
        if (!file.exists()) return false;

        try {
            List<LitematicReader.SchematicBlock> blocks = LitematicReader.read(file);
            BlockPos origin = client.player.getBlockPos().offset(client.player.getHorizontalFacing(), 2);
            buildQueue.clear();
            for (LitematicReader.SchematicBlock sb : blocks) {
                buildQueue.add(new BuildTask(origin.add(sb.relativePos()), sb.blockId()));
            }
            return !blocks.isEmpty();
        } catch (IOException e) {
            return false;
        }
    }

    public static void stopBuilding() {
        buildQueue.clear();
    }

    private static boolean placeBlock(MinecraftClient client, BuildTask task) {
        if (client.player == null || client.world == null || client.interactionManager == null) return false;

        // Nếu từ bản vẽ .litematic -> tự chuyển slot hotbar sang đúng blockId
        if (task.blockId() != null) {
            if (!selectHotbarBlock(client, task.blockId())) return false;
        } else {
            if (!(client.player.getMainHandStack().getItem() instanceof BlockItem)) return false;
        }

        // Tìm block kề bên làm điểm tựa hợp lệ
        BlockPos targetPos = task.pos();
        for (Direction dir : Direction.values()) {
            BlockPos neighborPos = targetPos.offset(dir);
            BlockState neighborState = client.world.getBlockState(neighborPos);

            if (!neighborState.isAir() && !neighborState.isReplaceable()) {
                Direction hitSide = dir.getOpposite();
                Vec3d hitVec = Vec3d.ofCenter(neighborPos).add(
                        hitSide.getOffsetX() * 0.5,
                        hitSide.getOffsetY() * 0.5,
                        hitSide.getOffsetZ() * 0.5
                );

                BlockHitResult hitResult = new BlockHitResult(hitVec, hitSide, neighborPos, false);
                client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hitResult);
                client.player.swingHand(Hand.MAIN_HAND);
                return true;
            }
        }
        return false;
    }

    private static boolean selectHotbarBlock(MinecraftClient client, String blockId) {
        if (client.player == null) return false;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = client.player.getInventory().getStack(i);
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem) {
                String currentId = Registries.BLOCK.getId(blockItem.getBlock()).toString();
                if (currentId.equals(blockId)) {
                    client.player.getInventory().selectedSlot = i;
                    return true;
                }
            }
        }
        return false;
    }
}

