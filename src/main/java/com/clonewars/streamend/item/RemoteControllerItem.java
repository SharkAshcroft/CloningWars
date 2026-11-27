package com.clonewars.streamend.item;

import com.clonewars.streamend.remote.RemoteControl;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** The Remote Controller: use it to open the roster of your clones (and from there take control of one); use it while controlling to let go. */
public class RemoteControllerItem extends Item {
    public RemoteControllerItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            if (RemoteControl.isControlling(serverPlayer.getUUID())) {
                RemoteControl.stop(serverPlayer.server, serverPlayer.getUUID(), "message.clonewars.remote.released");
            } else {
                RemoteControl.openRoster(serverPlayer);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
