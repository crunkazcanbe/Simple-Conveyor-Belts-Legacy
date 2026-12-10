package com.pride.belts;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagLong;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.server.management.PlayerChunkMapEntry;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ITickable;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Port of rearth.belts.blocks.ChuteBlockEntity. The belt lives in the START chute. */
public class TileChute extends TileEntity implements ITickable {

    private static final float BASE_BELT_SPEED = 0.9f;
    private static final int EXTRACTION_INTERVAL = 26;
    private static final float ITEM_QUEUE_SPACING = 0.8f;

    // synced to the client
    private BlockPos target;
    private List<BlockPos> midPoints = new ArrayList<>();
    private int beltTier = 1;
    /** first = near the extraction point, last = near the target */
    private final ArrayDeque<BeltStack> movingItems = new ArrayDeque<>();
    public ItemStack filteredItem = ItemStack.EMPTY;

    private int outputQueue = 0;
    private BeltData beltData;
    private long lastTargetedTime = -1000;
    private BlockPos sourceBeltPos = BlockPos.ORIGIN;
    private boolean networkDirty = false;

    // client only, used by the renderer
    public final Map<Short, Vec3d> lastRenderedPositions = new HashMap<>();

    @Override
    public void update() {
        if (target == null) {
            BeltCollisionRegistry.unregister(this);
            if (!world.isRemote && !movingItems.isEmpty()) dropContent(world, pos);
            return;
        }

        if (beltData == null) {
            beltData = BeltData.create(this);
            if (!world.isRemote) sync();
        }
        if (beltData == null) {
            BeltCollisionRegistry.unregister(this);
            // client: target chute may just not be loaded yet, keep the path and retry
            if (!world.isRemote) {
                target = null;
                midPoints = new ArrayList<>();
            }
            return;
        }

        BeltCollisionRegistry.register(this);
        if (world.isRemote) return;

        moveItemsOnBelt();
        loadItemsOnBelt();

        if (world.getTotalWorldTime() % 19 == 0) assignTargetState();

        if (networkDirty) {
            sync();
            networkDirty = false;
        }
    }

    /** Sends this TE to watching players without a block update (no chunk re-render). */
    private void sync() {
        if (!(world instanceof WorldServer)) return;
        PlayerChunkMapEntry e = ((WorldServer) world).getPlayerChunkMap().getEntry(pos.getX() >> 4, pos.getZ() >> 4);
        if (e != null) e.sendPacket(getUpdatePacket());
    }

    public void dropContent(World level, BlockPos at) {
        BeltCollisionRegistry.unregister(this);

        // this is a belt end: reset the source belt
        if (level.getTotalWorldTime() - lastTargetedTime < 20 && !sourceBeltPos.equals(BlockPos.ORIGIN)) {
            TileEntity te = level.getTileEntity(sourceBeltPos);
            if (te instanceof TileChute && te != this) {
                TileChute source = (TileChute) te;
                source.dropContent(level, at);
                source.target = null;
                source.beltData = null;
                source.markDirty();
                source.sync();
            }
        }

        double x = at.getX() + 0.5, y = at.getY() + 0.5, z = at.getZ() + 0.5;
        for (BeltStack b : movingItems) level.spawnEntity(new EntityItem(level, x, y, z, b.stack));
        if (!movingItems.isEmpty() || target != null) {
            // pretend to drop the actual belt
            level.spawnEntity(new EntityItem(level, x, y, z, new ItemStack(beltTier >= 2 ? SimpleBelts.IMPROVED_BELT : SimpleBelts.BELT)));
        }
        movingItems.clear();
    }

    private void assignTargetState() {
        TileEntity te = world.getTileEntity(target);
        if (te instanceof TileChute) {
            ((TileChute) te).lastTargetedTime = world.getTotalWorldTime();
            ((TileChute) te).sourceBeltPos = pos;
        } else {
            target = null;
            midPoints = new ArrayList<>();
        }
    }

    static IItemHandler findInventory(World world, BlockPos at, EnumFacing side) {
        TileEntity te = world.getTileEntity(at);
        if (te == null || te instanceof TileChute) return null;
        if (te.hasCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, side))
            return te.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, side);
        return null;
    }

    private void moveItemsOnBelt() {
        double delta = getBeltSpeed() / beltData.totalLength / 20f;
        boolean unloaded = false;
        outputQueue = 0;

        Iterator<BeltStack> it = movingItems.descendingIterator();
        while (it.hasNext()) {
            BeltStack b = it.next();
            double np = b.progress + delta;
            boolean inQueue = np >= getPotentialQueueStart();
            if (inQueue) {
                outputQueue++;
            } else {
                b.progress = (float) np;
                networkDirty = true;
            }

            if (inQueue && outputQueue == 1) {
                TileEntity te = world.getTileEntity(target);
                if (!(te instanceof TileChute)) continue;
                EnumFacing endFacing = ((TileChute) te).getOwnFacing();
                IItemHandler inv = findInventory(world, target.offset(endFacing.getOpposite()), endFacing);
                if (inv == null) continue;
                if (ItemHandlerHelper.insertItemStacked(inv, b.stack.copy(), true).isEmpty()) {
                    ItemHandlerHelper.insertItemStacked(inv, b.stack.copy(), false);
                    outputQueue = 0;
                    unloaded = true;
                    networkDirty = true;
                }
            }
        }
        if (unloaded) movingItems.removeLast();
    }

    private void loadItemsOnBelt() {
        if ((world.getTotalWorldTime() + pos.toLong()) % getExtractionInterval() != 0) return;
        if (getPotentialQueueStart() < 0) return;

        IItemHandler source = findInventory(world, pos.offset(getOwnFacing().getOpposite()), getOwnFacing());
        if (source == null) return;

        for (int slot = 0; slot < source.getSlots(); slot++) {
            ItemStack available = source.getStackInSlot(slot);
            if (available.isEmpty() || !stackMatchesFilter(available)) continue;
            ItemStack extracted = source.extractItem(slot, Math.min(available.getCount(), 64), false);
            if (extracted.isEmpty()) continue;
            short id = (short) (world.rand.nextInt(65536) - 32768);
            movingItems.addFirst(new BeltStack(0, id, extracted));
            markDirty();
            networkDirty = true;
            return;
        }
    }

    private boolean stackMatchesFilter(ItemStack stack) {
        if (filteredItem.isEmpty()) return true;
        // modern items are flattened: on 1.12 the metadata is part of the item identity
        return stack.getItem() == filteredItem.getItem()
                && (!filteredItem.getHasSubtypes() || stack.getMetadata() == filteredItem.getMetadata());
    }

    private float getPotentialQueueStart() {
        return (float) (1 - outputQueue * getItemQueueSpacing() / beltData.totalLength);
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        if (target != null) tag.setLong("target", target.toLong());
        NBTTagList mids = new NBTTagList();
        for (BlockPos p : midPoints) mids.appendTag(new NBTTagLong(p.toLong()));
        tag.setTag("midpoints", mids);
        tag.setTag("filter", filteredItem.writeToNBT(new NBTTagCompound()));
        tag.setInteger("beltTier", beltTier);
        NBTTagList moving = new NBTTagList();
        for (BeltStack b : movingItems) {
            NBTTagCompound c = new NBTTagCompound();
            c.setFloat("progress", b.progress);
            c.setShort("id", b.id);
            c.setTag("stack", b.stack.writeToNBT(new NBTTagCompound()));
            moving.appendTag(c);
        }
        tag.setTag("moving", moving);
        return tag;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        BlockPos loadedTarget = tag.hasKey("target") ? BlockPos.fromLong(tag.getLong("target")) : null;
        List<BlockPos> loadedMids = new ArrayList<>();
        for (NBTBase b : tag.getTagList("midpoints", 4)) loadedMids.add(BlockPos.fromLong(((NBTTagLong) b).getLong()));
        boolean pathChanged = !Objects.equals(target, loadedTarget) || !midPoints.equals(loadedMids);

        target = loadedTarget;
        midPoints = loadedMids;
        filteredItem = new ItemStack(tag.getCompoundTag("filter"));
        beltTier = Math.max(1, Math.min(2, tag.hasKey("beltTier") ? tag.getInteger("beltTier") : 1));

        movingItems.clear();
        NBTTagList moving = tag.getTagList("moving", 10);
        for (int i = 0; i < moving.tagCount(); i++) {
            NBTTagCompound c = moving.getCompoundTagAt(i);
            movingItems.addLast(new BeltStack(c.getFloat("progress"), c.getShort("id"), new ItemStack(c.getCompoundTag("stack"))));
        }
        if (world != null && (pathChanged || beltData == null)) beltData = BeltData.create(this);
    }

    @Override
    public NBTTagCompound getUpdateTag() {
        return writeToNBT(new NBTTagCompound());
    }

    @Override
    public SPacketUpdateTileEntity getUpdatePacket() {
        return new SPacketUpdateTileEntity(pos, 0, getUpdateTag());
    }

    @Override
    public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity pkt) {
        readFromNBT(pkt.getNbtCompound());
    }

    @Override
    public void invalidate() {
        BeltCollisionRegistry.unregister(this);
        super.invalidate();
    }

    @Override
    public void onChunkUnload() {
        BeltCollisionRegistry.unregister(this);
        super.onChunkUnload();
    }

    @Override
    public AxisAlignedBB getRenderBoundingBox() {
        return INFINITE_EXTENT_AABB;
    }

    @Override
    public double getMaxRenderDistanceSquared() {
        return 96 * 96;
    }

    public Iterable<BeltStack> getMovingItems() { return movingItems; }
    public BlockPos getTarget() { return target; }
    public List<BlockPos> getMidPoints() { return midPoints; }
    public BeltData getBeltData() { return beltData; }
    public int getBeltTier() { return beltTier; }
    public float getBeltSpeed() { return BASE_BELT_SPEED * beltTier; }
    private int getExtractionInterval() { return Math.max(1, EXTRACTION_INTERVAL / beltTier); }
    private float getItemQueueSpacing() { return ITEM_QUEUE_SPACING / beltTier; }

    public EnumFacing getOwnFacing() {
        IBlockState s = world.getBlockState(pos);
        return s.getBlock() == SimpleBelts.CHUTE ? s.getValue(BlockChute.FACING) : EnumFacing.NORTH;
    }

    public boolean isUsed() {
        return world.getTotalWorldTime() - lastTargetedTime < 40 || target != null;
    }

    public void assignFromBeltItem(BlockPos target, List<BlockPos> midpoints, int tier) {
        this.target = target;
        this.midPoints = midpoints;
        this.beltTier = Math.max(1, Math.min(2, tier));
        beltData = BeltData.create(this);
        markDirty();
        sync();
    }

    public void assignFilterItem(ItemStack stack, EntityPlayer player) {
        if (stack.isEmpty()) {
            resetFilterItem(player);
            return;
        }
        player.sendMessage(new TextComponentTranslation("message.belts.filter_set"));
        filteredItem = stack.copy();
        filteredItem.setCount(1);
        markDirty();
        sync();
    }

    public void resetFilterItem(EntityPlayer player) {
        player.sendMessage(new TextComponentTranslation("message.belts.filter_reset"));
        filteredItem = ItemStack.EMPTY;
        markDirty();
        sync();
    }
}
