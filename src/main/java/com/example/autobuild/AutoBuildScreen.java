package com.example.autobuild;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class AutoBuildScreen extends Screen {
    private EditBox fileInput;
    private String statusText = "§7Sẵn sàng";

    public AutoBuildScreen() {
        super(Component.literal("Auto Build Menu"));
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int startY = this.height / 2 - 70;

        this.addRenderableWidget(Button.builder(Component.literal("Xây Tường 5x3"), btn -> {
            AutoBuildMod.queueWall(this.minecraft);
            statusText = "§aĐã thêm tường 5x3 vào hàng đợi!";
        }).bounds(centerX - 105, startY, 100, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Xây Sàn 5x5"), btn -> {
            AutoBuildMod.queueFloor(this.minecraft, 5, 5);
            statusText = "§aĐã thêm sàn 5x5 vào hàng đợi!";
        }).bounds(centerX + 5, startY, 100, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Xây Phòng Rỗng"), btn -> {
            AutoBuildMod.queueHollowBox(this.minecraft, 5, 4, 5);
            statusText = "§aĐã thêm phòng rỗng 5x4x5!";
        }).bounds(centerX - 105, startY + 26, 210, 20).build());

        this.fileInput = new EditBox(this.font, centerX - 105, startY + 65, 140, 20, Component.literal("Tên file"));
        this.fileInput.setHint(Component.literal("vd: nha_dep"));
        this.addRenderableWidget(this.fileInput);

        this.addRenderableWidget(Button.builder(Component.literal("Nạp"), btn -> {
            String name = this.fileInput.getValue().trim();
            if (name.isEmpty()) {
                statusText = "§cVui lòng nhập tên file!";
                return;
            }
            boolean ok = AutoBuildMod.loadLitematic(this.minecraft, name);
            statusText = ok ? "§aĐã nạp bản vẽ: " + name : "§cKhông tìm thấy: " + name + ".litematic";
        }).bounds(centerX + 40, startY + 65, 65, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("§cDừng Xây"), btn -> {
            AutoBuildMod.stopBuilding();
            statusText = "§eĐã dừng toàn bộ hàng đợi.";
        }).bounds(centerX - 105, startY + 98, 100, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Đóng"), btn -> this.onClose())
                .bounds(centerX + 5, startY + 98, 100, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        this.renderBackground(graphics, mouseX, mouseY, delta);
        super.render(graphics, mouseX, mouseY, delta);

        int centerX = this.width / 2;
        int startY = this.height / 2 - 70;

        graphics.drawCenteredString(this.font, "§b§lAUTO BUILD MENU", centerX, startY - 22, 0xFFFFFF);
        graphics.drawString(this.font, "§fFile .litematic (trong /schematics):", centerX - 105, startY + 53, 0xAAAAAA);
        graphics.drawCenteredString(this.font, statusText, centerX, startY + 128, 0xFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
