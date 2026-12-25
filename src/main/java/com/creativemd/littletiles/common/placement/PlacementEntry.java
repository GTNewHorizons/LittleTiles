package com.creativemd.littletiles.common.placement;

import java.util.ArrayList;

import net.minecraft.util.ChunkCoordinates;

import com.creativemd.littletiles.client.util3d.MeshCollision;
import com.creativemd.littletiles.common.utils.LittleTile;

/** The tiles a {@link LittleTilePlacementPlan} places into one block. */
final class PlacementEntry extends BaseEntry {

    final ArrayList<Fragment> fragments;

    PlacementEntry(ChunkCoordinates coord, ArrayList<Fragment> fragments) {
        super(coord);
        this.fragments = fragments;
    }

    boolean overlaps(LittleTile tile) {
        for (Fragment fragment : fragments) {
            if (tile.boundingBox != null && MeshCollision
                    .intersects(fragment.tile.box, fragment.cutout, tile.boundingBox, tile.getCutoutInfo()))
                return true;
        }
        return false;
    }
}
