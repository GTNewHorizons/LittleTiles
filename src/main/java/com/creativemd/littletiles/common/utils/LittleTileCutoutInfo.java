package com.creativemd.littletiles.common.utils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.common.util.ForgeDirection;

import org.joml.Vector3i;

import com.creativemd.littletiles.client.util3d.Mesh3dUtil;
import com.creativemd.littletiles.client.util3d.OrientationMapper;
import com.creativemd.littletiles.common.utils.small.LittleTileBox;

public class LittleTileCutoutInfo {

    /** At most this many {@link #furtherShapes}, so that a tile stays cheap to cut, and so do cutouts from clients. */
    public static final int MAX_FURTHER_SHAPES = 16;

    public LittleTileShapeMode type;
    public Vector3i size;
    public Vector3i pos;
    public int orientation;
    public ForgeDirection faceStart = ForgeDirection.UNKNOWN;
    public ForgeDirection faceEnd = ForgeDirection.UNKNOWN;
    public int thickness;
    public boolean negX, negY, negZ;
    /**
     * The 8 corners of a {@link LittleTileShapeMode#DEFORMED_BOX}, relative to the tile box's min corner and indexed as
     * described by <code>Mesh3dUtil.DEFORMED_BOX_CORNER_COUNT</code>. Null for every other shape.
     */
    public Vector3i[] corners;
    /**
     * Whether the tile is the anti mesh of its shape: everything inside the tile box the shape itself does not cover.
     * {@link LittleTilePlaceMode#ANTI_FILL} creates these to fill against existing shapes.
     */
    public boolean inverted;
    /**
     * Further shapes the tile is cut by: like its own shape, each keeps what lies within it, or what lies outside it if
     * it is {@link #inverted}, so the tile is what all of its {@link #conditions} keep. Anti fill against several
     * shapes, or against tiles cut by several, needs them. Their {@link #pos} is relative to this one's, so moving this
     * cutout moves them along. They have no further shapes of their own.
     */
    public final List<LittleTileCutoutInfo> furtherShapes = new ArrayList<>();

    public LittleTileCutoutInfo() {
        size = new Vector3i();
    }

    public LittleTileCutoutInfo(LittleTileCutoutInfo other) {
        type = other.type;
        size = new Vector3i(other.size);
        pos = new Vector3i(other.pos);
        orientation = other.orientation;
        thickness = other.thickness;
        faceStart = other.faceStart;
        faceEnd = other.faceEnd;
        negX = other.negX;
        negY = other.negY;
        negZ = other.negZ;
        corners = copyCorners(other.corners);
        inverted = other.inverted;
        for (LittleTileCutoutInfo shape : other.furtherShapes) {
            furtherShapes.add(new LittleTileCutoutInfo(shape));
        }
    }

    /**
     * Its own shape and then the {@link #furtherShapes}, each positioned relative to the tile box like this one and
     * without further shapes: the tile is what all of them keep, each its inside, or its outside if it is
     * {@link #inverted}.
     */
    public List<LittleTileCutoutInfo> conditions() {
        List<LittleTileCutoutInfo> conditions = new ArrayList<>(1 + furtherShapes.size());
        LittleTileCutoutInfo own = new LittleTileCutoutInfo(this);
        own.furtherShapes.clear();
        conditions.add(own);
        for (LittleTileCutoutInfo shape : furtherShapes) {
            LittleTileCutoutInfo further = new LittleTileCutoutInfo(shape);
            further.pos.add(pos);
            conditions.add(further);
        }
        return conditions;
    }

    /** The cutout keeping what all the {@link #conditions} keep, the first one its own shape. */
    public static LittleTileCutoutInfo fromConditions(List<LittleTileCutoutInfo> conditions) {
        LittleTileCutoutInfo cutout = new LittleTileCutoutInfo(conditions.get(0));
        for (int i = 1; i < conditions.size(); i++) {
            LittleTileCutoutInfo further = new LittleTileCutoutInfo(conditions.get(i));
            further.pos.sub(cutout.pos);
            cutout.furtherShapes.add(further);
        }
        return cutout;
    }

    /** Whether both are the very same shape in the very same place, whichever side of it they keep. */
    public boolean sameShapeAs(LittleTileCutoutInfo other) {
        return type == other.type && size.equals(other.size)
                && pos.equals(other.pos)
                && orientation == other.orientation
                && thickness == other.thickness
                && faceStart == other.faceStart
                && faceEnd == other.faceEnd
                && negX == other.negX
                && negY == other.negY
                && negZ == other.negZ
                && Arrays.equals(corners, other.corners);
    }

    /**
     * Whether both cut a tile the very same way, null being a plain box. Tiles in a block can share their min corner
     * and still differ by this, but not both, as they would overlap otherwise.
     */
    public static boolean sameCutout(LittleTileCutoutInfo a, LittleTileCutoutInfo b) {
        if (a == null || b == null) return a == b;
        if (!a.sameShapeAs(b) || a.inverted != b.inverted || a.furtherShapes.size() != b.furtherShapes.size())
            return false;
        for (int i = 0; i < a.furtherShapes.size(); i++) {
            if (!sameCutout(a.furtherShapes.get(i), b.furtherShapes.get(i))) return false;
        }
        return true;
    }

    /** The same shape in the same place, keeping the same side of it, with the same further shapes. */
    @Override
    public boolean equals(Object object) {
        return object instanceof LittleTileCutoutInfo other && sameCutout(this, other);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                type,
                size,
                pos,
                orientation,
                thickness,
                faceStart,
                faceEnd,
                negX,
                negY,
                negZ,
                Arrays.hashCode(corners),
                inverted,
                furtherShapes);
    }

    public static Vector3i[] copyCorners(Vector3i[] corners) {
        if (corners == null) {
            return null;
        }
        Vector3i[] copy = new Vector3i[corners.length];
        for (int i = 0; i < corners.length; i++) {
            copy[i] = new Vector3i(corners[i]);
        }
        return copy;
    }

    public static LittleTileCutoutInfo fromDeformedCorners(LittleTileBox box, Vector3i[] corners) {
        LittleTileCutoutInfo info = new LittleTileCutoutInfo();
        info.type = LittleTileShapeMode.DEFORMED_BOX;
        info.size = new Vector3i(box.maxX - box.minX, box.maxY - box.minY, box.maxZ - box.minZ);
        info.pos = new Vector3i();
        info.orientation = 0;
        info.corners = new Vector3i[corners.length];
        for (int i = 0; i < corners.length; i++) {
            info.corners[i] = new Vector3i(corners[i].x - box.minX, corners[i].y - box.minY, corners[i].z - box.minZ);
        }
        return info;
    }

    public static LittleTileCutoutInfo fromItemStack(ItemStack stack, LittleTileBlockPos start,
            LittleTileBlockPos end) {
        LittleToolHandler handler = new LittleToolHandler(stack);
        LittleTileShapeMode shape = handler.getShape();

        // A deformed box is built from the corners the player dragged, not from a start/end pair.
        if (shape == LittleTileShapeMode.BOX || shape == LittleTileShapeMode.DEFORMED_BOX) {
            return null;
        }

        LittleTileCutoutInfo info = new LittleTileCutoutInfo();
        info.type = shape;

        LittleTileBlockPos.Subtraction subtract = end.subtract(stack, start);
        info.size = new Vector3i(subtract.x, subtract.y, subtract.z);
        info.pos = new Vector3i();
        info.orientation = handler.getOrientation();
        LittleTileBlockPos.Comparison compare = end.compareTo(start);
        info.negX = !compare.biggerOrEqualX;
        info.negY = !compare.biggerOrEqualY;
        info.negZ = !compare.biggerOrEqualZ;
        info.thickness = 4;
        info.faceStart = start.getSide();
        info.faceEnd = end.getSide();

        if (shape == LittleTileShapeMode.PILLAR) {
            int differentAxis = 0;
            if (info.size.x > info.thickness) differentAxis++;
            if (info.size.y > info.thickness) differentAxis++;
            if (info.size.z > info.thickness) differentAxis++;

            // Prevent degenerate walls
            if (differentAxis <= 1 || info.faceStart == info.faceEnd) return null;
            info.orientation = 0;
        }

        return info;
    }

    public static LittleTileCutoutInfo loadFromNBT(NBTTagCompound nbt) {
        return loadFromNBT(nbt, true);
    }

    /** @param withFurtherShapes false for a further shape, which has none of its own */
    private static LittleTileCutoutInfo loadFromNBT(NBTTagCompound nbt, boolean withFurtherShapes) {
        if (nbt == null || !nbt.hasKey("cutoutType")) {
            return null;
        }
        LittleTileCutoutInfo cutoutInfo = new LittleTileCutoutInfo();
        int type = nbt.getByte("cutoutType");

        LittleTileShapeMode[] mode = LittleTileShapeMode.values();
        if (type < 0 || type >= mode.length) return null;

        cutoutInfo.type = mode[type];
        // Only the chisel selects with it, a tile never has it as its shape
        if (cutoutInfo.type.selectsTiles()) return null;
        cutoutInfo.size.x = nbt.getInteger("cutoutSizeX");
        cutoutInfo.size.y = nbt.getInteger("cutoutSizeY");
        cutoutInfo.size.z = nbt.getInteger("cutoutSizeZ");
        int cutoutPosX = nbt.getInteger("cutoutPosX");
        int cutoutPosY = nbt.getInteger("cutoutPosY");
        int cutoutPosZ = nbt.getInteger("cutoutPosZ");
        cutoutInfo.pos = new Vector3i(cutoutPosX, cutoutPosY, cutoutPosZ);
        cutoutInfo.orientation = nbt.getByte("cutoutOrientation");
        cutoutInfo.thickness = nbt.getByte("cutoutThickness");

        if (cutoutInfo.orientation < 0 || cutoutInfo.orientation >= OrientationMapper.NUM_ORIENTATIONS) return null;

        ForgeDirection[] directions = ForgeDirection.values();
        int faceStart = nbt.getByte("cutoutFaceStart");
        int faceEnd = nbt.getByte("cutoutFaceEnd");

        if (faceStart < 0 || faceStart >= directions.length || faceEnd < 0 || faceEnd >= directions.length) {
            return null;
        }

        cutoutInfo.faceStart = directions[faceStart];
        cutoutInfo.faceEnd = directions[faceEnd];
        cutoutInfo.negX = nbt.getBoolean("cutoutNegX");
        cutoutInfo.negY = nbt.getBoolean("cutoutNegY");
        cutoutInfo.negZ = nbt.getBoolean("cutoutNegZ");
        cutoutInfo.inverted = nbt.getBoolean("cutoutInverted");
        NBTTagList furtherShapes = nbt.getTagList("cutoutFurtherShapes", Constants.NBT.TAG_COMPOUND);
        if (furtherShapes.tagCount() > (withFurtherShapes ? MAX_FURTHER_SHAPES : 0)) return null;
        for (int i = 0; i < furtherShapes.tagCount(); i++) {
            LittleTileCutoutInfo shape = loadFromNBT(furtherShapes.getCompoundTagAt(i), false);
            if (shape == null) return null;
            cutoutInfo.furtherShapes.add(shape);
        }
        if (cutoutInfo.type == LittleTileShapeMode.DEFORMED_BOX) {
            cutoutInfo.corners = new Vector3i[Mesh3dUtil.DEFORMED_BOX_CORNER_COUNT];
            for (int i = 0; i < cutoutInfo.corners.length; i++) {
                cutoutInfo.corners[i] = readVec(nbt, "cutoutCorner" + i);
            }
        }
        return cutoutInfo;
    }

    private static Vector3i readVec(NBTTagCompound nbt, String key) {
        return new Vector3i(nbt.getInteger(key + "X"), nbt.getInteger(key + "Y"), nbt.getInteger(key + "Z"));
    }

    private static void writeVec(NBTTagCompound nbt, String key, Vector3i vec) {
        nbt.setInteger(key + "X", vec.x);
        nbt.setInteger(key + "Y", vec.y);
        nbt.setInteger(key + "Z", vec.z);
    }

    public void writeToNBT(NBTTagCompound nbt) {
        nbt.setByte("cutoutType", (byte) type.ordinal());
        nbt.setInteger("cutoutSizeX", size.x);
        nbt.setInteger("cutoutSizeY", size.y);
        nbt.setInteger("cutoutSizeZ", size.z);
        nbt.setInteger("cutoutPosX", pos.x);
        nbt.setInteger("cutoutPosY", pos.y);
        nbt.setInteger("cutoutPosZ", pos.z);
        nbt.setByte("cutoutOrientation", (byte) orientation);
        if (type == LittleTileShapeMode.PILLAR) {
            nbt.setByte("cutoutThickness", (byte) thickness);
            nbt.setByte("cutoutFaceStart", (byte) faceStart.ordinal());
            nbt.setByte("cutoutFaceEnd", (byte) faceEnd.ordinal());
            nbt.setBoolean("cutoutNegX", negX);
            nbt.setBoolean("cutoutNegY", negY);
            nbt.setBoolean("cutoutNegZ", negZ);
        }
        if (type == LittleTileShapeMode.DEFORMED_BOX && corners != null) {
            for (int i = 0; i < corners.length; i++) {
                writeVec(nbt, "cutoutCorner" + i, corners[i]);
            }
        }
        if (inverted) {
            nbt.setBoolean("cutoutInverted", true);
        }
        if (!furtherShapes.isEmpty()) {
            NBTTagList list = new NBTTagList();
            for (LittleTileCutoutInfo shape : furtherShapes) {
                NBTTagCompound tag = new NBTTagCompound();
                shape.writeToNBT(tag);
                list.appendTag(tag);
            }
            nbt.setTag("cutoutFurtherShapes", list);
        }
    }
}
