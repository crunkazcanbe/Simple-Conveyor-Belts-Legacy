package com.pride.belts.client;

import com.pride.belts.ItemBelt;
import com.pride.belts.SimpleBelts;
import com.pride.belts.SplineUtil;
import com.pride.belts.TileChute;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/** Port of rearth.belts.client.renderers.BeltOutlineRenderer: preview of the start / planned belt path. */
public final class BeltOutlineRenderer {

    private BeltOutlineRenderer() {
    }

    static void render(float partialTicks) {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP player = mc.player;
        World world = mc.world;
        RayTraceResult hit = mc.objectMouseOver;
        if (player == null || world == null || hit == null || hit.typeOfHit != RayTraceResult.Type.BLOCK) return;
        ItemStack stack = player.getHeldItemMainhand();
        if (!(stack.getItem() instanceof ItemBelt)) return;

        List<AxisAlignedBB> boxes = new ArrayList<>();
        List<float[]> colors = new ArrayList<>();
        BlockPos hitPos = hit.getBlockPos();
        TileEntity hitTe = world.getTileEntity(hitPos);

        if (!ItemBelt.hasStart(stack)) {
            BlockPos potential = hitPos.offset(hit.sideHit);
            EnumFacing dir = hit.sideHit;
            if (dir.getAxis() == EnumFacing.Axis.Y) dir = player.getHorizontalFacing().getOpposite();
            IBlockState s = world.getBlockState(potential);
            boolean ok = s.getBlock().isReplaceable(world, potential) || world.isAirBlock(potential);
            if (hitTe instanceof TileChute) {
                dir = ((TileChute) hitTe).getOwnFacing();
                potential = hitPos;
                ok = true;
            }
            Vec3d d = SplineUtil.vec(dir);
            Vec3d offset = d.scale(0.1 + (world.getTotalWorldTime() % 10) / 20f);
            Vec3d base = SplineUtil.center(potential).subtract(d.scale(0.4));
            boxes.add(new AxisAlignedBB(base.addVector(-0.1, -0.1, -0.1), base.addVector(0.1, 0.1, 0.1).add(offset)));
            colors.add(ok ? new float[]{0.1f, 0.8f, 0.7f, 0.9f} : new float[]{1f, 0.1f, 0f, 0.9f});
        } else {
            BlockPos startPos = ItemBelt.getStart(stack);
            Vec3d startDir = SplineUtil.vec(ItemBelt.getDir(stack));
            List<Vec3d[]> mids = SplineUtil.supportPoints(world, ItemBelt.getMidpoints(stack));

            BlockPos endPos;
            EnumFacing endDir;
            IBlockState hs = world.getBlockState(hitPos);
            if (hitTe instanceof TileChute) {
                endPos = hitPos;
                endDir = ((TileChute) hitTe).getOwnFacing().getOpposite();
            } else if (hs.getBlock() == SimpleBelts.SUPPORT) {
                EnumFacing f = hs.getValue(com.pride.belts.BlockSupport.FACING);
                List<BlockPos> stored = ItemBelt.getMidpoints(stack);
                BlockPos lastEnd = stored.isEmpty() ? startPos : stored.get(stored.size() - 1);
                double fwd = hitPos.offset(f).distanceSq(lastEnd), back = hitPos.offset(f.getOpposite()).distanceSq(lastEnd);
                endDir = back < fwd ? f : f.getOpposite();
                endPos = hitPos;
            } else {
                endPos = hitPos.offset(hit.sideHit);
                endDir = hit.sideHit.getOpposite();
                if (endDir.getAxis().isVertical()) endDir = player.getHorizontalFacing().getOpposite();
            }

            Vec3d from = SplineUtil.center(startPos), to = SplineUtil.center(endPos), endVec = SplineUtil.vec(endDir);
            double dist = SplineUtil.getTotalLength(SplineUtil.getPointPairs(from, startDir, to, endVec, mids));
            Vec3d lastFwd = startDir.normalize();
            Vec3d lastCenter = null;
            for (double cur = 0; cur < dist; cur += 0.1) {
                Vec3d c = SplineUtil.getPositionOnSpline(from, startDir, to, endVec, mids, cur / dist);
                if (lastCenter == null) lastCenter = c;
                Vec3d nf = c.equals(lastCenter) ? lastFwd : c.subtract(lastCenter).normalize();
                double curve = nf.distanceTo(lastFwd);
                float[] col = curve > 0.43 ? new float[]{1f, 0f, 0f, 0.8f} : curve > 0.25 ? new float[]{1f, 0.6f, 0.2f, 0.8f} : new float[]{1f, 1f, 1f, 0.8f};
                boxes.add(new AxisAlignedBB(c, c).grow(0.05));
                colors.add(col);
                lastCenter = c;
                lastFwd = SplineUtil.lerp(lastFwd, nf, 0.3f);
            }
        }

        double cx = player.lastTickPosX + (player.posX - player.lastTickPosX) * partialTicks;
        double cy = player.lastTickPosY + (player.posY - player.lastTickPosY) * partialTicks;
        double cz = player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * partialTicks;
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        GlStateManager.glLineWidth(2f);
        GlStateManager.disableTexture2D();
        GlStateManager.depthMask(false);
        for (int i = 0; i < boxes.size(); i++) {
            float[] c = colors.get(i);
            RenderGlobal.drawSelectionBoundingBox(boxes.get(i).offset(-cx, -cy, -cz), c[0], c[1], c[2], c[3]);
        }
        GlStateManager.depthMask(true);
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
        GL11.glLineWidth(1f);
    }
}
