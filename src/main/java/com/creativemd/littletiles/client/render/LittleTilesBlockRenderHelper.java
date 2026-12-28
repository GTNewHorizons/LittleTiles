package com.creativemd.littletiles.client.render;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.block.Block;
import net.minecraft.block.BlockAir;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.init.Blocks;
import net.minecraft.util.Vec3;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.common.util.ForgeDirection;

import org.joml.Vector2d;
import org.joml.Vector3i;
import org.lwjgl.opengl.GL11;

import com.creativemd.creativecore.client.rendering.ExtendedRenderBlocks;
import com.creativemd.creativecore.client.rendering.IFaceClipper;
import com.creativemd.creativecore.client.rendering.RenderHelper3D;
import com.creativemd.creativecore.common.utils.ColorUtils;
import com.creativemd.creativecore.common.utils.CubeObject;
import com.creativemd.creativecore.lib.Vector3d;
import com.creativemd.littletiles.LittleTiles;
import com.creativemd.littletiles.client.render.LittleTilesFaceCuller.CullingContext;
import com.creativemd.littletiles.client.util3d.Mesh3d;
import com.creativemd.littletiles.client.util3d.Mesh3dUtil;
import com.creativemd.littletiles.client.util3d.Triangle3d;
import com.creativemd.littletiles.common.utils.LittleTileCutoutInfo;
import com.creativemd.littletiles.common.utils.LittleTileGeometryCache;
import com.creativemd.littletiles.common.utils.LittleTileShapeMode;
import com.creativemd.littletiles.common.utils.LittleTilesCubeObject;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public class LittleTilesBlockRenderHelper {

    private static final ThreadLocal<ExtendedRenderBlocks> extraRendererThreadLocal = ThreadLocal.withInitial(() -> {
        ExtendedRenderBlocks renderer = new ExtendedRenderBlocks();
        renderer.blockAccess = new LittleTilesBlockAccess();
        return renderer;
    });
    /** How far preview overlays are pulled off the grid planes to prevent z-fighting, in blocks. */
    static final double Z_FIGHT_EPSILON = 0.002;

    /** @param cutoutSize in tile pixels, null to make the cutout as big as the shape */
    public static void renderShape(LittleTileShapeMode shape, double centerX, double centerY, double centerZ, Vec3 size,
            Vector3i cutoutSize, int orientation, Vector3i posCutout, Vec3 color, double alpha,
            LittleTileCutoutInfo cutoutInfo) {
        // An inverted pillar is no longer box-like, so it has to show its actual mesh
        boolean boxPreview = shape == LittleTileShapeMode.BOX
                || shape == LittleTileShapeMode.PILLAR && (cutoutInfo == null || !cutoutInfo.inverted);
        if (boxPreview) {
            // Grown slightly so a side resting on a block face sinks behind it instead of z-fighting with it.
            RenderHelper3D.renderBlock(
                    centerX,
                    centerY,
                    centerZ,
                    size.xCoord + 2 * Z_FIGHT_EPSILON,
                    size.yCoord + 2 * Z_FIGHT_EPSILON,
                    size.zCoord + 2 * Z_FIGHT_EPSILON,
                    0,
                    0,
                    0,
                    color.xCoord,
                    color.yCoord,
                    color.zCoord,
                    alpha);
        } else {
            Vector3i posSubMax = sizeInPixels(size);
            if (cutoutSize == null) {
                cutoutSize = posSubMax;
            }
            renderMesh(
                    centerX - size.xCoord / 2D,
                    centerY - size.yCoord / 2D,
                    centerZ - size.zCoord / 2D,
                    cutoutSize,
                    orientation,
                    color.xCoord,
                    color.yCoord,
                    color.zCoord,
                    alpha,
                    posCutout,
                    new Vector3i(),
                    posSubMax,
                    cutoutInfo);
        }
    }

    private static Vector3i sizeInPixels(Vec3 size) {
        return new Vector3i(
                (int) Math.round(size.xCoord * 16),
                (int) Math.round(size.yCoord * 16),
                (int) Math.round(size.zCoord * 16));
    }

    /**
     * Like {@link #renderShape}, but textured with {@code block} the way its item shows it.
     *
     * @param textureOffset where the tile sits in its own block, in blocks. The texture follows the tile, not the
     *                      position it is previewed at.
     */
    public static void renderTexturedShape(LittleTileShapeMode shape, double centerX, double centerY, double centerZ,
            Vec3 size, Vector3i cutoutSize, int orientation, Vector3i posCutout, LittleTileCutoutInfo cutoutInfo,
            Block block, int meta, int color, Vector3d textureOffset, double alpha) {
        Mesh3d mesh;
        if (shape == LittleTileShapeMode.BOX || shape == LittleTileShapeMode.PILLAR) {
            mesh = Mesh3dUtil.createBoxMesh();
            mesh.scale(new Vector3d(size.xCoord, size.yCoord, size.zCoord));
        } else {
            Vector3i posSubMax = sizeInPixels(size);
            if (cutoutSize == null) {
                cutoutSize = posSubMax;
            }
            mesh = Mesh3dUtil
                    .createMesh(cutoutInfo, cutoutSize, posCutout, new Vector3i(), posSubMax, null, 0, orientation);
        }
        mesh.translate(textureOffset);
        mesh.setTextures(block, meta);
        mesh.translate(new Vector3d(-textureOffset.x, -textureOffset.y, -textureOffset.z));

        double x = centerX - size.xCoord / 2D;
        double y = centerY - size.yCoord / 2D;
        double z = centerZ - size.zCoord / 2D;
        boolean topTintOnly = tintsTopFaceOnly(block);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
        GL11.glBegin(GL11.GL_TRIANGLES);
        for (Triangle3d triangle : mesh.getTriangles()) {
            int faceColor = topTintOnly && triangle.getFaceDirection() != ForgeDirection.UP ? ColorUtils.WHITE : color;
            GL11.glColor4ub(
                    (byte) (faceColor >> 16 & 255),
                    (byte) (faceColor >> 8 & 255),
                    (byte) (faceColor & 255),
                    (byte) (alpha * 255));
            GL11.glTexCoord2d(triangle.getTex1().x, triangle.getTex1().y);
            vertexFromCamera(x, y, z, triangle.getP1());
            GL11.glTexCoord2d(triangle.getTex2().x, triangle.getTex2().y);
            vertexFromCamera(x, y, z, triangle.getP2());
            GL11.glTexCoord2d(triangle.getTex3().x, triangle.getTex3().y);
            vertexFromCamera(x, y, z, triangle.getP3());
        }
        GL11.glEnd();
        GL11.glDisable(GL11.GL_TEXTURE_2D);
    }

    public static void renderMesh(double x, double y, double z, Vector3i cutoutSize, int orientation, double red,
            double green, double blue, double alpha, Vector3i posCutout, Vector3i posSubMin, Vector3i posSubMax,
            LittleTileCutoutInfo cutoutInfo) {
        Mesh3d mesh = Mesh3dUtil
                .createMesh(cutoutInfo, cutoutSize, posCutout, posSubMin, posSubMax, null, 0, orientation);

        GL11.glColor4d(red, green, blue, alpha);

        GL11.glBegin(GL11.GL_TRIANGLES);
        for (Triangle3d triangle : mesh.getTriangles()) {
            vertexFromCamera(x, y, z, triangle.getP1());
            vertexFromCamera(x, y, z, triangle.getP2());
            vertexFromCamera(x, y, z, triangle.getP3());
        }
        GL11.glEnd();
    }

    /**
     * Emits a mesh vertex offset by x, y, z, which are relative to the camera sitting at the origin.
     * <p>
     * A shape that is not axis-aligned cannot simply be grown like a box. Pulling each vertex towards the camera lifts
     * it off any face from every angle.
     */
    private static void vertexFromCamera(double x, double y, double z, Vector3d point) {
        double px = x + point.x;
        double py = y + point.y;
        double pz = z + point.z;
        double scale = Math.max(0, 1 - Z_FIGHT_EPSILON / Math.sqrt(px * px + py * py + pz * pz));
        GL11.glVertex3d(px * scale, py * scale, pz * scale);
    }

    /** What became of a cutout tile. */
    private enum CutoutResult {
        /** Its mesh went into the tessellator. */
        DRAWN,
        /** Every face of it is covered - nothing to draw, and the cube must not be drawn in its place either. */
        HIDDEN,
        /** It has no usable mesh, so it falls back to being drawn as a plain cube. */
        FAILED
    }

    public static int resolveRenderColor(int cubeColor, Block block, int meta) {
        if (cubeColor != ColorUtils.WHITE) return cubeColor;
        return block.getRenderColor(meta);
    }

    /**
     * Whether only the block's top face takes its render color. Vanilla leaves the dirt base of grass sides and its
     * bottom untinted; every other block tints all of its faces alike, so its color can be resolved once for a whole
     * mesh.
     */
    public static boolean tintsTopFaceOnly(Block block) {
        return block == Blocks.grass;
    }

    private static CutoutResult renderCutout(int x, int y, int z, LittleTilesCubeObject cube,
            Supplier<CullingContext> culling, IBlockAccess world) {
        // Resolved once and handed to the culler. Asking again inside would be a different question: the tile can
        // drop its mesh in between, and an empty cut result reads as HIDDEN, which would skip the cube entirely
        // instead of falling back to drawing it as a plain box.
        Mesh3d mesh = cube.geometryCache.getOrCreateSimpleMesh();
        if (mesh == null || mesh.getTriangles().isEmpty()) {
            return CutoutResult.FAILED;
        }

        List<Triangle3d> visible = LittleTilesFaceCuller.visibleCutoutTriangles(culling, cube, mesh);
        if (visible.isEmpty()) {
            return CutoutResult.HIDDEN;
        }
        renderTriangles(x, y, z, cube, visible, world);
        return CutoutResult.DRAWN;
    }

    private static void renderTriangles(int x, int y, int z, LittleTilesCubeObject cube, List<Triangle3d> triangles,
            IBlockAccess world) {
        // cut results are cached on the tile and must not be textured in place
        Mesh3d mesh = new Mesh3d(triangles).copy();
        mesh.setTextures(cube.block, cube.meta);
        Tessellator tess = Tessellator.instance;

        int brightness = cube.block.getMixedBrightnessForBlock(world, x, y, z);
        // Force brightness to 15 for blocks that emits.
        // This is a workaround to support blocks like Caelestis Lapis from extraUtils.
        // TODO: Investigate a better way to handle this (POC:
        // https://github.com/GTNewHorizons/LittleTiles/commits/refactor-brightness/)
        int emitted = cube.block.getLightValue(world, x, y, z);
        if (emitted > 0) brightness |= (15 << 4);
        tess.setBrightness(brightness);

        int color = resolveRenderColor(cube.color, cube.block, cube.meta);
        boolean topTintOnly = tintsTopFaceOnly(cube.block);

        boolean useAngelicaAmbientOcclusion = LittleTiles.angelicaCompat != null && emitted == 0;
        try {
            if (useAngelicaAmbientOcclusion) {
                LittleTiles.angelicaCompat.beginAmbientOcclusion(tess);
            }

            // the mesh is relative to its block, so the block position is added on the way out
            for (Triangle3d triangle : mesh.getTriangles()) {
                Vector3d p1 = triangle.getP1();
                Vector3d p2 = triangle.getP2();
                Vector3d p3 = triangle.getP3();
                Vector2d tex1 = triangle.getTex1();
                Vector2d tex2 = triangle.getTex2();
                Vector2d tex3 = triangle.getTex3();
                tess.setColorOpaque_I(
                        topTintOnly && triangle.getFaceDirection() != ForgeDirection.UP ? ColorUtils.WHITE : color);
                tess.addVertexWithUV(x + p1.x, y + p1.y, z + p1.z, tex1.x, tex1.y);
                tess.addVertexWithUV(x + p2.x, y + p2.y, z + p2.z, tex2.x, tex2.y);
                tess.addVertexWithUV(x + p3.x, y + p3.y, z + p3.z, tex3.x, tex3.y);
                tess.addVertexWithUV(x + p3.x, y + p3.y, z + p3.z, tex3.x, tex3.y);
            }
        } finally {
            if (useAngelicaAmbientOcclusion) {
                LittleTiles.angelicaCompat.endAmbientOcclusion(tess);
            }
        }
    }

    /**
     * Gathers the geometry to cull against on first use, at most once per render.
     * <p>
     * Preparing it reaches into the six neighbouring tile entities, which is not worth doing when every cube of this
     * one is already served from its cached cut result. Deciding that up front is not safe though: a cache can be
     * invalidated between the decision and the calculation, and the calculation would then run without the geometry it
     * needs. Leaving it to the culler means the context is prepared exactly when something is really recomputed.
     * <p>
     * Confined to a single {@link #renderCubes} call on one thread, so it needs no synchronization of its own.
     */
    private static final class LazyCullingContext implements Supplier<CullingContext> {

        private final IBlockAccess world;
        private final List<LittleTilesCubeObject> cubes;
        private final int x;
        private final int y;
        private final int z;
        private CullingContext context;

        private LazyCullingContext(IBlockAccess world, List<LittleTilesCubeObject> cubes, int x, int y, int z) {
            this.world = world;
            this.cubes = cubes;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        @Override
        public CullingContext get() {
            if (context == null) {
                context = LittleTilesFaceCuller.prepareCulling(world, cubes, x, y, z);
            }
            return context;
        }
    }

    /**
     * Whether no two cubes share a geometry cache. A cache holds a single culling result, so two cubes sharing one
     * would overwrite each other's - and a cutout cube overwriting a box cube's result would also swap which of the two
     * culling paths the cached value came from. Every tile currently renders as exactly one cube, which is what keeps
     * this true.
     */
    private static boolean haveDistinctGeometryCaches(List<LittleTilesCubeObject> cubes) {
        for (int i = 0; i < cubes.size(); i++) {
            LittleTileGeometryCache cache = cubes.get(i).geometryCache;
            if (cache == null) {
                continue;
            }
            for (int j = i + 1; j < cubes.size(); j++) {
                if (cubes.get(j).geometryCache == cache) {
                    return false;
                }
            }
        }
        return true;
    }

    public static boolean renderCubes(IBlockAccess world, ArrayList<LittleTilesCubeObject> cubes, int x, int y, int z,
            Block block, RenderBlocks renderer, ForgeDirection direction) {
        assert haveDistinctGeometryCaches(cubes) : "Two cubes share one geometry cache, their culling results collide";

        final ExtendedRenderBlocks extraRenderer = extraRendererThreadLocal.get();
        extraRenderer.updateRenderer(renderer);

        final LittleTilesBlockAccess fake = (LittleTilesBlockAccess) extraRenderer.blockAccess;
        fake.setWorld(renderer.blockAccess, x, y, z);

        int pass = ForgeHooksClient.getWorldRenderPass();
        boolean rendered = false;

        IFaceClipper[] coverage = LittleTilesFaceCuller.computeCoverage(world, cubes, x, y, z);
        LazyCullingContext cullingContext = new LazyCullingContext(world, cubes, x, y, z);

        try {
            for (int i = 0; i < cubes.size(); i++) {
                final LittleTilesCubeObject cube = cubes.get(i);

                if (cube.block == null || cube.meta == -1) {
                    continue;
                }
                if (!cube.block.canRenderInPass(pass)) {
                    continue;
                }

                fake.setCube(cube);
                if (LittleTiles.angelicaCompat != null) {
                    LittleTiles.angelicaCompat.setShaderMaterialOverride(cube.block, cube.meta);
                }

                if (cube.cutoutInfo != null) {
                    CutoutResult result = renderCutout(x, y, z, cube, cullingContext, fake);
                    if (result == CutoutResult.DRAWN) {
                        rendered = true;
                        continue;
                    }
                    if (result == CutoutResult.HIDDEN) {
                        continue;
                    }
                    // For buggy meshes, render the default cube
                }

                // sides a mesh cuts into cannot be drawn as rectangles, the culler hands them back as triangles
                List<Triangle3d> boxTriangles = Collections.emptyList();
                if (cube.cutoutInfo == null && coverage[i] instanceof FaceClipper) {
                    FaceClipper clipper = (FaceClipper) coverage[i];
                    boxTriangles = LittleTilesFaceCuller.visibleBoxTriangles(cullingContext, cube, clipper);
                }
                extraRenderer.clearOverrideBlockTexture();
                extraRenderer.setRenderBounds(cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ);
                extraRenderer.meta = cube.meta;
                extraRenderer.color = cube.color;
                extraRenderer.faceClipper = coverage[i];
                extraRenderer.lockBlockBounds = true;
                extraRenderer.field_152631_f = true;
                extraRenderer.renderAllFaces = true;

                try {
                    // blocks like GT's sheetmetal render in passes where they draw nothing, take their word
                    rendered |= extraRenderer.renderBlockByRenderType(cube.block, x, y, z);
                } finally {
                    extraRenderer.renderAllFaces = false;
                    extraRenderer.field_152631_f = false;
                    extraRenderer.lockBlockBounds = false;
                    extraRenderer.color = ColorUtils.WHITE;
                }

                if (!boxTriangles.isEmpty()) {
                    rendered = true;
                    renderTriangles(x, y, z, cube, boxTriangles, fake);
                }
            }
        } finally {
            extraRenderer.faceClipper = null;
            fake.reset();
            if (LittleTiles.angelicaCompat != null) {
                LittleTiles.angelicaCompat.resetShaderMaterialOverride();
            }
        }
        return rendered;
    }

    public static void renderInventoryCubes(RenderBlocks renderer, ArrayList<CubeObject> cubes, Block parBlock,
            int meta) {
        Tessellator tesselator = Tessellator.instance;
        for (int i = 0; i < cubes.size(); i++) {
            final CubeObject cube = cubes.get(i);
            int metadata = 0;
            if (cube.meta != -1) metadata = cube.meta;
            Block block = parBlock;
            if (block == null) block = Blocks.stone;
            if (block instanceof BlockAir) block = Blocks.stone;
            renderer.setRenderBounds(cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ);
            if (cube.block != null && !(cube.block instanceof BlockAir)) {
                block = cube.block;
                meta = 0;
            }
            int color = resolveRenderColor(cube.color, block, metadata);
            boolean topTintOnly = tintsTopFaceOnly(block);
            setGlColor(color, false);

            if (cube instanceof LittleTilesCubeObject) {
                LittleTilesCubeObject littleCube = (LittleTilesCubeObject) cube;
                Mesh3d mesh = littleCube.geometryCache == null ? null
                        : littleCube.geometryCache.getOrCreateSimpleMesh();
                if (mesh != null) {
                    mesh = mesh.copy();
                    // Recipe meshes retain their multi-block position (for example, x = 1..2 for a tile in the
                    // second block). Texture projection expects block-local coordinates; feeding those recipe-space
                    // values to IIcon interpolation samples beyond the icon and into unrelated atlas sprites.
                    Vector3d textureOffset = new Vector3d(
                            Math.floor(cube.minX),
                            Math.floor(cube.minY),
                            Math.floor(cube.minZ));
                    mesh.translate(new Vector3d(-textureOffset.x, -textureOffset.y, -textureOffset.z));
                    mesh.setTextures(block, metadata);
                    mesh.translate(textureOffset);
                    boolean lightingWasEnabled = GL11.glIsEnabled(GL11.GL_LIGHTING);
                    GL11.glDisable(GL11.GL_LIGHTING);
                    GL11.glTranslatef(-0.5F, -0.5F, -0.5F);
                    GL11.glBegin(GL11.GL_TRIANGLES);
                    for (Triangle3d triangle : mesh.getTriangles()) {
                        if (topTintOnly) setGlColor(color, triangle.getFaceDirection() != ForgeDirection.UP);
                        GL11.glTexCoord2d(triangle.getTex1().x, triangle.getTex1().y);
                        GL11.glVertex3d(triangle.getP1().x, triangle.getP1().y, triangle.getP1().z);
                        GL11.glTexCoord2d(triangle.getTex2().x, triangle.getTex2().y);
                        GL11.glVertex3d(triangle.getP2().x, triangle.getP2().y, triangle.getP2().z);
                        GL11.glTexCoord2d(triangle.getTex3().x, triangle.getTex3().y);
                        GL11.glVertex3d(triangle.getP3().x, triangle.getP3().y, triangle.getP3().z);
                    }
                    GL11.glEnd();
                    GL11.glTranslatef(0.5F, 0.5F, 0.5F);
                    if (lightingWasEnabled) {
                        GL11.glEnable(GL11.GL_LIGHTING);
                    }
                    continue;
                }
            }

            GL11.glTranslatef(-0.5F, -0.5F, -0.5F);
            if (topTintOnly) setGlColor(color, true);
            tesselator.startDrawingQuads();
            tesselator.setNormal(0.0F, -1.0F, 0.0F);
            renderer.renderFaceYNeg(block, 0.0D, 0.0D, 0.0D, block.getIcon(0, metadata));
            tesselator.draw();
            if (topTintOnly) setGlColor(color, false);
            tesselator.startDrawingQuads();
            tesselator.setNormal(0.0F, 1.0F, 0.0F);
            renderer.renderFaceYPos(block, 0.0D, 0.0D, 0.0D, block.getIcon(1, metadata));
            tesselator.draw();
            if (topTintOnly) setGlColor(color, true);
            tesselator.startDrawingQuads();
            tesselator.setNormal(0.0F, 0.0F, -1.0F);
            renderer.renderFaceZNeg(block, 0.0D, 0.0D, 0.0D, block.getIcon(2, metadata));
            tesselator.draw();
            tesselator.startDrawingQuads();
            tesselator.setNormal(0.0F, 0.0F, 1.0F);
            renderer.renderFaceZPos(block, 0.0D, 0.0D, 0.0D, block.getIcon(3, metadata));
            tesselator.draw();
            tesselator.startDrawingQuads();
            tesselator.setNormal(-1.0F, 0.0F, 0.0F);
            renderer.renderFaceXNeg(block, 0.0D, 0.0D, 0.0D, block.getIcon(4, metadata));
            tesselator.draw();
            tesselator.startDrawingQuads();
            tesselator.setNormal(1.0F, 0.0F, 0.0F);
            renderer.renderFaceXPos(block, 0.0D, 0.0D, 0.0D, block.getIcon(5, metadata));
            tesselator.draw();
            GL11.glTranslatef(0.5F, 0.5F, 0.5F);
        }
    }

    /** Sets {@code color}, or white instead when the face being drawn does not take the tint. */
    public static void setGlColor(int color, boolean untinted) {
        if (untinted) color = ColorUtils.WHITE;
        GL11.glColor4ub((byte) (color >> 16 & 255), (byte) (color >> 8 & 255), (byte) (color & 255), (byte) 255);
    }

}
