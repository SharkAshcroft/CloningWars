package com.clonewars.streamend.item;

import java.util.List;

import javax.annotation.Nullable;

import com.clonewars.streamend.clone.CloneNames;
import com.clonewars.streamend.clone.CloneTemplate;
import com.clonewars.streamend.registry.ModDataComponents;
import com.clonewars.streamend.registry.ModItems;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * A clone embryo: the finished output of manufacturing. It carries the template it was made from and does nothing until it is
 * put into an empty clone tank, which starts incubation. Stage 6's fabricator produces these; until then the
 * /clonewars clone embryo commands do.
 */
public class CloneEmbryoItem extends Item {
    public CloneEmbryoItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(CloneTemplate template) {
        ItemStack stack = new ItemStack(ModItems.CLONE_EMBRYO.get());
        stack.set(ModDataComponents.CLONE_TEMPLATE.get(), template);
        return stack;
    }

    /** The template on an embryo, or null for a blank or damaged one. */
    @Nullable
    public static CloneTemplate template(ItemStack stack) {
        CloneTemplate template = stack.get(ModDataComponents.CLONE_TEMPLATE.get());
        return template != null && template.isValid() ? template : null;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return template(stack) != null;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CloneTemplate template = template(stack);
        if (template == null) {
            tooltip.add(Component.translatable("tooltip.clonewars.embryo.blank").withStyle(ChatFormatting.RED));
        } else {
            tooltip.add(Component.translatable("tooltip.clonewars.embryo.template", CloneNames.sanitize(template.name())).withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("tooltip.clonewars.sampler.source", template.provider()).withStyle(ChatFormatting.DARK_GRAY));
        }
        tooltip.add(Component.translatable("tooltip.clonewars.embryo.use").withStyle(ChatFormatting.GRAY));
    }
}
