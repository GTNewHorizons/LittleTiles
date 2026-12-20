package com.creativemd.littletiles.common.utils;

import net.minecraft.util.StatCollector;

public enum LittleTilePlaceMode {

    NORMAL("key.littletiles.mode_normal"),
    FILL("key.littletiles.mode_fill"),
    OVERWRITE("key.littletiles.mode_overwrite"),
    STENCIL("key.littletiles.mode_stencil"),
    /**
     * Like {@link #FILL}, but where the selection runs into an existing shape it fills against that shape with its anti
     * mesh, instead of leaving the shape's whole box empty.
     */
    ANTI_FILL("key.littletiles.mode_anti_fill"),
    /**
     * Like {@link #STENCIL}, but what it removes is filled with the placed block again, so the tiles keep their shape
     * and only their block changes.
     */
    REPLACE("key.littletiles.mode_replace");

    private final String name;

    LittleTilePlaceMode(String name) {
        this.name = name;
    }

    public String getName() {
        return StatCollector.translateToLocal(name);
    }

    public String getInfo() {
        return StatCollector.translateToLocal(name + "_info");
    }

    /** Structures are always placed whole, fill and anti fill only place what fits. */
    public boolean canPlaceStructures() {
        return this != FILL && this != ANTI_FILL;
    }

    /** Anti fill and replace only place boxes, whatever shape the chisel has selected. */
    public boolean placesOnlyBoxes() {
        return this == ANTI_FILL || this == REPLACE;
    }

    /**
     * Whether the chisel can use {@code shape} in this mode. Selecting tiles only makes sense where existing tiles are
     * changed, and the modes which only place boxes allow nothing else.
     */
    public boolean allows(LittleTileShapeMode shape) {
        if (shape.selectsTiles()) return onlyChangesTiles();
        return !placesOnlyBoxes() || shape == LittleTileShapeMode.BOX;
    }

    /** Replace is only for the chisel, the tiles sharing {@link PlacementSetting} can't select it. */
    public boolean isChiselOnly() {
        return this == REPLACE;
    }

    /** Stencil and replace only change tiles already there, they never place into free space. */
    public boolean onlyChangesTiles() {
        return this == STENCIL || this == REPLACE;
    }

    public static LittleTilePlaceMode fromOrdinal(int ordinal) {
        LittleTilePlaceMode[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return NORMAL;
        }
        return values[ordinal];
    }
}
