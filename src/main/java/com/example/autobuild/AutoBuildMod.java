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
import java.util.*;

public class AutoBuildMod implements ClientModInitializer {
    public record BuildTask(BlockPos pos, String blockId) {}

    private static final List<BuildTask> taskList = new ArrayList<>();
    private static int tickCooldown = 0;
    private static KeyMapping openMenuKey;

    private static String activeName = "Không có";
    private static boolean building = false;
    private static boolean hudVisible = true;
    private static int totalTasks = 0;
    private static int placedCount = 0;
    private static long startTimeMs = 0;
    private static int currentLayerY = 0;

    @Override
    public void onInitializeClient() {
        AutoBuildHud.register();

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
                    .then(ClientCommandManager.literal("hud")
                            .executes(context -> {
                                hudVisible = !hudVisible;
                                context.getSource().sendFeedback(Component.literal("§b[AutoBuild] HUD: " + (hudVisible ? "BẬT" : "TẮT")));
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

            if (!building || client.player == null || client.level == null || taskList.isEmpty()) {
                if (building && taskList.isEmpty()) {
                    building = false;
                    if (client.player != null) {
                        client.player.displayClientMessage(Component.literal("§a[AutoBuild] Hoàn tất xây dựng!"), false);
                    }
                }
                return;
            }

            if (tickCooldown > 0) {
                tickCooldown--;
                return;
            }            if (ChestRestocker.tick(client)) {
                return;
            }
            

            // Dọn các block đã được đặt sẵn
            Iterator<BuildTask> it = taskList.iterator();
            while (it.hasNext()) {
                BuildTask t = it.next();
                if (!client.level.getBlockState(t.pos()).canBeReplaced()) {
                    it.remove();
                    placedCount++;
                }
            }
            if (taskList.isEmpty()) return;

            currentLayerY = taskList.get(0).pos().getY();

            // Tìm block hợp lệ đầu tiên TRONG TẦM VỚI (không bỏ qua block xa!)
            for (int i = 0; i < taskList.size(); i++) {
                BuildTask task = taskList.get(i);
                if (task.pos().getY() > currentLayerY) break; // Ưu tiên xong tầng hiện tại trước

                double dist = client.player.getEyePosition().distanceTo(Vec3.atCenterOf(task.pos()));
                if (dist <= 4.5) {
                    if (placeBlock(client, task)) {
                        taskList.remove(i);
                        placedCount++;
                        tickCooldown = 2;
                        return;
                    }
                }
            }
        });
    }

    private static void startQueue(String name, List<BuildTask> tasks) {
        taskList.clear();
        // Sắp xếp theo tầng Y từ thấp lên cao
        tasks.sort(Comparator.comparingInt(t -> t.pos().getY()));
        taskList.addAll(tasks);
        activeName = name;
        totalTasks = tasks.size();
        placedCount = 0;
        startTimeMs = System.currentTimeMillis();
        currentLayerY = tasks.isEmpty() ? 0 : tasks.get(0).pos().getY();
        building = !tasks.isEmpty();
    }

    public static void queueWall(Minecraft client) {
        if (client == null || client.player == null) return;
        List<BuildTask> tasks = new ArrayList<>();
        BlockPos startPos = client.player.blockPosition().relative(client.player.getDirection(), 2);
        Direction right = client.player.getDirection().getClockWise();

        for (int y = 0; y < 3; y++) {
            for (int x = -2; x <= 2; x++) {
                tasks.add(new BuildTask(startPos.relative(right, x).above(y), null));
            }
        }
        startQueue("Tường 5x3", tasks);
    }

    public static void queueFloor(Minecraft client, int width, int length) {
        if (client == null || client.player == null) return;
        List<BuildTask> tasks = new ArrayList<>();
        BlockPos startPos = client.player.blockPosition().below();
        int halfW = width / 2;
        int halfL = length / 2;

        for (int x = -halfW; x <= halfW; x++) {
            for (int z = -halfL; z <= halfL; z++) {
                tasks.add(new BuildTask(startPos.offset(x, 0, z), null));
            }
        }
        startQueue("Sàn " + width + "x" + length, tasks);
    }

    public static void queueHollowBox(Minecraft client, int width, int height, int length) {
        if (client == null || client.player == null) return;
        List<BuildTask> tasks = new ArrayList<>();
        BlockPos origin = client.player.blockPosition().relative(client.player.getDirection(), 2);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < length; z++) {
                    boolean isEdge = (x == 0 || x == width - 1 || z == 0 || z == length - 1 || y == 0 || y == height - 1);
                    if (isEdge) {
                        tasks.add(new BuildTask(origin.offset(x, y, z), null));
                    }
                }
            }
        }
        startQueue("Phòng " + width + "x" + height + "x" + length, tasks);
    }

    public static boolean loadLitematic(Minecraft client, String fileName) {
        if (client == null || client.player == null) return false;
        String cleanName = fileName.endsWith(".litematic") ? fileName : fileName + ".litematic";
        File file = new File(client.gameDirectory, "schematics/" + cleanName);
        if (!file.exists()) return false;

        try {
            List<LitematicReader.SchematicBlock> blocks = LitematicReader.read(file);
            BlockPos origin = client.player.blockPosition().relative(client.player.getDirection(), 2);
            List<BuildTask> tasks = new ArrayList<>();
            for (LitematicReader.SchematicBlock sb : blocks) {
                tasks.add(new BuildTask(origin.offset(sb.relativePos()), sb.blockId()));
            }
            startQueue(cleanName, tasks);
            return !blocks.isEmpty();
        } catch (IOException e) {
            return false;
        }
    }

       public static void stopBuilding() {
        building = false;
        taskList.clear();
        ChestRestocker.stop();
       }

    private static boolean placeBlock(Minecraft client, BuildTask task) {
        if (client.player == null || client.level == null || client.gameMode == null) return false;

        if (task.blockId() != null) {
            if (!selectHotbarOrSwap(client, task.blockId())) return false;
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

    private static boolean selectHotbarOrSwap(Minecraft client, String blockId) {
        if (client.player == null) return false;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = client.player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem) {
                if (BuiltInRegistries.BLOCK.getKey(blockItem.getBlock()).toString().equals(blockId)) {
                    client.player.getInventory().setSelectedSlot(i);
                    return true;
                }
            }
        }        ChestRestocker.startRestock(client, blockId);
        return false;
        
    }

    // Các hàm lấy dữ liệu cho HUD
    public static boolean isHudVisible() { return hudVisible; }
    public static String getActiveName() { return activeName; }
    public static int getTotalTasks() { return totalTasks; }
    public static int getPlacedCount() { return placedCount; }
    public static int getCurrentLayerY() { return currentLayerY; }

    public static String getStatusBadge() {
        if (building) return "§aĐANG XẾP";
        if (totalTasks > 0 && placedCount >= totalTasks) return "§bHOÀN TẤT";
        return "§eĐÃ DỪNG";
    }

    public static int getCurrentLayerTotal() {
        int remainingInLayer = 0;
        for (BuildTask t : taskList) {
            if (t.pos().getY() == currentLayerY) remainingInLayer++;
        }
        return remainingInLayer + getCurrentLayerPlaced();
    }

    public static int getCurrentLayerPlaced() {
        return Math.min(placedCount, totalTasks);
    }

    public static double getBlocksPerSecond() {
        if (placedCount == 0 || startTimeMs == 0) return 0;
        double sec = (System.currentTimeMillis() - startTimeMs) / 1000.0;
        return sec <= 0.1 ? 0 : placedCount / sec;
    }

    public static Map<String, Integer> getMissingSummary() {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (BuildTask t : taskList) {
            String key = t.blockId() == null ? "block_trên_tay" : t.blockId();
            map.put(key, map.getOrDefault(key, 0) + 1);
        }
        return map;
    }
}
