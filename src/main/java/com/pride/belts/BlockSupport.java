package com.pride.belts;

import net.minecraft.block.BlockHorizontal;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.List;

/** Port of rearth.belts.blocks.ConveyorSupportBlock: optional belt midpoint that shapes the curve. */
public class BlockSupport extends BlockHorizontal {

    public BlockSupport() {
        super(Material.GLASS);
        setHardness(0.3f);
        setResistance(0.3f);
        setSoundType(SoundType.STONE);
        setDefaultState(blockState.getBaseState().withProperty(FACING, EnumFacing.NORTH));
    }

    private static EnumFacing shapeDir(IBlockState s) {
        EnumFacing f = s.getValue(FACING);
        return f == EnumFacing.SOUTH ? EnumFacing.NORTH : f == EnumFacing.EAST ? EnumFacing.WEST : f;
    }

    @Override
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess source, BlockPos pos) {
        EnumFacing f = shapeDir(state);
        return SplineUtil.rotate(7 / 16d, 0, 6 / 16d, 9 / 16d, 4 / 16d, 10 / 16d, f)
                .union(SplineUtil.rotate(2 / 16d, 4 / 16d, 6 / 16d, 14 / 16d, 8 / 16d, 10 / 16d, f));
    }

    @Override
    public void addCollisionBoxToList(IBlockState state, World world, BlockPos pos, AxisAlignedBB box,
                                      List<AxisAlignedBB> list, Entity entity, boolean actual) {
        EnumFacing f = shapeDir(state);
        addCollisionBoxToList(pos, box, list, SplineUtil.rotate(7 / 16d, 0, 6 / 16d, 9 / 16d, 4 / 16d, 10 / 16d, f));
        addCollisionBoxToList(pos, box, list, SplineUtil.rotate(2 / 16d, 4 / 16d, 6 / 16d, 14 / 16d, 8 / 16d, 10 / 16d, f));
    }

    @Override
    public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing facing, float hitX, float hitY, float hitZ,
                                            int meta, EntityLivingBase placer, EnumHand hand) {
        return getDefaultState().withProperty(FACING, placer.getHorizontalFacing().getOpposite());
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, FACING);
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return getDefaultState().withProperty(FACING, EnumFacing.getHorizontal(meta & 3));
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(FACING).getHorizontalIndex();
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) { return false; }

    @Override
    public boolean isFullCube(IBlockState state) { return false; }

    @Override
    public BlockFaceShape getBlockFaceShape(IBlockAccess w, IBlockState s, BlockPos p, EnumFacing f) { return BlockFaceShape.UNDEFINED; }

    @SideOnly(Side.CLIENT)
    @Override
    public BlockRenderLayer getBlockLayer() { return BlockRenderLayer.CUTOUT; }
}
