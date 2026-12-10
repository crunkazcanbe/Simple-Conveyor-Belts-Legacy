package com.pride.belts;

import net.minecraft.block.Block;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.List;

/** Port of rearth.belts.items.TooltipBlockItem: [Ctrl] shows the usage text. */
public class ItemTooltipBlock extends ItemBlock {

    public ItemTooltipBlock(Block block) {
        super(block);
    }

    @SideOnly(Side.CLIENT)
    @Override
    public void addInformation(ItemStack stack, World world, List<String> tooltip, ITooltipFlag flag) {
        if (GuiScreen.isCtrlKeyDown()) {
            String key = "item." + getRegistryName().getResourceDomain() + "." + getRegistryName().getResourcePath() + ".tooltip";
            tooltip.add(TextFormatting.GRAY + I18n.format(key));
            if (I18n.hasKey(key + ".1")) tooltip.add(TextFormatting.GRAY + I18n.format(key + ".1"));
        } else {
            tooltip.add(TextFormatting.GRAY + "" + TextFormatting.ITALIC + I18n.format("message.belts.show_extra"));
        }
    }
}
