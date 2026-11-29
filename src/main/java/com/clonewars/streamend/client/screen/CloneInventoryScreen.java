package com.clonewars.streamend.client.screen;

import com.clonewars.streamend.menu.CloneInventoryMenu;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * A clone's inventory, set out like the player's: the clone itself in the middle (turning to follow the mouse), armor slots down the left, its
 * main hand and off hand on the right, its health as hearts beside the portrait, then its 27-slot backpack, then your inventory. Same dark colours as the tank
 * panel.
 */
public class CloneInventoryScreen extends AbstractContainerScreen<CloneInventoryMenu> {
    private static final int BACKGROUND = 0xF0101820;
    private static final int PANEL = 0xFF182430;
    private static final int PANEL_EDGE = 0xFF2C4152;
    private static final int ACCENT = 0xFF3FD0E0;
    private static final int TEXT = 0xFFE6F0F5;
    private static final int DIM = 0xFF8FA5B3;
    private static final int BAR_BACK = 0xFF0B1118;
    private static final int HEARTS_PER_ROW = 5;
    private static final ResourceLocation PLAYER_INVENTORY = ResourceLocation.withDefaultNamespace("textures/gui/container/inventory.png");
    private static final ResourceLocation HEART_CONTAINER = ResourceLocation.withDefaultNamespace("hud/heart/container");
    private static final ResourceLocation HEART_FULL = ResourceLocation.withDefaultNamespace("hud/heart/full");
    private static final ResourceLocation HEART_HALF = ResourceLocation.withDefaultNamespace("hud/heart/half");

    public CloneInventoryScreen(CloneInventoryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = menu.isRemote() ? 166 : 270;   // the controller sees the player's own inventory screen (176 x 166)
        this.inventoryLabelY = CloneInventoryMenu.PLAYER_Y - 11;
        this.titleLabelY = 6;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        if (menu.isRemote()) {
            // exactly the screen a player gets from their own inventory key, showing the clone
            g.blit(PLAYER_INVENTORY, x, y, 0, 0, imageWidth, imageHeight);
            LivingEntity clone = Minecraft.getInstance().level != null
                    && Minecraft.getInstance().level.getEntity(menu.cloneId()) instanceof LivingEntity living ? living : null;
            if (clone != null) {
                InventoryScreen.renderEntityInInventoryFollowsMouse(g, x + 26, y + 8, x + 75, y + 78, 30, 0.0625F, mouseX, mouseY, clone);
            }
            return;
        }
        g.fill(x, y, x + imageWidth, y + imageHeight, BACKGROUND);
        g.renderOutline(x, y, imageWidth, imageHeight, PANEL_EDGE);
        g.fill(x, y, x + imageWidth, y + 15, PANEL);
        g.fill(x, y + 15, x + imageWidth, y + 16, ACCENT);

        // the clone, in the middle, between the armor slots and the hands
        g.fill(x + 30, y + 18, x + 102, y + 90, BAR_BACK);
        g.renderOutline(x + 30, y + 18, 72, 72, PANEL_EDGE);
        LivingEntity entity = Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getEntity(menu.cloneId()) instanceof LivingEntity living ? living : null;
        if (entity != null) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, x + 30, y + 18, x + 102, y + 90, 32, 0.0625F, mouseX, mouseY, entity);
        }

        // health as hearts (two points each), five to a row, beside the portrait and clear of the hand slots
        float max = menu.maxHealth();
        float health = menu.health();
        int hearts = Math.max(0, (int) Math.ceil(max / 2.0F));
        for (int i = 0; i < hearts; i++) {
            int hx = x + 104 + (i % HEARTS_PER_ROW) * 9;
            int hy = y + 20 + (i / HEARTS_PER_ROW) * 10;
            g.blitSprite(HEART_CONTAINER, hx, hy, 9, 9);
            if (health >= 2 * i + 2) {
                g.blitSprite(HEART_FULL, hx, hy, 9, 9);
            } else if (health >= 2 * i + 1) {
                g.blitSprite(HEART_HALF, hx, hy, 9, 9);
            }
        }

        // a frame for every slot
        for (Slot slot : menu.slots) {
            int sx = x + slot.x;
            int sy = y + slot.y;
            g.fill(sx - 1, sy - 1, sx + 17, sy + 17, PANEL_EDGE);
            g.fill(sx, sy, sx + 16, sy + 16, BAR_BACK);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        if (menu.isRemote()) {
            g.drawString(font, Component.translatable("container.crafting"), 97, 8, 0xFF404040, false);   // the player's screen is labelled the same way
            return;
        }
        g.drawString(font, title, titleLabelX, titleLabelY, TEXT, false);
        g.drawString(font, Component.translatable("screen.clonewars.clone_inventory.backpack"), 8, CloneInventoryMenu.BACKPACK_Y - 10, DIM, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, DIM, false);
    }
}
