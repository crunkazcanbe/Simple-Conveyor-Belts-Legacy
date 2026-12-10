package com.pride.belts;

import net.minecraft.item.ItemStack;

/** One stack travelling on a belt (upstream ChuteBlockEntity.BeltItem). progress is 0..1 along the spline. */
public final class BeltStack {
    public float progress;
    public final short id;
    public final ItemStack stack;

    public BeltStack(float progress, short id, ItemStack stack) {
        this.progress = progress;
        this.id = id;
        this.stack = stack;
    }
}
