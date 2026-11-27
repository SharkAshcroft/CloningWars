package com.clonewars.streamend.item;

import java.util.List;

import com.clonewars.streamend.clone.CloneNames;
import com.clonewars.streamend.clone.CloneTemplate;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.registry.ModDataComponents;
import com.clonewars.streamend.registry.ModItems;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * Collects a {@link CloneTemplate}. Use it on another player, or on one of your own clones, to take a sample;
 * sneak + use in the air to empty it. Only public profile data is stored.
 */
public class GeneticSamplerItem extends Item {
    public GeneticSamplerItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (player.level().isClientSide) {
            return target instanceof Player || target instanceof CloneEntity ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
        CloneTemplate template;
        if (target instanceof CloneEntity clone) {
            if (!clone.isOwnedBy(player)) {
                player.displayClientMessage(Component.translatable("message.clonewars.clone.not_owner"), true);
                return InteractionResult.FAIL;
            }
            template = CloneTemplate.fromClone(clone);
        } else if (target instanceof ServerPlayer other) {
            if (!ServerConfig.ALLOW_PLAYER_SAMPLING.get()) {
                player.displayClientMessage(Component.translatable("message.clonewars.sampler.disabled"), true);
                return InteractionResult.FAIL;
            }
            template = CloneTemplate.forPlayer(other);
        } else {
            player.displayClientMessage(Component.translatable("message.clonewars.sampler.unsupported"), true);
            return InteractionResult.PASS;
        }
        if (!template.isValid()) {
            player.displayClientMessage(Component.translatable("message.clonewars.sampler.invalid"), true);
            return InteractionResult.FAIL;
        }
        stack.set(ModDataComponents.CLONE_TEMPLATE.get(), template);
        player.displayClientMessage(Component.translatable("message.clonewars.sampler.collected",
                CloneNames.sanitize(template.name()), template.provider()), true);
        return InteractionResult.SUCCESS;
    }

    /** A sampler already holding the given sample (for example what a tank hands back when growth is cancelled). */
    public static ItemStack filled(CloneTemplate template) {
        ItemStack stack = new ItemStack(ModItems.GENETIC_SAMPLER.get());
        stack.set(ModDataComponents.CLONE_TEMPLATE.get(), template);
        return stack;
    }

    /**
     * Right-click in the air: prick yourself for a sample of your own name and skin (a little damage, see samplerSelfDamage).
     * Sneak + right-click on a filled sampler empties it instead.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        boolean filled = stack.has(ModDataComponents.CLONE_TEMPLATE.get());
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (filled) {
            if (player.isShiftKeyDown()) {
                stack.remove(ModDataComponents.CLONE_TEMPLATE.get());
                player.displayClientMessage(Component.translatable("message.clonewars.sampler.cleared"), true);
            } else {
                // never overwrite a sample by accident (it may be a hard-won sample of somebody else)
                CloneTemplate held = stack.get(ModDataComponents.CLONE_TEMPLATE.get());
                player.displayClientMessage(Component.translatable("message.clonewars.sampler.full",
                        held == null ? "?" : CloneNames.sanitize(held.name())), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, false);
        }
        if (player instanceof ServerPlayer self) {
            CloneTemplate template = CloneTemplate.forPlayer(self);
            if (!template.isValid()) {
                self.displayClientMessage(Component.translatable("message.clonewars.sampler.invalid"), true);
                return InteractionResultHolder.fail(stack);
            }
            stack.set(ModDataComponents.CLONE_TEMPLATE.get(), template);
            double damage = ServerConfig.SAMPLER_SELF_DAMAGE.get();
            if (damage > 0.0 && !self.getAbilities().instabuild && self.getHealth() > damage + 1.0) {
                self.hurt(level.damageSources().generic(), (float) damage);
            }
            self.getCooldowns().addCooldown(this, 20);
            self.displayClientMessage(Component.translatable("message.clonewars.sampler.self", CloneNames.sanitize(template.name())), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return stack.has(ModDataComponents.CLONE_TEMPLATE.get());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CloneTemplate template = stack.get(ModDataComponents.CLONE_TEMPLATE.get());
        if (template == null) {
            tooltip.add(Component.translatable("tooltip.clonewars.sampler.empty").withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("tooltip.clonewars.sampler.sample", CloneNames.sanitize(template.name())).withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("tooltip.clonewars.sampler.source", template.provider()).withStyle(ChatFormatting.DARK_GRAY));
            tooltip.add(Component.translatable("tooltip.clonewars.sampler.use").withStyle(ChatFormatting.GRAY));
        }
    }
}
