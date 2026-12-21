package com.example.autobuild;

import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.Map;

public class AutoBuildHud {
    public static void register() {
        HudRenderCallback.EVENT.register(AutoBuildHud::render);
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || !AutoBuildMod.isHudVisible()) return;
        if (AutoBuildMod.getTotalTasks() == 0) return;

        Font font = client.font;
        int x = 6;
        int y = 6;
        int width = 185;

        int placed = AutoBuildMod.getPlacedCount();
        int total = AutoBuildMod.getTotalTasks();
        int percent = total == 0 ? 0 : (int) ((placed * 100.0) / total);

        int layerY = AutoBuildMod.getCurrentLayerY();
        int layerPlaced = AutoBuildMod.getCurrentLayerPlaced();
        int layerTotal = AutoBuildMod.getCurrentLayerTotal();
        int layerPercent = layerTotal == 0 ? 0 : (int) ((layerPlaced * 100.0) / layerTotal);

        double bps = AutoBuildMod.getBlocksPerSecond();
        String eta = bps > 0.05 ? String.format("%.0fs", (total - placed) / bps) : "--";

        // Nền tối bán trong suốt
        int panelHeight = 96 + Math.min(AutoBuildMod.getMissingSummary().size(), 5) * 10;
        g.fill(x, y, x + width, y + panelHeight, 0xA010141E);
        g.fill(x, y, x + width, y + 1, 0xFF38BDF8);

        // Tiêu đề ASTRA Style
        g.drawString(font, "§b§lAUTO BUILD §7| " + AutoBuildMod.getStatusBadge(), x + 6, y + 6, 0xFFFFFF);
        g.drawString(font, "§7Bản vẽ: §f" + AutoBuildMod.getActiveName(), x + 6, y + 18, 0xFFFFFF);
        g.drawString(font, String.format("§7Tốc độ: §a%.1f blk/s §7| ETA: §e%s", bps, eta), x + 6, y + 29, 0xFFFFFF);
        if (ChestRestocker.isActive()) {
            g.drawString(font, String.format("§eĐã kiểm: %d/%d rương", ChestRestocker.getCheckedCount(), ChestRestocker.getTotalNearbyChests()), x + 6, y + 39, 0xFFFFFF);
        }
        
        // Thanh tiến độ Tổng
        g.drawString(font, String.format("§fTổng: §b%d/%d §7(%d%%)", placed, total, percent), x + 6, y + 43, 0xFFFFFF);
        drawBar(g, x + 6, y + 53, width - 12, 5, percent, 0xFF22C55E);

        // Thanh tiến độ Tầng hiện tại
        g.drawString(font, String.format("§fTầng Y=%d: §e%d/%d §7(%d%%)", layerY, layerPlaced, layerTotal, layerPercent), x + 6, y + 62, 0xFFFFFF);
        drawBar(g, x + 6, y + 72, width - 12, 5, layerPercent, 0xFF38BDF8);

        // Danh sách vật liệu còn thiếu
        g.drawString(font, "§7Vật liệu thiếu:", x + 6, y + 82, 0xFFFFFF);
        int rowY = y + 93;
        int shown = 0;
        for (Map.Entry<String, Integer> entry : AutoBuildMod.getMissingSummary().entrySet()) {
            if (shown >= 5) break;
            String shortName = entry.getKey().replace("minecraft:", "");
            g.drawString(font, "§c• " + shortName + ": §f" + entry.getValue(), x + 8, rowY, 0xFFFFFF);
            rowY += 10;
            shown++;
        }
    }

    private static void drawBar(GuiGraphics g, int x, int y, int w, int h, int percent, int color) {
        g.fill(x, y, x + w, y + h, 0xFF2A2F3A);
        int filled = (int) (w * Math.max(0, Math.min(100, percent)) / 100.0);
        if (filled > 0) {
            g.fill(x, y, x + filled, y + h, color);
        }
    }
}
