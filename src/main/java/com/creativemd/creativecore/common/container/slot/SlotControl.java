package com.creativemd.creativecore.common.container.slot;

import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MathHelper;

import com.creativemd.creativecore.common.gui.controls.GuiControl;
import com.creativemd.creativecore.common.gui.controls.container.GuiSlotControl;
import com.creativemd.creativecore.common.gui.event.container.SlotChangeEvent;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public class SlotControl extends ContainerControl {

    public Slot slot;

    public SlotControl(Slot slot) {
        super();
        this.slot = slot;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public GuiControl createGuiControl() {
        GuiControl control = new GuiSlotControl(slot.xDisplayPosition, slot.yDisplayPosition, this);
        // control.rotation = 45;
        return control;
    }

    public ItemStack lastSended;

    /** Send the slot again, even if it hasn't changed */
    private boolean resend;

    @Override
    public void detectChange() {
        if (resend || !ItemStack.areItemStacksEqual(lastSended, slot.getStack())) {
            resend = false;
            raiseEvent(new SlotChangeEvent(this));
            sendUpdate();
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound nbt) {
        if (slot.getHasStack()) slot.getStack().writeToNBT(nbt);
        if (slot.getHasStack()) lastSended = slot.getStack().copy();
        else lastSended = null;
        NBTTagCompound dragSlot = new NBTTagCompound();
        if (parent.player.inventory.getItemStack() != null) parent.player.inventory.getItemStack().writeToNBT(dragSlot);
        nbt.setTag("drag", dragSlot);
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        if (nbt == null) return;
        boolean isServer = FMLCommonHandler.instance().getEffectiveSide().isServer();
        switch (nbt.getInteger("type")) {
            /** Update */
            case 0:
                // Server -> client slot/cursor sync only. A rogue client must never be able to
                // push this upward: it would let it place arbitrary items into the slot and onto
                // the cursor.
                if (isServer) break;
                ItemStack stack = null;
                if (nbt.hasKey("id")) stack = ItemStack.loadItemStackFromNBT(nbt);
                slot.putStack(stack);
                ItemStack dragStack = null;
                if (nbt.hasKey("drag")) dragStack = ItemStack.loadItemStackFromNBT(nbt.getCompoundTag("drag"));
                parent.player.inventory.setItemStack(dragStack);
                break;
            /** Clicked */
            case 1:
                onSlotClicked(nbt.getInteger("button"), nbt.getBoolean("shift"), nbt.getInteger("scrolled"));
                break;
            case 2:
                dropItem(nbt.getBoolean("ctrl"));
                break;
            case 3:
                // The stack being distributed is the cursor stack. On the server, use the
                // authoritative held item rather than the client-supplied one, otherwise a rogue
                // client could split an arbitrary stack into the slots (item creation).
                ItemStack splitStack = isServer ? parent.player.inventory.getItemStack()
                        : ItemStack.loadItemStackFromNBT(nbt);
                if (splitStack != null) splitStack(nbt.getIntArray("slots"), splitStack, nbt.getBoolean("right"));
                break;
        }
    }

    public void dropItem(boolean ctrl) {
        if (slot.getHasStack() && slot.getStack().stackSize > 0 && slot.canTakeStack(parent.player)) {
            ItemStack drop = slot.getStack().copy();
            if (ctrl) {
                slot.putStack(null);
            } else {
                drop.stackSize = 1;
                ItemStack newStack = slot.getStack();
                newStack.stackSize -= 1;
                if (newStack.stackSize == 0) slot.putStack(null);
                else slot.putStack(newStack);
            }
            parent.player.dropPlayerItemWithRandomChoice(drop, true);
            slot.onPickupFromSlot(parent.player, drop);
        }
    }

    public static ItemStack putItemInSlot(Slot slot, ItemStack stack) {
        boolean canStack = Container.func_94527_a(slot, stack, true);
        int stackSize = Math.min(slot.getSlotStackLimit(), stack.getMaxStackSize());
        if (canStack && slot.isItemValid(stack)) {
            int neededStackSize = stack.stackSize;
            if (slot.getHasStack()) stackSize -= slot.getStack().stackSize;

            stackSize = Math.min(stackSize, neededStackSize);

            if (stackSize > 0) {
                ItemStack inSlot = stack.copy();
                inSlot.stackSize = stackSize;
                if (slot.getHasStack()) inSlot.stackSize += slot.getStack().stackSize;
                slot.putStack(inSlot);

                stack.stackSize -= stackSize;
                if (stack.stackSize == 0) return null;
            }
        }
        return stack;
    }

    public void switchItems() {
        ItemStack hand = parent.player.inventory.getItemStack();
        InventoryPlayer inventoryplayer = parent.player.inventory;
        ItemStack slotItem = slot.getStack();

        if (slot.isItemValid(hand)) {
            boolean canStack = Container.func_94527_a(slot, hand, true);
            int stackSize = Math.min(slot.getSlotStackLimit(), hand.getMaxStackSize());
            if (canStack && (!slot.getHasStack() || slot.canTakeStack(parent.player))) {
                int neededStackSize = hand.stackSize;
                if (slot.getHasStack()) stackSize -= slotItem.stackSize;

                stackSize = Math.min(stackSize, neededStackSize);
                ItemStack inSlot = hand.copy();

                inSlot.stackSize = stackSize;
                if (slot.getHasStack()) inSlot.stackSize += slotItem.stackSize;

                slot.putStack(inSlot);
                int left = neededStackSize - stackSize;
                if (left > 0) hand.stackSize = left;
                else inventoryplayer.setItemStack(null);
            } else {
                int left = hand.stackSize - stackSize;
                if (left > 0) {
                    parent.player.dropPlayerItemWithRandomChoice(slotItem.copy(), true);
                }
                ItemStack inSlot = hand.copy();
                inSlot.stackSize = Math.min(stackSize, hand.stackSize);
                slot.putStack(inSlot);
                hand.stackSize -= Math.min(stackSize, hand.stackSize);
                if (hand.stackSize == 0) inventoryplayer.setItemStack(slotItem.copy());
            }
        }
    }

    public void transferIntoOtherInventory(boolean reverse, int amount) {
        if (slot.getHasStack()) {
            ItemStack stack = slot.getStack();

            if (reverse) {
                int stackSize = Math.min(slot.getSlotStackLimit(), stack.getMaxStackSize());
                stackSize -= stack.stackSize;
                if (stackSize > 0) {
                    for (int i = 0; i < parent.controls.size(); i++) {
                        if (parent.controls.get(i) instanceof SlotControl) {
                            Slot mergeSlot = ((SlotControl) parent.controls.get(i)).slot;
                            if (mergeSlot.inventory != slot.inventory && mergeSlot.canTakeStack(parent.player)) {
                                boolean canStack = Container.func_94527_a(mergeSlot, stack, true);
                                if (canStack && mergeSlot.getHasStack() && mergeSlot.getStack().stackSize > 0) {
                                    stack.stackSize++;
                                    mergeSlot.getStack().stackSize--;
                                    if (mergeSlot.getStack().stackSize == 0) mergeSlot.putStack(null);
                                    return;
                                }
                            }
                        }
                    }
                }
            } else {
                if (amount > stack.stackSize) amount = stack.stackSize;
                ItemStack copy = stack.copy();
                copy.stackSize = amount;

                for (int i = 0; i < parent.controls.size(); i++) {
                    if (parent.controls.get(i) instanceof SlotControl) {
                        Slot mergeSlot = ((SlotControl) parent.controls.get(i)).slot;
                        if (mergeSlot.inventory != slot.inventory) {

                            int before = copy.stackSize;
                            copy = putItemInSlot(mergeSlot, copy);
                            stack.stackSize -= before - (copy == null ? 0 : copy.stackSize);

                            if (slot.getStack().stackSize == 0) {
                                slot.putStack(null);
                                return;
                            }
                            if (copy == null) return;
                        }
                    }
                }
            }
        }
    }

    public void onSlotClicked(int mouseButton, boolean shift, int scrolled) {
        ItemStack hand = parent.player.inventory.getItemStack();
        InventoryPlayer inventoryplayer = parent.player.inventory;
        ItemStack slotItem = slot.getStack();
        boolean isWheel = false;
        if (mouseButton == 0) {
            if (slot.canTakeStack(parent.player)) {
                if (shift) {
                    transferIntoOtherInventory(false, 64);
                } else {
                    if (hand != null) {
                        switchItems();
                    } else if (slot.getHasStack()) {
                        inventoryplayer.setItemStack(slotItem.copy());
                        slot.putStack(null);
                        slot.onPickupFromSlot(parent.player, inventoryplayer.getItemStack());
                    }
                }
            }
        } else if (mouseButton == 1) {
            if (hand != null) {
                if (hand.stackSize > 0 && slot.isItemValid(hand)) {
                    boolean canStack = Container.func_94527_a(slot, hand, true);
                    if (canStack) {
                        int stacksize = 1;
                        if (slot.getHasStack()) stacksize += slotItem.stackSize;
                        stacksize = Math.min(stacksize, Math.min(slot.getSlotStackLimit(), hand.getMaxStackSize()));
                        if ((slot.getHasStack() && stacksize > slotItem.stackSize)
                                || (!slot.getHasStack() && stacksize > 0)) {
                            ItemStack inSlot = hand.copy();
                            inSlot.stackSize = stacksize;
                            slot.putStack(inSlot);
                            hand.stackSize--;
                            if (hand.stackSize == 0) inventoryplayer.setItemStack(null);
                        }
                    } else {
                        switchItems();
                    }
                }
                // !slot.getHasStack() || slot.canTakeStack(parent.player)
            } else if (slot.getHasStack() && slot.canTakeStack(parent.player)) {
                int amount = (slotItem.stackSize + 1) / 2;
                hand = slot.decrStackSize(amount);
                inventoryplayer.setItemStack(hand);

                if (slotItem.stackSize == 0) slot.putStack((ItemStack) null);

                slot.onPickupFromSlot(parent.player, inventoryplayer.getItemStack());
            }
        } else if (mouseButton == 2) {
            if (hand == null && slot.getHasStack() && parent.player.capabilities.isCreativeMode) {
                ItemStack stack = slotItem.copy();
                stack.stackSize = stack.getMaxStackSize();
                inventoryplayer.setItemStack(stack);
            }
        } else if (mouseButton == 3) {
            if (slot.canTakeStack(parent.player)) transferIntoOtherInventory(scrolled == -1, 1);
        }
    }

    public void splitStack(int[] slots, ItemStack stack, boolean isRightClick) {
        if (slots.length > parent.controls.size()) {
            return;
        }
        stack = stack.copy();
        int StackPerSlot = MathHelper.floor_float((float) stack.stackSize / (float) slots.length);
        if (isRightClick) StackPerSlot = 1;
        for (int i = 0; i < slots.length; i++) {
            // slots is client-supplied: guard the index and type before casting.
            if (slots[i] < 0 || slots[i] >= parent.controls.size()
                    || !(parent.controls.get(slots[i]) instanceof SlotControl))
                continue;
            SlotControl control = (SlotControl) parent.controls.get(slots[i]);
            // The client has already split its own stack, so always send it what the slot really has
            control.resend = true;
            if (!Container.func_94527_a(control.slot, stack, true) || !control.slot.isItemValid(stack)) {
                continue;
            }
            int stackSize = Math.min(control.slot.getSlotStackLimit(), stack.getMaxStackSize());
            if (control.slot.getHasStack()) stackSize -= control.slot.getStack().stackSize;

            int use = Math.min(StackPerSlot, Math.min(stackSize, stack.stackSize));

            if (use > 0) {
                int size = use;
                if (control.slot.getHasStack()) size += control.slot.getStack().stackSize;

                ItemStack inSlot = stack.copy();
                inSlot.stackSize = size;
                control.slot.putStack(inSlot);
                stack.stackSize -= use;
            }
        }
        if (stack.stackSize <= 0) parent.player.inventory.setItemStack(null);
        else parent.player.inventory.setItemStack(stack.copy());
    }

}
