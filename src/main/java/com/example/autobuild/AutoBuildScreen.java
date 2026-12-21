package com.example.autobuild;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public class AutoBuildScreen extends Screen {
    private TextFieldWidget fileInput;
    private String statusText = "§7Sẵn sàng";

    public AutoBuildScreen() {
        super(Text.literal("Auto Build Menu"));
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int startY = this.height / 2 - 70;

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Xây Tường 5x3"), btn -> {
            AutoBuildMod.queueWall(this.client);
            statusText = "§aĐã thêm tường 5x3 vào hàng đợi!";
        }).dimensions(centerX - 105, startY, 100, 20).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Xây Sàn 5x5"), btn -> {
            AutoBuildMod.queueFloor(this.client, 5, 5);
            statusText = "§aĐã thêm sàn 5x5 vào hàng đợi!";
        }).dimensions(centerX + 5, startY, 100, 20).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Xây Phòng Rỗng"), btn -> {
            AutoBuildMod.queueHollowBox(this.client, 5, 4, 5);
            statusText = "§aĐã thêm phòng rỗng 5x4x5!";
        }).dimensions(centerX - 105, startY + 26, 210, 20).build());

        this.fileInput = new TextFieldWidget(this.textRenderer, centerX - 105, startY + 65, 140, 20, Text.literal("Tên file"));
        this.fileInput.setPlaceholder(Text.literal("vd: nha_dep"));
        this.addDrawableChild(this.fileInput);

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Nạp"), btn -> {
            String name = this.fileInput.getText().trim();
            if (name.isEmpty()) {
                statusText = "§cVui lòng nhập tên file!";
                return;
            }
            boolean ok = AutoBuildMod.loadLitematic(this.client, name);
            statusText = ok ? "§aĐã nạp bản vẽ: " + name : "§cKhông tìm thấy: " + name + ".litematic";
        }).dimensions(centerX + 40, startY + 65, 65, 20).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("§cDừng Xây"), btn -> {
            AutoBuildMod.stopBuilding();
            statusText = "§eĐã dừng toàn bộ hàng đợi.";
        }).dimensions(centerX - 105, startY + 98, 100, 20).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Đóng"), btn -> this.close())
                .dimensions(centerX + 5, startY + 98, 100, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context, mouseX, mouseY, delta);
        super.render(context, mouseX, mouseY, delta);

        int centerX = this.width / 2;
        int startY = this.height / 2 - 70;

        context.drawCenteredTextWithShadow(this.textRenderer, "§b§lAUTO BUILD MENU", centerX, startY - 22, 0xFFFFFF);
        context.drawTextWithShadow(this.textRenderer, "§fFile .litematic (trong /schematics):", centerX - 105, startY + 53, 0xAAAAAA);
        context.drawCenteredTextWithShadow(this.textRenderer, statusText, centerX, startY + 128, 0xFFFFFF);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
