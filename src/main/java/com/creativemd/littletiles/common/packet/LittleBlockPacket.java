package com.creativemd.littletiles.common.packet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S23PacketBlockChange;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import com.creativemd.creativecore.common.packet.CreativeCorePacket;
import com.creativemd.creativecore.common.utils.ColorUtils;
import com.creativemd.creativecore.common.utils.WorldUtils;
import com.creativemd.littletiles.LittleTiles;
import com.creativemd.littletiles.common.blocks.BlockTile;
import com.creativemd.littletiles.common.items.ItemColorTube;
import com.creativemd.littletiles.common.items.ItemRecipe;
import com.creativemd.littletiles.common.items.ItemTileContainer;
import com.creativemd.littletiles.common.placement.LittleTileChangeRecorder;
import com.creativemd.littletiles.common.placement.LittleTilePlacementPlan;
import com.creativemd.littletiles.common.placement.LittleTilesPlacementHistory;
import com.creativemd.littletiles.common.structure.LittleDoor;
import com.creativemd.littletiles.common.tileentity.TileEntityLittleTiles;
import com.creativemd.littletiles.common.utils.LittleTile;
import com.creativemd.littletiles.common.utils.LittleTileBlock;
import com.creativemd.littletiles.common.utils.LittleTileBlockColored;
import com.creativemd.littletiles.common.utils.small.LittleTileBox;

import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;

public class LittleBlockPacket extends CreativeCorePacket {

    /** DESTROY: the client harvested every tile of the block, see {@link BlockTile#takesEntireBlock}. */
    public static final String ENTIRE_BLOCK = "entireBlock";

    public int x;
    public int y;
    public int z;
    public Vec3 pos;
    public Vec3 look;
    public Action action;
    public NBTTagCompound nbt;

    public enum Action {

        ACTIVATE,
        DESTROY,
        SAW,
        COLOR,
        SPLIT,
        TOGGLE_COLLISION,
        TOGGLE_CONNECTION,
        RECIPE_PICK;

        public static Action get(int ordinal) {
            if (ordinal >= 0 && ordinal < values().length) return values()[ordinal];
            return ACTIVATE;
        }
    }

    public LittleBlockPacket() {

    }

    public LittleBlockPacket(int x, int y, int z, EntityPlayer player, Action action) {
        this(x, y, z, player, action, new NBTTagCompound());
    }

    public LittleBlockPacket(int x, int y, int z, EntityPlayer player, Action action, NBTTagCompound nbt) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.action = action;
        this.pos = player.getPosition(1);
        double d0 = player.capabilities.isCreativeMode ? 5.0F : 4.5F;
        Vec3 look = player.getLook(1.0F);
        this.look = pos.addVector(look.xCoord * d0, look.yCoord * d0, look.zCoord * d0);
        this.nbt = nbt;
    }

    @Override
    public void writeBytes(ByteBuf buf) {
        buf.writeInt(x);
        buf.writeInt(y);
        buf.writeInt(z);
        writeVec3(pos, buf);
        writeVec3(look, buf);
        buf.writeInt(action.ordinal());
        writeNBT(buf, nbt);
    }

    @Override
    public void readBytes(ByteBuf buf) {
        x = buf.readInt();
        y = buf.readInt();
        z = buf.readInt();
        pos = readVec3(buf);
        look = readVec3(buf);
        action = Action.get(buf.readInt());
        nbt = readNBT(buf);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void executeClient(EntityPlayer player) {

    }

    @Override
    public void executeServer(EntityPlayer player) {
        if (!isInReach((EntityPlayerMP) player)) return;
        TileEntity tileEntity = player.worldObj.getTileEntity(x, y, z);
        if (tileEntity instanceof TileEntityLittleTiles) {
            TileEntityLittleTiles littleEntity = (TileEntityLittleTiles) tileEntity;
            MovingObjectPosition moving = littleEntity.getMoving(pos, look);
            LittleTile tile = TileEntityLittleTiles.getHitTile(moving);
            if (tile != null) {
                if (!mayRightClick(player, moving.sideHit)) {
                    // The client already swung the door on its own
                    if (action == Action.ACTIVATE && tile.isLoaded() && tile.structure instanceof LittleDoor door)
                        door.resendSwing(player.worldObj);
                    return;
                }
                switch (action) {
                    case ACTIVATE:
                        if (tile.onBlockActivated(
                                player.worldObj,
                                x,
                                y,
                                z,
                                player,
                                moving.sideHit,
                                (float) moving.hitVec.xCoord,
                                (float) moving.hitVec.yCoord,
                                (float) moving.hitVec.zCoord))
                            BlockTile.cancelNext = true;
                        break;
                    case DESTROY:
                        // The client removes the tile on its own, so this is the only place the server
                        // can refuse, as it would a vanilla block break: claims, other protection, or a
                        // WorldEdit wand. A refused break resends the block to the client.
                        if (!(player instanceof EntityPlayerMP playerMP)) break;
                        if (!player.worldObj.canMineBlock(player, x, y, z)) {
                            player.worldObj.markBlockForUpdate(x, y, z);
                            break;
                        }
                        if (ForgeHooks.onBlockBreakEvent(
                                player.worldObj,
                                playerMP.theItemInWorldManager.getGameType(),
                                playerMP,
                                x,
                                y,
                                z).isCanceled())
                            break;
                        boolean entireBlock = nbt.getBoolean(ENTIRE_BLOCK) && BlockTile.takesEntireBlock(player, tile);
                        // Breaking the entire block leaves structures alone, so only a single tile can reach
                        // further.
                        if (!entireBlock && !mayBreakWholeStructure(playerMP, tile, x, y, z)) break;
                        boolean creative = player.capabilities.isCreativeMode;
                        LittleTileChangeRecorder recorder = new LittleTileChangeRecorder(player.worldObj);
                        if (creative) recorder.watch(littleEntity.getCoord());
                        if (entireBlock) {
                            List<LittleTile> tiles = BlockTile.selectEntireBlock(littleEntity);
                            if (!creative && !BlockTile.fitsOneItem(tiles)) {
                                BlockTile.tellTooManyTiles(player);
                                // A client with a higher limit already removed the tiles, so they are sent back.
                                player.worldObj.markBlockForUpdate(x, y, z);
                                break;
                            }
                            // The item is made before the tiles leave the block they are saved from
                            ItemStack drop = creative ? null : BlockTile.getEntireBlockDrop(player.worldObj, tiles);
                            littleEntity.removeTiles(tiles);
                            if (drop != null) WorldUtils.dropItem(player.worldObj, drop, x, y, z);
                        } else {
                            tile.destroy();
                            // littleEntity.removeTile(tile);
                            if (!creative) WorldUtils.dropItem(player.worldObj, tile.getDrops(), x, y, z);
                        }
                        littleEntity.update();
                        if (creative) LittleTilesPlacementHistory.recordAction(
                                player,
                                new LittleTilesPlacementHistory.PlacementAction(
                                        player.worldObj.provider.dimensionId,
                                        recorder.finish().createPlan()));
                        break;
                    case SAW:
                        ForgeDirection direction = ForgeDirection.getOrientation(nbt.getInteger("side"));
                        if (tile instanceof LittleTileBlock tileBlock && tile.canSawResizeTile(direction, player)) {
                            LittleTileBox box;
                            if (player.isSneaking()) box = tile.boundingBox.shrink(direction);
                            else box = tile.boundingBox.expand(direction);

                            if (box.isBoxInsideBlock() && box.isValidBox()
                                    && littleEntity.isSpaceForLittleTile(box.getBox(), tile)) {
                                float ammount = tile.boundingBox.getSize().getPercentVolume()
                                        - box.getSize().getPercentVolume();
                                boolean success = false;
                                if (player.isSneaking()) {
                                    if (ItemTileContainer.addBlock(player, tileBlock.block, tileBlock.meta, ammount))
                                        success = true;
                                } else {
                                    if (ItemTileContainer.drainBlock(player, tileBlock.block, tileBlock.meta, -ammount))
                                        success = true;
                                }

                                if (player.capabilities.isCreativeMode || success) {
                                    tile.boundingBox = box;
                                    tile.updateCorner();
                                    littleEntity.update();
                                }
                            }
                        }
                        break;
                    case COLOR:
                        if (tile.getClass() == LittleTileBlock.class || tile instanceof LittleTileBlockColored) {
                            int color = ItemColorTube.getColor(player.getCurrentEquippedItem());
                            LittleTile currentTile = tile;

                            int index = littleEntity.getTiles().indexOf(currentTile);
                            if (player.isSneaking()) {
                                color = ColorUtils.WHITE;
                                if (currentTile instanceof LittleTileBlockColored)
                                    color = ((LittleTileBlockColored) currentTile).color;
                                ItemColorTube.setColor(player.getCurrentEquippedItem(), color);
                            } else {

                                LittleTile newTile = LittleTileBlockColored
                                        .setColor((LittleTileBlock) currentTile, color);

                                if (newTile != null) littleEntity.getTiles().set(index, newTile);
                                littleEntity.update();
                            }
                        }
                        break;
                    case SPLIT:
                        TileEntityLittleTiles te = (TileEntityLittleTiles) tileEntity;
                        ArrayList<LittleTile> newTiles = new ArrayList<>();
                        if ((tile.getClass() == LittleTileBlock.class || tile instanceof LittleTileBlockColored)
                                && tile.structure == null) {
                            LittleTile oldTile = tile;
                            LittleTileBox box = oldTile.boundingBox;
                            if (box != null) {
                                for (int littleX = box.minX; littleX < box.maxX; littleX++) {
                                    for (int littleY = box.minY; littleY < box.maxY; littleY++) {
                                        for (int littleZ = box.minZ; littleZ < box.maxZ; littleZ++) {
                                            tile = oldTile.copy();
                                            tile.boundingBox = new LittleTileBox(
                                                    littleX,
                                                    littleY,
                                                    littleZ,
                                                    littleX + 1,
                                                    littleY + 1,
                                                    littleZ + 1);
                                            tile.updateCorner();
                                            tile.te = te;
                                            newTiles.add(tile);
                                        }
                                    }
                                }
                            }

                            if (LittleTiles.maxNewTiles >= newTiles.size() - 1) {
                                te.removeTile(oldTile, false);
                                te.addTiles(newTiles);
                                te.update();
                            } else {
                                player.addChatComponentMessage(
                                        new ChatComponentText("Too much new tiles! Limit=" + LittleTiles.maxNewTiles));
                            }
                        }
                        break;
                    case RECIPE_PICK:
                        // A structure tile picks the whole structure, like the creative pick
                        if (tile.isStructureBlock) {
                            if (tile.isLoaded()) ItemRecipe
                                    .pickStructure(player, player.getHeldItem(), tile.structure.getStructureDrop());
                            break;
                        }
                        boolean pickBlock = nbt.getBoolean(ENTIRE_BLOCK) && BlockTile.takesEntireBlock(player, tile);
                        List<LittleTile> picked = pickBlock ? BlockTile.selectEntireBlock(littleEntity)
                                : Collections.singletonList(tile);
                        ItemRecipe.pickTiles(player, player.getHeldItem(), picked);
                        break;
                    case TOGGLE_COLLISION:
                        tile.disableCollision = !tile.disableCollision;
                        littleEntity.update();
                        player.addChatComponentMessage(
                                new ChatComponentTranslation(
                                        tile.disableCollision ? "message.littletiles.tile_collision.disabled"
                                                : "message.littletiles.tile_collision.enabled"));
                        break;
                    case TOGGLE_CONNECTION:
                        if (!player.capabilities.isCreativeMode) break;
                        tile.disableConnection = !tile.disableConnection;
                        littleEntity.update();
                        player.addChatComponentMessage(
                                new ChatComponentTranslation(
                                        tile.disableConnection ? "message.littletiles.tile_connection.disabled"
                                                : "message.littletiles.tile_connection.enabled"));
                        break;
                }
            }
        }
    }

    /** The same reach vanilla allows for breaking a block. */
    private boolean isInReach(EntityPlayerMP player) {
        double reach = player.theItemInWorldManager.getBlockReachDistance() + 1;
        // Vanilla measures from 1.5 blocks above the feet
        return player.getDistanceSq(x + 0.5, y + 0.5 - 1.5, z + 0.5) <= reach * reach;
    }

    /** The item an action is done with, null if it needs none. */
    private Item getTool() {
        return switch (action) {
            case SAW -> LittleTiles.saw;
            case COLOR -> LittleTiles.colorTube;
            case SPLIT -> LittleTiles.rubberMallet;
            case TOGGLE_COLLISION -> LittleTiles.collisionTool;
            case TOGGLE_CONNECTION -> LittleTiles.connectionTool;
            default -> null;
        };
    }

    /**
     * The client sends its action even if the server refused the right click it came from, so it needs the same checks
     * again. Breaking has its own, and picking a recipe or a colour changes nothing in the world.
     */
    private boolean mayRightClick(EntityPlayer player, int side) {
        if (action == Action.DESTROY || action == Action.RECIPE_PICK) return true;
        Item tool = getTool();
        ItemStack held = player.getCurrentEquippedItem();
        if (tool != null && (held == null || held.getItem() != tool)) return false;
        if (action == Action.COLOR && player.isSneaking()) return true;
        if (!player.worldObj.canMineBlock(player, x, y, z)) return false;
        PlayerInteractEvent event = ForgeEventFactory
                .onPlayerInteract(player, PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK, x, y, z, side, player.worldObj);
        if (event.isCanceled() || (tool == null ? event.useBlock : event.useItem) == Event.Result.DENY) return false;
        // The tools change the block, which a claim can refuse to someone it lets click
        return tool == null || LittleTilePlacementPlan.mayBuildIn(player.worldObj, player, x, y, z);
    }

    /**
     * Breaking one tile of a structure removes all of it, possibly across several blocks, so the player must be allowed
     * to break each of those blocks, not just the clicked one. Otherwise a structure reaching into a protected claim
     * could be removed from outside it.
     *
     * @return false if any block refused, after resending the clicked block to the client
     */
    public static boolean mayBreakWholeStructure(EntityPlayerMP player, LittleTile tile, int x, int y, int z) {
        if (!tile.isStructureBlock || !tile.isLoaded()) return true;
        World world = player.worldObj;
        for (ChunkCoordinates coord : tile.structure.getTilesSortedPerBlock().getKeys()) {
            if (coord.posX == x && coord.posY == y && coord.posZ == z) continue;
            if (!world.canMineBlock(player, coord.posX, coord.posY, coord.posZ) || ForgeHooks.onBlockBreakEvent(
                    world,
                    player.theItemInWorldManager.getGameType(),
                    player,
                    coord.posX,
                    coord.posY,
                    coord.posZ).isCanceled()) {
                // The client already removed the tile it clicked; put it back as Forge does for the other block.
                player.playerNetServerHandler.sendPacket(new S23PacketBlockChange(x, y, z, world));
                TileEntity clicked = world.getTileEntity(x, y, z);
                if (clicked != null) {
                    Packet description = clicked.getDescriptionPacket();
                    if (description != null) player.playerNetServerHandler.sendPacket(description);
                }
                return false;
            }
        }
        return true;
    }
}
