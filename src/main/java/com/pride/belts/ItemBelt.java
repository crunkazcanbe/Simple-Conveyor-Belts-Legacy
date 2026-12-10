package com.pride.belts;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagLong;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.List;

/** Port of rearth.belts.items.BeltItem. Click start, (optional) supports, then the end. */
public class ItemBelt extends Item {

    public static final String START = "BeltStart", DIR = "BeltDir", MIDS = "Midpoints";
    private final int tier;

    public ItemBelt(int tier) {
        this.tier = tier;
    }

    public static boolean hasStart(ItemStack s) {
        return s.hasTagCompound() && s.getTagCompound().hasKey(START) && s.getTagCompound().hasKey(DIR);
    }

    public static BlockPos getStart(ItemStack s) {
        return BlockPos.fromLong(s.getTagCompound().getLong(START));
    }

    public static EnumFacing getDir(ItemStack s) {
        return EnumFacing.getFront(s.getTagCompound().getInteger(DIR));
    }

    public static List<BlockPos> getMidpoints(ItemStack s) {
        List<BlockPos> res = new ArrayList<>();
        if (s.hasTagCompound())
            for (NBTBase b : s.getTagCompound().getTagList(MIDS, 4)) res.add(BlockPos.fromLong(((NBTTagLong) b).getLong()));
        return res;
    }

    private static void reset(ItemStack s) {
        if (!s.hasTagCompound()) return;
        s.getTagCompound().removeTag(START);
        s.getTagCompound().removeTag(DIR);
        s.getTagCompound().removeTag(MIDS);
        if (s.getTagCompound().hasNoTags()) s.setTagCompound(null);
    }

    private static void setStart(ItemStack s, BlockPos p, EnumFacing d) {
        if (!s.hasTagCompound()) s.setTagCompound(new NBTTagCompound());
        s.getTagCompound().setLong(START, p.toLong());
        s.getTagCompound().setInteger(DIR, d.getIndex());
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        if (!world.isRemote && player.isSneaking()) {
            reset(player.getHeldItem(hand));
            player.sendMessage(new TextComponentTranslation("message.belts.reset"));
        }
        return super.onItemRightClick(world, player, hand);
    }

    // onItemUseFirst (before the block) so clicking a chest/furnace starts a belt instead of opening its GUI
    @Override
    public EnumActionResult onItemUseFirst(EntityPlayer player, World world, BlockPos clicked, EnumFacing side,
                                           float hitX, float hitY, float hitZ, EnumHand hand) {
        if (world.isRemote) return EnumActionResult.SUCCESS;
        ItemStack stack = player.getHeldItem(hand);
        boolean hasStart = hasStart(stack);

        TileEntity te = world.getTileEntity(clicked);
        if (te instanceof TileChute) {
            TileChute chute = (TileChute) te;
            if (chute.isUsed()) {
                player.sendMessage(new TextComponentTranslation("message.belts.chute_used"));
                return EnumActionResult.FAIL;
            }
            if (hasStart) {
                createBelt(getStart(stack), getDir(stack), getMidpoints(stack), clicked, chute.getOwnFacing(), world, stack, player);
            } else {
                setStart(stack, clicked, chute.getOwnFacing());
                player.sendMessage(new TextComponentTranslation("message.belts.started"));
            }
            return EnumActionResult.SUCCESS;
        }

        if (hasStart && world.getBlockState(clicked).getBlock() == SimpleBelts.SUPPORT) {
            List<BlockPos> list = getMidpoints(stack);
            if (list.contains(clicked)) {
                player.sendMessage(new TextComponentTranslation("message.belts.midpoint_duplicate"));
                return EnumActionResult.FAIL;
            }
            NBTTagList tag = stack.getTagCompound().getTagList(MIDS, 4);
            tag.appendTag(new NBTTagLong(clicked.toLong()));
            stack.getTagCompound().setTag(MIDS, tag);
            player.sendMessage(new TextComponentTranslation("message.belts.midpoint_added"));
            return EnumActionResult.SUCCESS;
        }

        // new chute position on the clicked surface; on floors/ceilings the direction comes from the player
        EnumFacing targetDir = side;
        BlockPos target = clicked.offset(side);
        if (side.getAxis() == EnumFacing.Axis.Y) targetDir = player.getHorizontalFacing();

        IBlockState candidate = world.getBlockState(target);
        if (candidate.getBlock().isReplaceable(world, target) || world.isAirBlock(target)) {
            if (hasStart) {
                createBelt(getStart(stack), getDir(stack), getMidpoints(stack), target, targetDir, world, stack, player);
            } else {
                if (side.getAxis() != EnumFacing.Axis.Y) targetDir = targetDir.getOpposite();
                setStart(stack, target, targetDir.getOpposite());
                player.sendMessage(new TextComponentTranslation("message.belts.started"));
            }
        }
        return EnumActionResult.SUCCESS;
    }

    private void createBelt(BlockPos start, EnumFacing startDir, List<BlockPos> supports, BlockPos end, EnumFacing endDir,
                            World world, ItemStack stack, EntityPlayer player) {
        reset(stack);
        if (!player.isCreative()) stack.shrink(1);
        player.sendMessage(new TextComponentTranslation("message.belts.belt_created"));

        double dS = start.distanceSq(player.posX, player.posY, player.posZ), dE = end.distanceSq(player.posX, player.posY, player.posZ);
        // upstream: breeze wind-charge burst at pitch 0.5 (does not exist in 1.12) -> deep wing whoosh
        world.playSound(null, dS < dE ? start : end, SoundEvents.ENTITY_ENDERDRAGON_FLAP, SoundCategory.PLAYERS, 1f, 0.5f);

        int created = 0;
        TileEntity startTe = world.getTileEntity(start);
        IBlockState ss = world.getBlockState(start);
        if (!(startTe instanceof TileChute) && (ss.getBlock().isReplaceable(world, start) || world.isAirBlock(start))) {
            world.setBlockState(start, SimpleBelts.CHUTE.getDefaultState().withProperty(BlockChute.FACING, startDir));
            startTe = world.getTileEntity(start);
            created++;
        }
        TileEntity endTe = world.getTileEntity(end);
        IBlockState es = world.getBlockState(end);
        if (!(endTe instanceof TileChute) && (es.getBlock().isReplaceable(world, end) || world.isAirBlock(end))) {
            world.setBlockState(end, SimpleBelts.CHUTE.getDefaultState().withProperty(BlockChute.FACING, endDir));
            endTe = world.getTileEntity(end);
            created++;
        }

        if (startTe instanceof TileChute && endTe instanceof TileChute)
            ((TileChute) startTe).assignFromBeltItem(end, supports, tier);

        // optionally consume chutes from the inventory
        int taken = 0;
        for (ItemStack s : player.inventory.mainInventory) {
            if (taken >= created) break;
            if (s.getItem() == SimpleBelts.CHUTE_ITEM) {
                int removed = Math.min(s.getCount(), created - taken);
                s.shrink(removed);
                taken += removed;
            }
        }
    }

    @SideOnly(Side.CLIENT)
    @Override
    public void addInformation(ItemStack stack, World world, List<String> tooltip, ITooltipFlag flag) {
        if (hasStart(stack)) {
            BlockPos p = getStart(stack);
            tooltip.add(p.getX() + ", " + p.getY() + ", " + p.getZ());
        }
        List<BlockPos> mids = getMidpoints(stack);
        if (!mids.isEmpty()) {
            tooltip.add("Midpoints: ");
            for (BlockPos p : mids) tooltip.add(p.getX() + ", " + p.getY() + ", " + p.getZ());
        }
        if (GuiScreen.isCtrlKeyDown()) {
            for (int i = 0; i < 4; i++)
                tooltip.add(TextFormatting.GRAY + I18n.format(getUnlocalizedName() + ".tooltip." + i));
        } else {
            tooltip.add(TextFormatting.GRAY + "" + TextFormatting.ITALIC + I18n.format("message.belts.show_extra"));
        }
    }
}
