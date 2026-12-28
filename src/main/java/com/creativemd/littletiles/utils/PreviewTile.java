package com.creativemd.littletiles.utils;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.Vec3;

import com.creativemd.littletiles.common.placement.LittleTilePlacementPlan.SplitPreviewMap;
import com.creativemd.littletiles.common.structure.LittleStructure;
import com.creativemd.littletiles.common.tileentity.TileEntityLittleTiles;
import com.creativemd.littletiles.common.utils.LittleTile;
import com.creativemd.littletiles.common.utils.LittleTileCutoutInfo;
import com.creativemd.littletiles.common.utils.LittleTilePlaceMode;
import com.creativemd.littletiles.common.utils.LittleTilePreview;
import com.creativemd.littletiles.common.utils.small.LittleTileBox;
import com.creativemd.littletiles.common.utils.small.LittleTileSize;

public class PreviewTile {

    public static final Vec3 white = Vec3.createVectorHelper(1, 1, 1);

    public LittleTileBox box;
    public LittleTilePreview preview;

    public PreviewTile(LittleTileBox box, LittleTilePreview preview) {
        this.box = box;
        this.preview = preview;
    }

    public PreviewTile copy() {
        return new PreviewTile(box.copy(), preview.copy());
    }

    protected PreviewTile copyWithSharedPreview() {
        return new PreviewTile(box.copy(), preview);
    }

    public Vec3 getPreviewColor() {
        return white;
    }

    /** Whether the preview shows the tile's block texture, rather than just its shape in {@link #getPreviewColor}. */
    public boolean isTextured() {
        return preview != null;
    }

    public boolean needsCollisionTest() {
        return true;
    }

    public LittleTileBox getPreviewBox() {
        return box;
    }

    private List<LittleTile> placeTileModeFill(LittleTile tileNew, EntityPlayer player, ItemStack stack) {
        List<LittleTile> tiles = new ArrayList<>();
        tiles.add(tileNew);

        for (LittleTile existing : tileNew.te.getTiles()) {
            List<LittleTile> newTiles = new ArrayList<>();
            for (LittleTile t : tiles) {
                if (t.overlapsTile(existing)) {
                    newTiles.addAll(t.splitByTile(existing));
                } else {
                    newTiles.add(t);
                }
            }
            tiles = newTiles;
        }

        for (LittleTile tile : tiles) {
            tile.place();
            tile.onPlaced(player, stack);
        }
        return tiles;
    }

    /**
     * Places as much of the new tile as fits around the existing ones, like {@link #placeTileModeFill}. Where a part of
     * the new tile runs into an existing shape, or a tile leaving shapes free, it fills what that tile leaves free
     * instead of leaving the tile's whole box empty, see {@link LittleTile#splitByShape}. Where the shapes cannot
     * describe that, the part leaves out its overlap, as the regular fill does.
     */
    private List<LittleTile> placeTileModeAntiFill(LittleTile tileNew, EntityPlayer player, ItemStack stack) {
        List<LittleTile> tiles = new ArrayList<>();
        tiles.add(tileNew);

        for (LittleTile existing : tileNew.te.getTiles()) {
            List<LittleTile> newTiles = new ArrayList<>();
            for (LittleTile t : tiles) {
                if (!t.collidesWith(existing)) {
                    newTiles.add(t);
                    continue;
                }
                newTiles.addAll(t.splitByTile(existing));
                newTiles.addAll(t.splitByShape(existing));
            }
            tiles = newTiles;
        }

        for (LittleTile tile : tiles) {
            tile.place();
            tile.onPlaced(player, stack);
        }
        return tiles;
    }

    private List<LittleTile> placeTileModeOverwrite(LittleTile tileNew, EntityPlayer player, ItemStack stack,
            boolean doAdd) {
        List<LittleTile> overlapping = new ArrayList<>();
        for (LittleTile t : tileNew.te.getTiles()) {
            // The structure being placed doesn't overwrite itself, that would destroy the tiles placed so far
            if (t.isStructureBlock && t.structure != null && t.structure == tileNew.structure) continue;
            // Tiles in its box but outside its shape are left alone
            if (t.collidesWith(tileNew)) {
                overlapping.add(t);
            }
        }

        List<LittleTile> newTiles = new ArrayList<>();
        for (LittleTile t : overlapping) {
            // Overwriting a structure removes all its tiles
            if (!t.isStructureBlock) {
                newTiles.addAll(t.splitByTile(tileNew));
                // Only its shape is cut out, not its whole box
                newTiles.addAll(t.splitByShape(tileNew));
            }
            t.destroy(false);
        }
        if (doAdd) {
            newTiles.add(tileNew);
        }

        for (LittleTile tile : newTiles) {
            tile.place();
            tile.onPlaced(player, stack);
        }
        if (newTiles.isEmpty()) {
            // Trigger cleanup in case tile is empty
            tileNew.te.updateTiles();
        }
        return newTiles;
    }

    /**
     * Gives the tiles the new tile overlaps its block, keeping their shape: each keeps what lies outside the new tile's
     * box, and what lies inside becomes the new tile, cut to that tile's shape. Free space stays empty and structures
     * are left alone. The new tile is always a box, see {@link LittleTilePlaceMode#placesOnlyBoxes}.
     */
    private List<LittleTile> placeTileModeReplace(LittleTile tileNew, EntityPlayer player, ItemStack stack) {
        List<LittleTile> overlapping = new ArrayList<>();
        for (LittleTile t : tileNew.te.getTiles()) {
            if (!t.isStructureBlock && t.collidesWith(tileNew)) {
                overlapping.add(t);
            }
        }

        List<LittleTile> newTiles = new ArrayList<>();
        for (LittleTile t : overlapping) {
            List<LittleTile> inside = tileNew.cutTo(t);
            if (inside.isEmpty()) continue;
            newTiles.addAll(t.splitByTile(tileNew));
            newTiles.addAll(inside);
            t.destroy(false);
        }

        for (LittleTile tile : newTiles) {
            tile.place();
            tile.onPlaced(player, stack);
        }
        return newTiles;
    }

    public List<LittleTile> placeTile(EntityPlayer player, ItemStack stack, TileEntityLittleTiles teLT,
            LittleStructure structure, LittleTilePlaceMode placeMode, LittleTileCutoutInfo cutoutInfoCurrent) {
        LittleTile LT = preview.getLittleTile(teLT);
        if (LT == null) return null;

        LT.boundingBox = box.copy();
        LT.updateCorner();
        LT.setCutoutInfo(cutoutInfoCurrent);

        if (structure != null) {
            LT.isStructureBlock = true;
            LT.structure = structure;
            structure.getTiles().add(LT);
        }

        if (teLT.isSpaceForLittleTile(box.copy(), cutoutInfoCurrent)) {
            if (placeMode.onlyChangesTiles()) {
                return null;
            }
            LT.place();
            LT.onPlaced(player, stack);
            List<LittleTile> ret = new ArrayList<>();
            ret.add(LT);
            return ret;
        } else if (placeMode == LittleTilePlaceMode.FILL) {
            return placeTileModeFill(LT, player, stack);
        } else if (placeMode == LittleTilePlaceMode.ANTI_FILL) {
            return placeTileModeAntiFill(LT, player, stack);
        } else if (placeMode == LittleTilePlaceMode.OVERWRITE) {
            return placeTileModeOverwrite(LT, player, stack, true);
        } else if (placeMode == LittleTilePlaceMode.STENCIL) {
            return placeTileModeOverwrite(LT, player, stack, false);
        } else if (placeMode == LittleTilePlaceMode.REPLACE) {
            return placeTileModeReplace(LT, player, stack);
        }
        return null;
    }

    /** How many blocks {@link #split} spreads this tile over. */
    public long getBlockCount() {
        return (long) blocksSpanned(box.minX, box.maxX) * blocksSpanned(box.minY, box.maxY)
                * blocksSpanned(box.minZ, box.maxZ);
    }

    private static int blocksSpanned(int min, int max) {
        return Math.floorDiv(max - 1, 16) - Math.floorDiv(min, 16) + 1;
    }

    public boolean split(SplitPreviewMap tiles, int x, int y, int z) {
        if (preview != null && !preview.canSplit && box.needsMultipleBlocks()) return false;
        LittleTileSize size = box.getSize();

        int offX = box.minX / 16;
        if (box.minX < 0) offX = (int) Math.floor(box.minX / 16D);
        int offY = box.minY / 16;
        if (box.minY < 0) offY = (int) Math.floor(box.minY / 16D);
        int offZ = box.minZ / 16;
        if (box.minZ < 0) offZ = (int) Math.floor(box.minZ / 16D);

        int posX = x + offX;
        int posY;
        int posZ;

        int spaceX = box.minX - offX * 16;
        int spaceY = box.minY - offY * 16;
        int spaceZ = box.minZ - offZ * 16;

        for (int i = 0; spaceX + size.sizeX > i * 16; i++) {
            posY = y + offY;
            for (int j = 0; spaceY + size.sizeY > j * 16; j++) {
                posZ = z + offZ;
                for (int h = 0; spaceZ + size.sizeZ > h * 16; h++) {

                    PreviewTile tile = copyWithSharedPreview();
                    if (i > 0) tile.box.minX = 0;
                    else tile.box.minX = spaceX;
                    if (i * 16 + 16 > spaceX + size.sizeX) {
                        tile.box.maxX = (box.maxX - box.maxX / 16 * 16);
                        if (box.maxX < 0) tile.box.maxX = 16 + tile.box.maxX;
                    } else tile.box.maxX = 16;

                    if (j > 0) tile.box.minY = 0;
                    else tile.box.minY = spaceY;
                    if (j * 16 + 16 > spaceY + size.sizeY) {
                        tile.box.maxY = (box.maxY - box.maxY / 16 * 16);
                        if (box.maxY < 0) tile.box.maxY = 16 + tile.box.maxY;
                    } else tile.box.maxY = 16;

                    if (h > 0) tile.box.minZ = 0;
                    else tile.box.minZ = spaceZ;
                    if (h * 16 + 16 > spaceZ + size.sizeZ) {
                        tile.box.maxZ = (box.maxZ - box.maxZ / 16 * 16);
                        if (box.maxZ < 0) tile.box.maxZ = 16 + tile.box.maxZ;
                    } else tile.box.maxZ = 16;

                    if (tile.box.isValidBox()) {
                        ChunkCoordinates coord = new ChunkCoordinates(posX, posY, posZ);
                        ArrayList<PreviewTile> groupedTiles = tiles.get(coord);
                        if (groupedTiles == null) {
                            groupedTiles = new ArrayList<>();
                            tiles.put(coord, groupedTiles);
                        }
                        groupedTiles.add(tile);
                    }
                    posZ++;
                }
                posY++;
            }
            posX++;
        }
        return true;
    }

}
