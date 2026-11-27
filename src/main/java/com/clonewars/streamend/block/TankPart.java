package com.clonewars.streamend.block;

import net.minecraft.util.StringRepresentable;

/** The three vertically stacked blocks that make up one clone tank. */
public enum TankPart implements StringRepresentable {
    LOWER("lower"),
    MIDDLE("middle"),
    UPPER("upper");

    private final String name;

    TankPart(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    /** The part that must sit directly above this one, or null for the top. */
    public TankPart above() {
        return this == LOWER ? MIDDLE : this == MIDDLE ? UPPER : null;
    }

    /** The part that must sit directly below this one, or null for the bottom. */
    public TankPart below() {
        return this == UPPER ? MIDDLE : this == MIDDLE ? LOWER : null;
    }
}
