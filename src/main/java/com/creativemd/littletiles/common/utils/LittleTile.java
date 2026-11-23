package com.creativemd.littletiles.common.utils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map.Entry;
import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraftforge.common.IPlantable;
import net.minecraftforge.common.util.ForgeDirection;

import com.creativemd.littletiles.client.util3d.Mesh3d;
import com.creativemd.littletiles.client.util3d.Mesh3dUtil;
import com.creativemd.littletiles.client.util3d.MeshCollision;
import com.creativemd.littletiles.common.material.LittleMaterial;
import com.creativemd.littletiles.common.structure.LittleStructure;
import com.creativemd.littletiles.common.tileentity.TileEntityLittleTiles;
import com.creativemd.littletiles.common.utils.small.LittleTileBox;
import com.creativemd.littletiles.common.utils.small.LittleTileCoord;
import com.creativemd.littletiles.common.utils.small.LittleTileSize;
import com.creativemd.littletiles.common.utils.small.LittleTileVec;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public abstract class LittleTile {

    private static final HashMap<Class<? extends LittleTile>, String> tileIDs = new HashMap<>();

    public static final int minPos = 0;
    public static final int maxPos = 16;

    public static Class<? extends LittleTile> getClassByID(String id) {
        for (Entry<Class<? extends LittleTile>, String> entry : tileIDs.entrySet()) {
            if (id.equals(entry.getValue())) {
                return entry.getKey();
            }
        }
        return null;
    }

    public static String getIDByClass(Class<? extends LittleTile> LittleClass) {
        return tileIDs.get(LittleClass);
    }

    /** The id has to be unique and cannot be changed! **/
    public static void registerLittleTile(Class<? extends LittleTile> LittleClass, String id) {
        tileIDs.put(LittleClass, id);
    }

    public static LittleTile CreateandLoadTile(TileEntityLittleTiles te, World world, NBTTagCompound nbt) {
        return CreateandLoadTile(te, world, nbt, false, null);
    }

    public static LittleTile CreateandLoadTile(TileEntityLittleTiles te, World world, NBTTagCompound nbt,
            boolean isPacket, NetworkManager net) {
        if (nbt.hasKey("tileID")) // If it's the old tileentity
        {
            if (nbt.hasKey("block")) {
                LittleTileBox box = new LittleTileBox(new LittleTileVec("i", nbt), new LittleTileVec("a", nbt));
                box.addOffset(new LittleTileVec(8, 8, 8));
                LittleTileBlock tile = new LittleTileBlock();
                LittleMaterial material = LittleMaterial.readFromNBT(nbt);
                tile.setBlockByName(material.blockName);
                tile.meta = material.meta;
                tile.boundingBox = box;
                tile.cornerVec = box.getMinVec();
                return tile;
            }
        } else {
            String id = nbt.getString("tID");
            Class<? extends LittleTile> TileClass = getClassByID(id);
            LittleTile tile = null;
            if (TileClass != null) {
                try {
                    tile = TileClass.getConstructor().newInstance();
                } catch (Exception e) {
                    System.out.println("Found invalid tileID=" + id);
                }
            }
            if (tile != null) if (isPacket) tile.receivePacket(nbt, net);
            else {
                try {
                    tile.loadTile(te, nbt);
                } catch (Exception e) {
                    e.printStackTrace();
                    return null;
                }
            }
            return tile;
        }
        return null;
    }

    public TileEntityLittleTiles te;

    /** Every LittleTile class has to have this constructor implemented **/
    public LittleTile() {

    }

    public String getID() {
        return getIDByClass(this.getClass());
    }

    // ================Position & Size================

    public LittleTileVec cornerVec;

    public LittleTileBox boundingBox;

    public boolean disableCollision = false;

    /** Connected textures neither connect from this tile nor to it. */
    public boolean disableConnection = false;

    private LittleTileCutoutInfo cutoutInfo = null;

    private final LittleTileGeometryCache geometryCache = new LittleTileGeometryCache(
            () -> boundingBox,
            () -> cutoutInfo);

    public AxisAlignedBB getSelectedBox() {
        if (boundingBox != null) {
            return boundingBox.getBox();
        } else return AxisAlignedBB.getBoundingBox(0, 0, 0, 0, 0, 0);
    }

    public double getPercentVolume() {
        double percent = 0;
        if (boundingBox != null) {
            percent += boundingBox.getSize().getPercentVolume();
        }
        return percent;
    }

    public LittleTileSize getSize() {
        LittleTileSize size = new LittleTileSize(0, 0, 0);
        if (boundingBox != null) {
            LittleTileSize tempSize = boundingBox.getSize();
            size.sizeX = (byte) Math.max(size.sizeX, tempSize.sizeX);
            size.sizeY = (byte) Math.max(size.sizeY, tempSize.sizeY);
            size.sizeZ = (byte) Math.max(size.sizeZ, tempSize.sizeZ);
        }
        return size;
    }

    public boolean canBeCombined(LittleTile tile) {
        if (isStructureBlock && isMainBlock) return false;
        if (isStructureBlock != tile.isStructureBlock) return false;
        if (disableCollision != tile.disableCollision) return false;
        if (disableConnection != tile.disableConnection) return false;
        // Combining only joins the boxes, so both have to be cut by the very same shape in the very same place, or one
        // be a plain box, see combinedBox
        if (cutoutInfo != null && tile.cutoutInfo != null) {
            if (boundingBox == null || tile.boundingBox == null) return false;
            if (!LittleTileCutoutInfo.sameCutout(movedTo(cutoutInfo, boundingBox, tile.boundingBox), tile.cutoutInfo))
                return false;
        }
        return !isStructureBlock || structure == tile.structure;
    }
    // public abstract boolean canBeCombined(LittleTile tile);

    /**
     * The box of the tile this one and the other combine into, or null if they don't. Tiles cut by the same shape, see
     * {@link #canBeCombined}, are shrunk to what it keeps of them, so their boxes often don't share a face: they
     * combine into the box around both if the shape keeps nothing of it outside of them. A plain box tile combines with
     * a tile cut by a shape if the shape fills it completely, as it looks the same cut by it then, like a box placed
     * into a hole cut into a slope. The combined tile is cut by the shape of whichever of both has one.
     */
    public LittleTileBox combinedBox(LittleTile tile) {
        LittleTile shaped = cutoutInfo != null ? this : tile;
        LittleTileCutoutInfo shape = shaped.cutoutInfo;
        if (shape != null && (cutoutInfo == null || tile.cutoutInfo == null)) {
            LittleTileBox plainBox = shaped == this ? tile.boundingBox : boundingBox;
            LittleTileCutoutInfo cutout = movedTo(shape, shaped.boundingBox, plainBox);
            if (Mesh3dUtil.classifyTile(plainBox, cutout) != Mesh3dUtil.TileCoverage.FULL) return null;
        }

        LittleTileBox box = boundingBox.combineBoxes(tile.boundingBox);
        if (box != null || shape == null) return box;

        LittleTileBox around = new LittleTileBox(
                Math.min(boundingBox.minX, tile.boundingBox.minX),
                Math.min(boundingBox.minY, tile.boundingBox.minY),
                Math.min(boundingBox.minZ, tile.boundingBox.minZ),
                Math.max(boundingBox.maxX, tile.boundingBox.maxX),
                Math.max(boundingBox.maxY, tile.boundingBox.maxY),
                Math.max(boundingBox.maxZ, tile.boundingBox.maxZ));
        for (LittleTileBox rest : around.splitByBox(boundingBox)) {
            for (LittleTileBox outside : rest.splitByBox(tile.boundingBox)) {
                LittleTileCutoutInfo cutout = movedTo(shape, shaped.boundingBox, outside);
                if (Mesh3dUtil.classifyTile(outside, cutout) != Mesh3dUtil.TileCoverage.EMPTY) return null;
            }
        }
        return around;
    }

    public void combineTiles(LittleTile tile) {
        if (isLoaded()) {
            structure.getTiles().remove(tile);
        }
    }

    // ================Packets================

    public void updatePacket(NBTTagCompound nbt) {
        nbt.setInteger("bSize", boundingBox == null ? 0 : 1);
        if (boundingBox != null) {
            boundingBox.writeToNBT("bBox" + 0, nbt);
        }
    }

    public void receivePacket(NBTTagCompound nbt, NetworkManager net) {
        int count = nbt.getInteger("bSize");
        if (count > 0) {
            boundingBox = new LittleTileBox("bBox" + 0, nbt);
        }
        invalidateClientMeshCache();
        updateCorner();
    }

    // ================Save & Loading================

    public void saveTile(NBTTagCompound nbt) {
        saveTileCore(nbt);
        saveTileExtra(nbt);
    }

    public void saveTileForItem(NBTTagCompound nbt) {
        saveTile(nbt);
        // To prevent abuse, collision disabling is placed block only
        nbt.removeTag("disableCollision");
        nbt.removeTag("disableConnection");
    }

    public abstract void saveTileExtra(NBTTagCompound nbt);

    public void saveTileCore(NBTTagCompound nbt) {
        nbt.setString("tID", getID());
        if (cornerVec != null) cornerVec.writeToNBT("cVec", nbt);
        nbt.setInteger("bSize", boundingBox == null ? 0 : 1);
        if (boundingBox != null) {
            boundingBox.writeToNBT("bBox" + 0, nbt);
        }
        if (disableCollision) nbt.setBoolean("disableCollision", true);
        if (disableConnection) nbt.setBoolean("disableConnection", true);

        if (isStructureBlock) {
            nbt.setBoolean("isStructure", true);
            if (isMainBlock) {
                nbt.setBoolean("main", true);
                structure.writeToNBT(nbt);
            } else {
                coord.writeToNBT(nbt);
                // pos.writeToNBT(nbt);
            }
        }

        if (cutoutInfo != null) {
            cutoutInfo.writeToNBT(nbt);
        }
    }

    public void loadTile(TileEntityLittleTiles te, NBTTagCompound nbt) {
        this.te = te;
        loadTileCore(nbt);
        loadTileExtra(nbt);
    }

    public abstract void loadTileExtra(NBTTagCompound nbt);

    public void loadTileCore(NBTTagCompound nbt) {
        cornerVec = new LittleTileVec("cVec", nbt);
        int count = nbt.getInteger("bSize");
        if (count > 0) {
            boundingBox = new LittleTileBox("bBox" + 0, nbt);
        }
        disableCollision = nbt.getBoolean("disableCollision");
        disableConnection = nbt.getBoolean("disableConnection");
        updateCorner();

        isStructureBlock = nbt.getBoolean("isStructure");

        if (isStructureBlock) {
            if (nbt.getBoolean("main")) {
                isMainBlock = true;
                structure = LittleStructure.createAndLoadStructure(nbt, this);
                // structure.mainTile = this;
            } else {
                if (nbt.hasKey("coX")) {
                    LittleTilePosition pos = new LittleTilePosition(nbt);

                    coord = new LittleTileCoord(te, pos.coord, pos.position);

                    System.out
                            .println("Converting old positioning to new relative coordinates " + pos + " to " + coord);
                } else coord = new LittleTileCoord(nbt);
            }
        }

        cutoutInfo = LittleTileCutoutInfo.loadFromNBT(nbt);
        invalidateClientMeshCache();
    }

    // ================Placing================

    /** stack may be null **/
    public void onPlaced(EntityPlayer player, ItemStack stack) {

    }

    public void updateCorner() {
        if (boundingBox != null) {
            cornerVec = new LittleTileVec(boundingBox.minX, boundingBox.minY, boundingBox.minZ);
        } else cornerVec = new LittleTileVec(0, 0, 0);
        invalidateClientMeshCache();
    }

    public void place() {
        updateCorner();
        te.addTile(this);
    }

    // ================Destroying================

    public void destroy() {
        destroy(true);
    }

    public void destroy(boolean cleanupTileEntityIfLast) {
        if (isStructureBlock) {
            if (!te.getWorldObj().isRemote && isLoaded())
                structure.onLittleTileDestory(cleanupTileEntityIfLast ? null : te);
        } else te.removeTile(this, cleanupTileEntityIfLast);
    }

    // ================Copy================

    public LittleTile copy() {
        LittleTile tile;
        try {
            tile = this.getClass().getConstructor().newInstance();
        } catch (Exception e) {
            System.out.println("Invalid LittleTile class=" + this.getClass().getName());
            tile = null;
        }
        if (tile != null) {
            copyCore(tile);
            copyExtra(tile);
        }
        return tile;
    }

    public void assign(LittleTile tile) {
        copyCore(tile);
        copyExtra(tile);
    }

    public abstract void copyExtra(LittleTile tile);

    public void copyCore(LittleTile tile) {
        if (boundingBox != null) {
            tile.boundingBox = boundingBox.copy();
        }
        tile.cornerVec = this.cornerVec.copy();
        tile.te = this.te;
        tile.disableCollision = this.disableCollision;
        tile.disableConnection = this.disableConnection;
        tile.cutoutInfo = cutoutInfo == null ? null : new LittleTileCutoutInfo(cutoutInfo);
        tile.invalidateClientMeshCache();

        tile.structure = this.structure;
        if (this.coord != null) tile.coord = this.coord.copy();
    }

    // ================Drop================

    public ArrayList<ItemStack> getDrops() {
        ArrayList<ItemStack> drops = new ArrayList<>();
        ItemStack stack = null;
        if (isStructureBlock) {
            if (isLoaded()) stack = structure.getStructureDrop();
        } else stack = getDrop();
        if (stack != null) drops.add(stack);

        return drops;
    }

    public abstract ItemStack getDrop();

    // ================Rendering================

    /*
     * @SideOnly(Side.CLIENT) public boolean isRendering;
     * @SideOnly(Side.CLIENT) public ArrayList<LittleBlockVertex> lastRendered;
     */

    public boolean needCustomRendering() {
        return false;
    }

    @SideOnly(Side.CLIENT)
    public abstract ArrayList<LittleTilesCubeObject> getRenderingCubes();

    @SideOnly(Side.CLIENT)
    public void renderTick(double x, double y, double z, float partialTickTime) {}

    @SideOnly(Side.CLIENT)
    public double getMaxRenderDistanceSquared() {
        return 4096;
    }

    @SideOnly(Side.CLIENT)
    public AxisAlignedBB getRenderBoundingBox() {
        return AxisAlignedBB
                .getBoundingBox(te.xCoord, te.yCoord, te.zCoord, te.xCoord + 1, te.yCoord + 1, te.zCoord + 1);
    }

    // ================Sound================

    public abstract Block.SoundType getSound();

    // ================Interaction================

    protected abstract boolean canSawResize(ForgeDirection direction, EntityPlayer player);

    public boolean canSawResizeTile(ForgeDirection direction, EntityPlayer player) {
        return boundingBox != null && !isStructureBlock && canSawResize(direction, player);
    }

    // ================Block Event================

    public abstract IIcon getIcon(int side);

    public void randomDisplayTick(World world, int x, int y, int z, Random random) {}

    /** Whether a right click is taken by the tile, asked by the client, which leaves activating to the server. */
    public boolean isActivatable() {
        return isLoaded() && structure.isActivatable();
    }

    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float moveX,
            float moveY, float moveZ) {
        if (isLoaded()) return structure.onBlockActivated(world, this, x, y, z, player, side, moveX, moveY, moveZ);
        return false;
    }

    public int getLightValue(IBlockAccess world, int x, int y, int z) {
        return 0;
    }

    public double getEnchantPowerBonus(World world, int x, int y, int z) {
        return 0;
    }

    public boolean isLadder() {
        if (isLoaded()) return structure.isLadder();
        return false;
    }

    public boolean isBed(IBlockAccess world, int x, int y, int z, EntityLivingBase player) {
        if (isLoaded()) return structure.isBed(world, x, y, z, player);
        return false;
    }

    /** Whether this tile can sustain the given plant. Only asked when the tile contributes to the top face. */
    public boolean canSustainPlant(IBlockAccess world, int x, int y, int z, ForgeDirection direction,
            IPlantable plantable) {
        return false;
    }

    /** Whether this tile provides collision geometry at the top face. Its thickness does not matter. */
    public boolean contributesToTopFace() {
        return !disableCollision && boundingBox != null && getCutoutInfo() == null && boundingBox.maxY == maxPos;
    }

    // ================Structure================

    public boolean isStructureBlock = false;

    public LittleStructure structure;

    /*
     * Removed positions are now saved relative to the current position
     * @Deprecated public LittleTilePosition pos;
     */

    public LittleTileCoord coord;

    public boolean isMainBlock = false;

    public boolean checkForStructure() {
        if (structure != null) return true;
        World world = te.getWorldObj();
        // if(!world.isRemote)
        // {
        ChunkCoordinates absoluteCoord = coord.getAbsolutePosition(te);
        Chunk chunk = world.getChunkFromBlockCoords(absoluteCoord.posX, absoluteCoord.posZ);
        if (!(chunk instanceof EmptyChunk)) {
            TileEntity tileEntity = world.getTileEntity(absoluteCoord.posX, absoluteCoord.posY, absoluteCoord.posZ);
            if (tileEntity instanceof TileEntityLittleTiles) {
                LittleTile tile = ((TileEntityLittleTiles) tileEntity).getTile(coord);
                if (tile != null && tile.isStructureBlock) {
                    if (tile.isMainBlock) {
                        this.structure = tile.structure;
                        // Saved before coords knew the cutout, from now on it is told apart by it as well
                        coord.withCutout(tile.getCutoutInfo());
                        if (this.structure != null && this.structure.getTiles() != null
                                && !this.structure.getTiles().contains(this))
                            this.structure.getTiles().add(this);
                    }
                }
            }

            if (structure == null) {
                te.removeTile(this);
                te.update();
            }

            // pos = null;

            return structure != null;
        }

        // }
        return false;
    }

    public boolean isLoaded() {
        return isStructureBlock && checkForStructure();
    }

    public void setCutoutInfo(LittleTileCutoutInfo cutoutInfo) {
        this.cutoutInfo = cutoutInfo;
        invalidateClientMeshCache();
    }

    public LittleTileCutoutInfo getCutoutInfo() {
        return cutoutInfo;
    }

    public Mesh3d getSimpleMesh() {
        // read once: chunk builds run this off-thread while the main thread can reassign either field
        LittleTileBox box = boundingBox;
        LittleTileCutoutInfo cutout = cutoutInfo;
        if (cutout == null || box == null) {
            return null;
        }
        if (FMLCommonHandler.instance().getEffectiveSide().isClient()) {
            return geometryCache.getOrCreateSimpleMesh();
        }
        return Mesh3dUtil.meshFromTile(box, cutout);
    }

    private void invalidateClientMeshCache() {
        geometryCache.invalidateMesh();
    }

    /** Drops what culling produced for this tile, without dropping the mesh it was cut from. */
    public void invalidateClientCutCache() {
        geometryCache.invalidateCuts();
    }

    @SideOnly(Side.CLIENT)
    public LittleTileGeometryCache getGeometryCache() {
        return geometryCache;
    }

    public boolean overlapsTile(LittleTile other) {
        if (this.boundingBox == null || other.boundingBox == null) {
            return false;
        }
        return boundingBox.intersectsWith(other.boundingBox);
    }

    public List<LittleTile> splitByTile(LittleTile other) {
        List<LittleTileBox> newBoxes = this.boundingBox.splitByBox(other.boundingBox);
        List<LittleTile> ret = new ArrayList<>();
        LittleTileBox originalBox = this.boundingBox;

        for (LittleTileBox box : newBoxes) {
            LittleTile tile = this.copy();
            tile.boundingBox = box;

            if (this.cutoutInfo != null) {
                LittleTileCutoutInfo remappedCutout = new LittleTileCutoutInfo(this.cutoutInfo);
                remappedCutout.pos.x += originalBox.minX - box.minX;
                remappedCutout.pos.y += originalBox.minY - box.minY;
                remappedCutout.pos.z += originalBox.minZ - box.minZ;

                // The box is a fresh one from splitting, so it can be shrunk in place
                Mesh3dUtil.TileCoverage coverage = Mesh3dUtil.fitTile(box, remappedCutout);
                if (coverage == Mesh3dUtil.TileCoverage.EMPTY) {
                    continue;
                }
                // Pieces the shape fills completely look the same as a plain box tile, see placement
                tile.setCutoutInfo(coverage == Mesh3dUtil.TileCoverage.FULL ? null : remappedCutout);
            }

            tile.updateCorner();
            ret.add(tile);
        }
        return ret;
    }

    /** Whether this tile actually overlaps the other one, taking both of their shapes into account. */
    public boolean collidesWith(LittleTile other) {
        return MeshCollision.intersects(boundingBox, cutoutInfo, other.boundingBox, other.cutoutInfo);
    }

    /**
     * The parts of this tile inside the box both tiles share that the other tile's shape leaves free. This is the
     * counterpart of {@link #splitByTile}, which gives the parts outside that box. A plain box covers all of it, so
     * against one there are none.
     * <p>
     * The other tile's shape can be made of several {@link LittleTileCutoutInfo#conditions}, and it only covers what
     * all of them keep. So there is one copy for the space outside the first condition, one for the space inside the
     * first but outside the second, and so on.
     */
    public List<LittleTile> splitByShape(LittleTile other) {
        List<LittleTile> tiles = new ArrayList<>();
        LittleTileBox box = boundingBox.intersection(other.boundingBox);
        if (box == null || other.cutoutInfo == null) {
            return tiles;
        }

        List<LittleTileCutoutInfo> own = new ArrayList<>();
        if (cutoutInfo != null) {
            for (LittleTileCutoutInfo condition : movedTo(cutoutInfo, boundingBox, box).conditions()) {
                Mesh3dUtil.TileCoverage kept = Mesh3dUtil.classifyTile(box, condition);
                if (kept == Mesh3dUtil.TileCoverage.EMPTY) {
                    return tiles;
                }
                if (kept == Mesh3dUtil.TileCoverage.PARTIAL) {
                    own.add(condition);
                }
            }
        }

        List<LittleTileCutoutInfo> before = new ArrayList<>();
        for (LittleTileCutoutInfo condition : movedTo(other.cutoutInfo, other.boundingBox, box).conditions()) {
            Mesh3dUtil.TileCoverage kept = Mesh3dUtil.classifyTile(box, condition);
            if (kept == Mesh3dUtil.TileCoverage.FULL) {
                continue;
            }
            List<LittleTileCutoutInfo> conditions = new ArrayList<>(own);
            conditions.addAll(before);
            if (kept == Mesh3dUtil.TileCoverage.PARTIAL) {
                LittleTileCutoutInfo outside = new LittleTileCutoutInfo(condition);
                outside.inverted = !outside.inverted;
                conditions.add(outside);
            }
            addCutCopy(tiles, box, conditions);
            // Keeping nothing, it leaves all the rest free already
            if (kept == Mesh3dUtil.TileCoverage.EMPTY) {
                break;
            }
            before.add(condition);
        }
        return tiles;
    }

    /**
     * A copy of this tile in the box both tiles share, cut to the other tile's shape. This tile's own shape is left
     * out, so it is meant for boxes. Empty if the other tile keeps none of the shared box.
     */
    public List<LittleTile> cutTo(LittleTile other) {
        List<LittleTile> tiles = new ArrayList<>();
        LittleTileBox box = boundingBox.intersection(other.boundingBox);
        if (box == null) {
            return tiles;
        }

        List<LittleTileCutoutInfo> conditions = new ArrayList<>();
        if (other.cutoutInfo != null) {
            for (LittleTileCutoutInfo condition : movedTo(other.cutoutInfo, other.boundingBox, box).conditions()) {
                Mesh3dUtil.TileCoverage kept = Mesh3dUtil.classifyTile(box, condition);
                if (kept == Mesh3dUtil.TileCoverage.EMPTY) {
                    return tiles;
                }
                if (kept == Mesh3dUtil.TileCoverage.PARTIAL) {
                    conditions.add(condition);
                }
            }
        }
        addCutCopy(tiles, box, conditions);
        return tiles;
    }

    /** Adds a copy of this tile in the box, cut to what all the conditions keep, unless that is nothing. */
    private void addCutCopy(List<LittleTile> tiles, LittleTileBox box, List<LittleTileCutoutInfo> conditions) {
        List<LittleTileCutoutInfo> distinct = new ArrayList<>(conditions.size());
        for (LittleTileCutoutInfo condition : conditions) {
            LittleTileCutoutInfo same = null;
            for (LittleTileCutoutInfo added : distinct) {
                if (added.sameShapeAs(condition)) {
                    same = added;
                    break;
                }
            }
            if (same == null) {
                distinct.add(condition);
            } else if (same.inverted != condition.inverted) {
                // Inside and outside of the same shape at once
                return;
            }
        }
        if (distinct.size() > 1 + LittleTileCutoutInfo.MAX_FURTHER_SHAPES) {
            return;
        }

        LittleTileCutoutInfo cutout = distinct.isEmpty() ? null : LittleTileCutoutInfo.fromConditions(distinct);
        LittleTileBox fitted = box.copy();
        if (cutout != null) {
            // A thin sliver of the box left free would otherwise keep the whole box, see placement
            Mesh3dUtil.TileCoverage coverage = Mesh3dUtil.fitTile(fitted, cutout);
            if (coverage == Mesh3dUtil.TileCoverage.EMPTY) {
                return;
            }
            // Only partial conditions can't fill the box, but a plain box would look the same if they did
            if (coverage == Mesh3dUtil.TileCoverage.FULL) cutout = null;
        }
        LittleTile tile = copy();
        tile.boundingBox = fitted;
        tile.setCutoutInfo(cutout);
        tile.updateCorner();
        tiles.add(tile);
    }

    /** A copy of the cutout of a tile in box {@code from}, positioned for a tile in box {@code to}. */
    public static LittleTileCutoutInfo movedTo(LittleTileCutoutInfo cutout, LittleTileBox from, LittleTileBox to) {
        LittleTileCutoutInfo moved = new LittleTileCutoutInfo(cutout);
        moved.pos.x += from.minX - to.minX;
        moved.pos.y += from.minY - to.minY;
        moved.pos.z += from.minZ - to.minZ;
        return moved;
    }

    @Deprecated
    public static class LittleTilePosition {

        public ChunkCoordinates coord;
        public LittleTileVec position;

        public LittleTilePosition(ChunkCoordinates coord, LittleTileVec position) {
            this.coord = coord;
            this.position = position;
        }

        public LittleTilePosition(String id, NBTTagCompound nbt) {
            coord = new ChunkCoordinates(
                    nbt.getInteger(id + "coX"),
                    nbt.getInteger(id + "coY"),
                    nbt.getInteger(id + "coZ"));
            position = new LittleTileVec(id + "po", nbt);
        }

        public LittleTilePosition(NBTTagCompound nbt) {
            this("", nbt);
        }

        public void writeToNBT(String id, NBTTagCompound nbt) {
            nbt.setInteger(id + "coX", coord.posX);
            nbt.setInteger(id + "coY", coord.posY);
            nbt.setInteger(id + "coZ", coord.posZ);
            position.writeToNBT(id + "po", nbt);
        }

        public void writeToNBT(NBTTagCompound nbt) {
            writeToNBT("", nbt);
        }

        @Override
        public String toString() {
            return "coord:" + coord + "|position:" + position;
        }

        public LittleTilePosition copy() {
            return new LittleTilePosition(new ChunkCoordinates(coord), position.copy());
        }

    }

}
