package com.clonewars.streamend.client.remote;

import java.util.UUID;

import com.clonewars.streamend.client.render.CloneRenderer;
import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.network.RemoteInputPayload;
import com.clonewars.streamend.network.RosterActionPayload;
import com.clonewars.streamend.remote.RemoteInput;
import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import com.clonewars.streamend.client.screen.CloneInventoryScreen;
import com.clonewars.streamend.menu.CloneSlotSwap;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The client half of remote control. While it is on:
 * <ul>
 *   <li>the camera is the clone's eyes (your own body stands where you left it, and you can see it), you see the clone's hand and what it holds, and the
 *       clone's health, armor and hands are drawn as the HUD;</li>
 *   <li>your movement keys do not move you but are sent to the server, tick by tick, together with where you look, and the clone does them;</li>
 *   <li>attacking and using are not done by you (so you cannot break blocks or hit things in front of your own body), they are sent for the clone;</li>
 *   <li>the release key (R by default) lets go.</li>
 * </ul>
 */
public final class RemoteClient {
    public static final KeyMapping RELEASE_KEY = new KeyMapping("key.clonewars.release", InputConstants.KEY_R, "key.categories.clonewars");
    public static final KeyMapping THIRD_PERSON_KEY = new KeyMapping("key.clonewars.third_person", InputConstants.KEY_V, "key.categories.clonewars");

    private static int cameraEntityId = -1;
    private static String cloneName = "";
    private static boolean cameraPending;
    private static CameraType previousCamera = CameraType.FIRST_PERSON;
    private static boolean hotbarSynced;
    private static int cloneSelected;   // the clone's own selected hotbar slot: your real hotbar selection is never touched
    private static java.util.List<ItemStack> hotbar = java.util.Collections.nCopies(9, ItemStack.EMPTY);
    private static int controlRange = 128;
    private static boolean signalDegrades;
    private static boolean changedMayBuild;
    private static boolean savedMayBuild;

    // this tick's movement keys, noted when the game reads them and sent at the end of the tick
    private static float forward;
    private static float strafe;
    private static boolean jump;
    private static boolean sneak;

    private static final int OFF_HAND_SLOT = 40;

    private RemoteClient() {}

    public static boolean active() {
        return cameraEntityId >= 0;
    }

    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(RELEASE_KEY);
        event.register(THIRD_PERSON_KEY);
    }

    /** The server says remote control began (a clone's entity id) or ended (-1). */
    public static void onState(int entityId, String name, int range, boolean degrades) {
        if (entityId < 0) {
            end();
        } else {
            begin(entityId, name, range, degrades);
        }
    }

    private static void begin(int entityId, String name, int range, boolean degrades) {
        end();
        previousCamera = Minecraft.getInstance().options.getCameraType();
        cameraEntityId = entityId;
        hotbarSynced = false;
        hotbar = java.util.Collections.nCopies(9, ItemStack.EMPTY);
        cloneName = name;
        controlRange = Math.max(1, range);
        signalDegrades = degrades;
        cameraPending = true;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            savedMayBuild = mc.player.getAbilities().mayBuild;
            mc.player.getAbilities().mayBuild = false;   // so nothing in front of your own body can be broken while you are away
            changedMayBuild = true;
        }
    }

    private static void end() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            restoreItems(mc.player);
            if (mc.player.isUsingItem()) {
                mc.player.stopUsingItem();
            }
        }
        cloneWasSwinging = false;
        if (cameraEntityId >= 0 && mc.player != null) {
            mc.setCameraEntity(mc.player);
            mc.options.setCameraType(previousCamera);
        }
        if (changedMayBuild && mc.player != null) {
            mc.player.getAbilities().mayBuild = savedMayBuild;
        }
        changedMayBuild = false;
        cameraEntityId = -1;
        cameraPending = false;
        forward = 0.0F;
        strafe = 0.0F;
        jump = false;
        sneak = false;
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        swappedSlot = -1;
        cameraEntityId = -1;
        cameraPending = false;
        changedMayBuild = false;
    }

    /** The clone's hotbar, from the server. The first time, your own selected slot is set to the clone's, so you do not start by switching it. */
    public static void onHotbar(java.util.List<ItemStack> stacks, int selected) {
        hotbar = new java.util.ArrayList<>(stacks);
        Minecraft mc = Minecraft.getInstance();
        if (!hotbarSynced && selected >= 0 && selected < 9) {
            cloneSelected = selected;
            hotbarSynced = true;
        }
    }

    /**
     * The inventory key opens the clone's inventory (the player's own inventory screen, showing the clone), not yours. Any other screen the clone
     * opens (a chest, a crafting table, a furnace, a horse) shows the clone's inventory where yours would be, so what you move goes in and out of the
     * clone, not of your own body.
     */
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (!active()) {
            return;
        }
        Screen screen = event.getNewScreen();
        if (screen instanceof EffectRenderingInventoryScreen) {   // the survival and the creative inventory
            event.setCanceled(true);
            PacketDistributor.sendToServer(new RosterActionPayload(new UUID(0L, 0L), RosterActionPayload.OPEN_INVENTORY));
        } else if (screen instanceof AbstractContainerScreen<?> container && !(screen instanceof CloneInventoryScreen)) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                CloneSlotSwap.replace(container.getMenu(), mc.player.getInventory(), new SimpleContainer(Inventory.INVENTORY_SIZE));
            }
        }
    }

    /** In the clone's screens the keys that would act on your own body or inventory are the clone's instead (or nothing). */
    public static void onScreenKey(ScreenEvent.KeyPressed.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.player == null || !(event.getScreen() instanceof AbstractContainerScreen<?> screen) || screen instanceof CloneInventoryScreen) {
            return;
        }
        int key = event.getKeyCode();
        int scan = event.getScanCode();
        if (key == InputConstants.KEY_ESCAPE || mc.options.keyInventory.matches(key, scan)) {
            event.setCanceled(true);   // the clone closes it, so what is on the cursor or in a grid goes back into the clone
            PacketDistributor.sendToServer(new RosterActionPayload(new UUID(0L, 0L), RosterActionPayload.CLOSE_MENU));
            return;
        }
        for (int i = 0; i < 9; i++) {
            if (mc.options.keyHotbarSlots[i].matches(key, scan)) {
                event.setCanceled(true);   // would swap with YOUR hotbar
                return;
            }
        }
        if (mc.options.keySwapOffhand.matches(key, scan)) {
            event.setCanceled(true);
            return;
        }
        if (mc.options.keyDrop.matches(key, scan)) {
            event.setCanceled(true);
            Slot slot = screen.getSlotUnderMouse();
            if (slot != null && slot.hasItem()) {
                PacketDistributor.sendToServer(new RosterActionPayload(new UUID(slot.index, Screen.hasControlDown() ? 1L : 0L), RosterActionPayload.DROP_SLOT));
            }
        }
    }

    /** Clicking outside the window with something on the cursor throws it from the clone, not from you. */
    public static void onScreenMouse(ScreenEvent.MouseButtonPressed.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.player == null || !(event.getScreen() instanceof AbstractContainerScreen<?> screen) || screen instanceof CloneInventoryScreen) {
            return;
        }
        AbstractContainerMenu menu = screen.getMenu();
        int button = event.getButton();
        if (menu.getCarried().isEmpty() || (button != 0 && button != 1)) {
            return;
        }
        double x = event.getMouseX();
        double y = event.getMouseY();
        boolean outside = x < screen.getGuiLeft() || y < screen.getGuiTop() || x >= screen.getGuiLeft() + screen.getXSize() || y >= screen.getGuiTop() + screen.getYSize();
        if (outside) {
            event.setCanceled(true);
            PacketDistributor.sendToServer(new RosterActionPayload(new UUID(0L, button == 0 ? 0L : 1L), RosterActionPayload.DROP_CARRIED));
        }
    }

    /** Takes your movement keys for the clone and leaves your own body standing still. */
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!active()) {
            return;
        }
        Input input = event.getInput();
        forward = (input.up ? 1.0F : 0.0F) - (input.down ? 1.0F : 0.0F);
        strafe = (input.left ? 1.0F : 0.0F) - (input.right ? 1.0F : 0.0F);
        jump = input.jumping;
        sneak = input.shiftKeyDown;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.forwardImpulse = 0.0F;
        input.leftImpulse = 0.0F;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    /** Clicks do not act on the world in front of your own body; the clone's attack and use are sent with the input instead. */
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (active()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    // ---- seeing the clone's hand: the first-person hand shows what YOUR hands hold, so for the length of the control (and only on this client)
    // ---- your selected slot and off hand show what the clone holds, and your arm swings and draws when its does.

    private static int swappedSlot = -1;
    private static ItemStack swappedOriginal = ItemStack.EMPTY;
    private static ItemStack swappedShown = ItemStack.EMPTY;
    private static ItemStack offOriginal = ItemStack.EMPTY;
    private static ItemStack offShown = ItemStack.EMPTY;
    private static boolean cloneWasSwinging;
    private static boolean useWasDown;

    /** Starts the swing animation on your own arm (set directly: nothing is sent to the server). */
    private static void startSwing(LocalPlayer player) {
        player.swinging = true;
        player.swingTime = -1;
        player.swingingArm = InteractionHand.MAIN_HAND;
    }

    private static void restoreItems(LocalPlayer player) {
        if (swappedSlot < 0) {
            return;
        }
        Inventory inventory = player.getInventory();
        // only put things back if they are still what we put there (the server may have changed the slot meanwhile)
        if (ItemStack.matches(inventory.getItem(swappedSlot), swappedShown)) {
            inventory.setItem(swappedSlot, swappedOriginal);
        }
        if (ItemStack.matches(inventory.getItem(OFF_HAND_SLOT), offShown)) {
            inventory.setItem(OFF_HAND_SLOT, offOriginal);
        }
        swappedSlot = -1;
        swappedOriginal = ItemStack.EMPTY;
        offOriginal = ItemStack.EMPTY;
    }

    private static void showCloneView(Minecraft mc, LocalPlayer player, LivingEntity clone) {
        if (mc.screen != null) {
            restoreItems(player);   // never leave the fake items where a screen could pick them up
            return;
        }
        restoreItems(player);
        Inventory inventory = player.getInventory();
        swappedSlot = inventory.selected;
        swappedOriginal = inventory.getItem(swappedSlot);
        swappedShown = clone.getMainHandItem().copy();
        inventory.setItem(swappedSlot, swappedShown);
        offOriginal = inventory.getItem(OFF_HAND_SLOT);
        offShown = clone.getOffhandItem().copy();
        inventory.setItem(OFF_HAND_SLOT, offShown);

        // first-person animation does not wait for the server: holding attack swings (punching, digging), using swings (placing), at once
        boolean attackDown = mc.options.keyAttack.isDown();
        boolean useDown = mc.options.keyUse.isDown();
        Item shown = swappedShown.getItem();
        boolean rangedHeld = shown instanceof BowItem || shown instanceof CrossbowItem || shown instanceof TridentItem;
        if (attackDown && !player.swinging) {
            startSwing(player);
        }
        if (useDown && !useWasDown && !rangedHeld && !player.swinging) {
            startSwing(player);
        }
        useWasDown = useDown;
        if (clone.swinging && !cloneWasSwinging) {
            startSwing(player);   // and your arm swings whenever its arm does
        }
        cloneWasSwinging = clone.swinging;
        if (clone.isUsingItem() && !player.isUsingItem() && !swappedShown.isEmpty()) {
            player.startUsingItem(InteractionHand.MAIN_HAND);   // the bow is drawn in your view when the clone draws it
        } else if (!clone.isUsingItem() && player.isUsingItem()) {
            player.stopUsingItem();
        }
    }

    // ---- the HUD: the game hides the hotbar, health and armor when the camera is not your own body, so the clone's are drawn here ----

    private static final ResourceLocation HEART_CONTAINER = ResourceLocation.withDefaultNamespace("hud/heart/container");
    private static final ResourceLocation HEART_FULL = ResourceLocation.withDefaultNamespace("hud/heart/full");
    private static final ResourceLocation HEART_HALF = ResourceLocation.withDefaultNamespace("hud/heart/half");
    private static final ResourceLocation HOTBAR = ResourceLocation.withDefaultNamespace("hud/hotbar");
    private static final ResourceLocation HOTBAR_SELECTION = ResourceLocation.withDefaultNamespace("hud/hotbar_selection");
    private static final ResourceLocation HOTBAR_OFFHAND = ResourceLocation.withDefaultNamespace("hud/hotbar_offhand_left");
    private static final ResourceLocation ARMOR_FULL = ResourceLocation.withDefaultNamespace("hud/armor_full");
    private static final ResourceLocation ARMOR_HALF = ResourceLocation.withDefaultNamespace("hud/armor_half");
    private static final ResourceLocation ARMOR_EMPTY = ResourceLocation.withDefaultNamespace("hud/armor_empty");

    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.level == null || mc.options.hideGui || !(mc.level.getEntity(cameraEntityId) instanceof LivingEntity clone)) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        int w = g.guiWidth();
        int h = g.guiHeight();
        int left = w / 2 - 91;

        // hearts (two health points each), ten to a row, rows stacking upward like the player's
        int hearts = Math.max(1, (int) Math.ceil(clone.getMaxHealth() / 2.0F));
        float health = clone.getHealth();
        int baseY = h - 39;
        int rows = (hearts + 9) / 10;
        for (int i = 0; i < hearts; i++) {
            int x = left + (i % 10) * 8;
            int y = baseY - (i / 10) * 10;
            g.blitSprite(HEART_CONTAINER, x, y, 9, 9);
            if (health >= 2 * i + 2) {
                g.blitSprite(HEART_FULL, x, y, 9, 9);
            } else if (health >= 2 * i + 1) {
                g.blitSprite(HEART_HALF, x, y, 9, 9);
            }
        }
        // armor, above the hearts
        int armor = clone.getArmorValue();
        if (armor > 0) {
            int armorY = baseY - rows * 10;
            for (int i = 0; i < 10; i++) {
                int x = left + i * 8;
                ResourceLocation sprite = armor >= 2 * i + 2 ? ARMOR_FULL : armor >= 2 * i + 1 ? ARMOR_HALF : ARMOR_EMPTY;
                g.blitSprite(sprite, x, armorY, 9, 9);
            }
        }
        // the hotbar: nine slots like the player's, the selected one marked, and the off hand beside it
        g.blitSprite(HOTBAR, w / 2 - 91, h - 22, 182, 22);
        int selected = cloneSelected;
        g.blitSprite(HOTBAR_SELECTION, w / 2 - 91 - 1 + selected * 20, h - 22 - 1, 24, 23);
        for (int i = 0; i < 9; i++) {
            ItemStack stack = i < hotbar.size() ? hotbar.get(i) : ItemStack.EMPTY;
            if (!stack.isEmpty()) {
                g.renderItem(stack, w / 2 - 90 + i * 20 + 2, h - 19);
                g.renderItemDecorations(mc.font, stack, w / 2 - 90 + i * 20 + 2, h - 19);
            }
        }
        ItemStack offhand = clone.getOffhandItem();
        if (!offhand.isEmpty()) {
            g.blitSprite(HOTBAR_OFFHAND, w / 2 - 91 - 29, h - 23, 29, 24);
            g.renderItem(offhand, w / 2 - 91 - 26, h - 19);
            g.renderItemDecorations(mc.font, offhand, w / 2 - 91 - 26, h - 19);
        }
        drawStatus(g, mc, clone, w, h);
    }

    /** The "feed": corner brackets, a blinking REC dot, the name, the distance to your body against the range, the signal, and static when it is bad. */
    private static void drawStatus(GuiGraphics g, Minecraft mc, LivingEntity clone, int w, int h) {
        int accent = 0xCC3FD0E0;
        int m = 8;
        int len = 16;
        // brackets in the four corners
        g.fill(m, m, m + len, m + 1, accent);
        g.fill(m, m, m + 1, m + len, accent);
        g.fill(w - m - len, m, w - m, m + 1, accent);
        g.fill(w - m - 1, m, w - m, m + len, accent);
        g.fill(m, h - m - 1, m + len, h - m, accent);
        g.fill(m, h - m - len, m + 1, h - m, accent);
        g.fill(w - m - len, h - m - 1, w - m, h - m, accent);
        g.fill(w - m - 1, h - m - len, w - m, h - m, accent);

        if (clone.hurtTime > 0) {
            g.fill(0, 0, w, h, (Math.min(110, clone.hurtTime * 12) << 24) | 0xC02020);   // a red flash when it is hurt, like the player's
        }
        LocalPlayer player = mc.player;
        double distance = player == null ? 0.0 : player.distanceTo(clone);
        double fraction = Math.min(1.0, distance / controlRange);
        double quality = signalDegrades && fraction > 0.5 ? Math.max(0.0, 1.0 - (fraction - 0.5) / 0.5) : 1.0;
        int color = fraction < 0.5 ? 0xFF50D070 : fraction < 0.8 ? 0xFFE0A030 : 0xFFE05050;
        boolean blink = (mc.level != null ? mc.level.getGameTime() / 10 : 0) % 2 == 0;
        int tx = w - m - 6;
        if (blink) {
            g.fill(tx - 4, m + 5, tx, m + 9, 0xFFE05050);
        }
        String title = cloneName + "  REMOTE";
        g.drawString(mc.font, title, tx - 8 - mc.font.width(title), m + 4, 0xFFE6F0F5, true);
        String range = Math.round(distance) + " / " + controlRange + " m";
        g.drawString(mc.font, range, tx - mc.font.width(range), m + 16, color, true);
        if (signalDegrades) {
            String signal = Component.translatable("message.clonewars.remote.signal", Math.round(quality * 100)).getString();
            g.drawString(mc.font, signal, tx - mc.font.width(signal), m + 28, quality > 0.6 ? 0xFF50D070 : quality > 0.3 ? 0xFFE0A030 : 0xFFE05050, true);
        }
        // static: more of it the worse the signal
        if (quality < 0.8) {
            int lines = (int) ((0.8 - quality) * 45.0);
            java.util.Random random = new java.util.Random(mc.level != null ? mc.level.getGameTime() : 0L);
            for (int i = 0; i < lines; i++) {
                int y = random.nextInt(h);
                int x = random.nextInt(w / 2);
                g.fill(x, y, x + random.nextInt(w / 2) + 20, y + 1, random.nextBoolean() ? 0x40FFFFFF : 0x50000000);
            }
        }
    }

    /**
     * The picture comes from the clone's eyes (or from behind it in third person) and turns with your mouse straight away, instead of waiting for the
     * clone's own turn to come back from the server: every frame the clone's view direction on this client is set to yours. Its head turns with it,
     * and its body follows.
     */
    public static void onRenderFrame(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!active() || player == null || mc.level == null || !(mc.level.getEntity(cameraEntityId) instanceof LivingEntity clone)) {
            return;
        }
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        clone.setYRot(yaw);
        clone.yRotO = yaw;
        clone.setXRot(pitch);
        clone.xRotO = pitch;
        clone.yHeadRot = yaw;
        clone.yHeadRotO = yaw;
        clone.yBodyRot = Mth.approachDegrees(clone.yBodyRot, yaw, 14.0F);
        clone.yBodyRotO = clone.yBodyRot;
        // the first-person arm sways by (your turn minus a slowly following copy of it); with the game's own copy not following, a full turn left the arm
        // swung to the side. Keeping the copy equal to your view keeps the arm still where it belongs.
        player.xBob = player.getXRot();
        player.xBobO = player.getXRot();
        player.yBob = player.getYRot();
        player.yBobO = player.getYRot();
    }

    /** The arm in your view is the clone's arm (its skin and model), not yours. */
    public static void onRenderArm(RenderArmEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.level == null || !(mc.level.getEntity(cameraEntityId) instanceof CloneEntity clone)) {
            return;
        }
        if (mc.getEntityRenderDispatcher().getRenderer(clone) instanceof CloneRenderer renderer) {
            event.setCanceled(true);
            renderer.renderFirstPersonArm(clone, event.getArm(), event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
        }
    }

    /**
     * The keys that would act on your own body are taken before the game sees them and done by the clone instead: the hotbar number keys select the
     * clone's hotbar slot, Q (and Ctrl+Q) drops what it holds, F swaps its hands and E opens its inventory. (Your real hotbar and inventory are never touched.)
     */
    public static void onClientTickPre(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.player == null || mc.screen != null) {
            return;
        }
        for (int i = 0; i < 9; i++) {
            while (mc.options.keyHotbarSlots[i].consumeClick()) {
                cloneSelected = i;
            }
        }
        while (mc.options.keyDrop.consumeClick()) {
            PacketDistributor.sendToServer(new RosterActionPayload(new UUID(0L, 0L),
                    Screen.hasControlDown() ? RosterActionPayload.DROP_STACK : RosterActionPayload.DROP_ONE));
        }
        while (mc.options.keySwapOffhand.consumeClick()) {
            PacketDistributor.sendToServer(new RosterActionPayload(new UUID(0L, 0L), RosterActionPayload.SWAP_HANDS));
        }
        while (mc.options.keyInventory.consumeClick()) {
            PacketDistributor.sendToServer(new RosterActionPayload(new UUID(0L, 0L), RosterActionPayload.OPEN_INVENTORY));
        }
    }

    /** The scroll wheel moves along the clone's hotbar, not yours. */
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (active() && mc.screen == null) {
            event.setCanceled(true);
            double delta = event.getScrollDeltaY();
            if (delta != 0.0 && hotbarSynced) {
                cloneSelected = Math.floorMod(cloneSelected + (delta > 0.0 ? -1 : 1), 9);
            }
        }
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            if (active()) {
                cameraEntityId = -1;
                cameraPending = false;
                changedMayBuild = false;
            }
            return;
        }
        if (!active()) {
            while (RELEASE_KEY.consumeClick()) {
                // nothing to release
            }
            return;
        }
        Entity clone = mc.level.getEntity(cameraEntityId);
        if (cameraPending && clone != null) {
            mc.setCameraEntity(clone);
            cameraPending = false;
        }
        if (clone instanceof LivingEntity living) {
            showCloneView(mc, player, living);
        }
        while (RELEASE_KEY.consumeClick()) {
            PacketDistributor.sendToServer(new RosterActionPayload(new UUID(0L, 0L), RosterActionPayload.RELEASE));
        }
        while (THIRD_PERSON_KEY.consumeClick()) {
            mc.options.setCameraType(mc.options.getCameraType().isFirstPerson() ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON);
        }
        PacketDistributor.sendToServer(new RemoteInputPayload(new RemoteInput(forward, strafe, jump, sneak, mc.options.keySprint.isDown(),
                mc.options.keyAttack.isDown(), mc.options.keyUse.isDown(), player.getYRot(), player.getXRot(),
                hotbarSynced ? cloneSelected : -1)));
        if (player.tickCount % 20 == 0) {
            mc.gui.setOverlayMessage(Component.translatable("message.clonewars.remote.hud", cloneName, RELEASE_KEY.getTranslatedKeyMessage()), false);
        }
    }
}
