package com.pride.belts.client;

import com.pride.belts.BeltData;
import com.pride.belts.BeltStack;
import com.pride.belts.SimpleBelts;
import com.pride.belts.SplineUtil;
import com.pride.belts.TileChute;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.item.ItemBlock;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Port of rearth.belts.client.renderers.ChuteBeltRenderer: belt mesh along the spline + items riding on it
 * + filter item on the chute. Plain Tessellator on the block atlas (works with Celeritas / shader packs, no GL hacks).
 */
public class ChuteBeltRenderer extends TileEntitySpecialRenderer<TileChute> {

    private static final int FRAMES = 16;
    private static final int LIGHT_REFRESH_INTERVAL = 82;
    private static final double ITEM_POSITION_LERP = 0.06;
    private static final Vec3d UP = new Vec3d(0, 1, 0);
    static final ResourceLocation[] BELT_FRAMES = frames("conveyorbelt");
    static final ResourceLocation[] IMPROVED_FRAMES = frames("improved_conveyorbelt");

    /** quad = 4 x {x,y,z,u,v} + 4 lights */
    private static final class Mesh {
        BeltData data;
        EnumFacing startFacing, endFacing;
        long builtAt;
        final List<double[]> verts = new ArrayList<>();
        final List<int[]> lights = new ArrayList<>();
    }

    private final Map<TileChute, Mesh> meshCache = new WeakHashMap<>();

    private static ResourceLocation[] frames(String name) {
        ResourceLocation[] r = new ResourceLocation[FRAMES];
        for (int i = 0; i < FRAMES; i++) r[i] = new ResourceLocation(SimpleBelts.MODID, "block/" + name + "/frame_" + (i < 10 ? "0" : "") + i);
        return r;
    }

    @Override
    public boolean isGlobalRenderer(TileChute te) {
        return true;
    }

    @Override
    public void render(TileChute te, double x, double y, double z, float partialTicks, int destroyStage, float alpha) {
        World world = te.getWorld();
        Minecraft mc = Minecraft.getMinecraft();
        BeltData data = te.getBeltData();
        BlockPos target = te.getTarget();

        if (!te.filteredItem.isEmpty()) renderFilter(te, x, y, z);

        if (world == null || target == null || data == null || target.distanceSq(te.getPos()) < 1) {
            meshCache.remove(te);
            te.lastRenderedPositions.clear();
            return;
        }
        TileEntity endTe = world.getTileEntity(target);
        if (!(endTe instanceof TileChute)) {
            meshCache.remove(te);
            return;
        }

        EnumFacing startFacing = te.getOwnFacing();
        EnumFacing endFacing = ((TileChute) endTe).getOwnFacing().getOpposite();
        long time = world.getTotalWorldTime();
        Mesh mesh = meshCache.get(te);
        if (mesh == null || mesh.data != data || mesh.startFacing != startFacing || mesh.endFacing != endFacing
                || time < mesh.builtAt || time - mesh.builtAt >= LIGHT_REFRESH_INTERVAL) {
            mesh = buildMesh(world, data, te.getPos(), startFacing, endFacing);
            mesh.builtAt = time;
            meshCache.put(te, mesh);
        }

        // ---- belt surface
        double anim = (time + partialTicks) * te.getBeltTier();
        int frame = Math.floorMod((int) Math.floor(anim), FRAMES);
        TextureAtlasSprite sprite = mc.getTextureMapBlocks().getAtlasSprite((te.getBeltTier() >= 2 ? IMPROVED_FRAMES : BELT_FRAMES)[frame].toString());

        bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y - 2 / 16d + 0.08, z);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableCull();
        GlStateManager.enableAlpha();
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f);
        GlStateManager.color(1, 1, 1, 1);
        BufferBuilder buf = Tessellator.getInstance().getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
        for (int q = 0; q < mesh.verts.size(); q++) {
            double[] v = mesh.verts.get(q);
            int[] l = mesh.lights.get(q);
            for (int k = 0; k < 4; k++) {
                int o = k * 5;
                buf.pos(v[o], v[o + 1], v[o + 2]).color(255, 255, 255, 255)
                        .tex(sprite.getInterpolatedU(v[o + 3] * 16), sprite.getInterpolatedV(v[o + 4] * 16))
                        .lightmap(l[k] >> 16 & 0xFFFF, l[k] & 0xFFFF).endVertex();
            }
        }
        Tessellator.getInstance().draw();
        GlStateManager.enableCull();
        GlStateManager.popMatrix();

        // ---- items on the belt
        Vec3d originCenter = SplineUtil.center(te.getPos());
        double perTick = te.getBeltSpeed() / data.totalLength / 20f;
        Set<Short> active = new HashSet<>();
        RenderHelper.enableStandardItemLighting();
        for (BeltStack b : te.getMovingItems()) {
            Vec3d wp = SplineUtil.getPositionOnSpline(data, b.progress);
            Vec3d next = SplineUtil.getPositionOnSpline(data, Math.min(1, b.progress + perTick));
            Vec3d local = wp.subtract(originCenter);
            Vec3d last = te.lastRenderedPositions.get(b.id);
            Vec3d rp = last == null ? local : SplineUtil.lerp(last, local, ITEM_POSITION_LERP);
            active.add(b.id);
            te.lastRenderedPositions.put(b.id, rp);
            int light = world.getCombinedLight(new BlockPos(rp.add(originCenter)), 0);
            if (!(b.stack.getItem() instanceof ItemBlock)) rp = rp.addVector(0, -0.12, 0);

            Vec3d fwd = next.subtract(wp);
            Vec3d flat = new Vec3d(fwd.x, 0, fwd.z).normalize();
            float yaw = (float) Math.toDegrees(Math.atan2(-flat.z, flat.x));
            float pitch = (float) Math.toDegrees(Math.atan2(fwd.y, Math.sqrt(fwd.x * fwd.x + fwd.z * fwd.z)));

            GlStateManager.pushMatrix();
            GlStateManager.translate(x + rp.x + 0.5, y + rp.y + 0.8 - 3 / 16d, z + rp.z + 0.5);
            GlStateManager.rotate(yaw, 0, 1, 0);
            GlStateManager.rotate(pitch, 0, 0, 1);
            GlStateManager.rotate(90, 1, 0, 0);
            GlStateManager.scale(0.5f, 0.5f, 0.5f);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, light & 0xFFFF, light >> 16 & 0xFFFF);
            mc.getRenderItem().renderItem(b.stack, ItemCameraTransforms.TransformType.FIXED);
            GlStateManager.popMatrix();
        }
        te.lastRenderedPositions.keySet().removeIf(id -> !active.contains(id));
    }

    private void renderFilter(TileChute te, double x, double y, double z) {
        EnumFacing f = te.getOwnFacing();
        int light = te.getWorld().getCombinedLight(te.getPos(), 0);
        GlStateManager.pushMatrix();
        GlStateManager.translate(x + 0.5 + f.getFrontOffsetX() * -0.43, y + 0.7, z + 0.5 + f.getFrontOffsetZ() * -0.43);
        if (f.getAxis() == EnumFacing.Axis.X) GlStateManager.rotate(90, 0, 1, 0);
        GlStateManager.scale(0.4f, 0.4f, 0.4f);
        RenderHelper.enableStandardItemLighting();
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, light & 0xFFFF, light >> 16 & 0xFFFF);
        Minecraft.getMinecraft().getRenderItem().renderItem(te.filteredItem, ItemCameraTransforms.TransformType.FIXED);
        GlStateManager.popMatrix();
    }

    private static Mesh buildMesh(World world, BeltData data, BlockPos origin, EnumFacing startFacing, EnumFacing endFacing) {
        Mesh m = new Mesh();
        m.data = data;
        m.startFacing = startFacing;
        m.endFacing = endFacing;
        int segments = Math.max(1, (int) Math.ceil(data.totalLength / 0.75f));
        double w = 0.33f;
        Vec3d startDir = SplineUtil.vec(startFacing), endDir = SplineUtil.vec(endFacing);
        Vec3d beginRight = startDir.crossProduct(UP).normalize();
        Vec3d originCenter = SplineUtil.center(origin);
        Vec3d localStart = new Vec3d(0.5, 0.5, 0.5).add(startDir.scale(-0.5));
        Vec3d lastRight = localStart.add(beginRight.scale(w));
        Vec3d lastLeft = localStart.add(beginRight.scale(-w));

        for (int i = 0; i < segments; i++) {
            boolean last = i == segments - 1;
            Vec3d wp = SplineUtil.getPositionOnSpline(data, i / (double) segments);
            Vec3d wn = SplineUtil.getPositionOnSpline(data, (i + 1) / (double) segments);
            Vec3d lp = wp.subtract(originCenter), ln = wn.subtract(originCenter);
            int startLight = world.getCombinedLight(new BlockPos(wp), 0);
            int endLight = world.getCombinedLight(new BlockPos(wn), 0);

            Vec3d cross = ln.subtract(lp).crossProduct(UP).normalize();
            if (last) cross = endDir.crossProduct(UP).normalize();
            Vec3d nextRight = ln.add(cross.scale(w)).addVector(0.5, 0.5, 0.5);
            Vec3d nextLeft = ln.add(cross.scale(-w)).addVector(0.5, 0.5, 0.5);

            double curve = 1 - Math.abs(lastLeft.subtract(lastRight).normalize().dotProduct(nextLeft.subtract(nextRight).normalize()));
            if (curve > 0.025) {
                Vec3d wm = SplineUtil.getPositionOnSpline(data, (i + 0.5) / segments);
                Vec3d lm = wm.subtract(originCenter);
                int midLight = world.getCombinedLight(new BlockPos(wm), 0);
                Vec3d mc = lm.subtract(lp).crossProduct(UP).normalize();
                Vec3d midRight = lm.add(mc.scale(w)).addVector(0.5, 0.5, 0.5);
                Vec3d midLeft = lm.add(mc.scale(-w)).addVector(0.5, 0.5, 0.5);
                addSegment(m, midRight, lastRight, midLeft, lastLeft, 0, 0.5f, startLight, midLight);
                addSegment(m, nextRight, midRight, nextLeft, midLeft, 0.5f, 1, midLight, endLight);
            } else {
                addSegment(m, nextRight, lastRight, nextLeft, lastLeft, 0, 1, startLight, endLight);
            }
            lastRight = nextRight;
            lastLeft = nextLeft;
        }
        return m;
    }

    private static void quad(Mesh m, Vec3d a, double ua, double va, Vec3d b, double ub, double vb, Vec3d c, double uc, double vc,
                             Vec3d d, double ud, double vd, int la, int lb, int lc, int ld) {
        m.verts.add(new double[]{a.x, a.y, a.z, ua, va, b.x, b.y, b.z, ub, vb, c.x, c.y, c.z, uc, vc, d.x, d.y, d.z, ud, vd});
        m.lights.add(new int[]{la, lb, lc, ld});
    }

    private static void addSegment(Mesh m, Vec3d nR, Vec3d lR, Vec3d nL, Vec3d lL, float vS, float vE, int sL, int eL) {
        double skirt = 0.15f;
        Vec3d nRd = nR.addVector(0, -skirt, 0), lRd = lR.addVector(0, -skirt, 0), nLd = nL.addVector(0, -skirt, 0), lLd = lL.addVector(0, -skirt, 0);
        quad(m, nR, 0, vE, nL, 1, vE, lL, 1, vS, lR, 0, vS, eL, eL, sL, sL);
        quad(m, nRd, 2 / 16f, vE, nR, 0, vE, lR, 0, vS, lRd, 2 / 16f, vS, eL, eL, sL, sL);
        quad(m, lLd, 2 / 16f, vS, lL, 0, vS, nL, 0, vE, nLd, 2 / 16f, vE, sL, sL, eL, eL);
        quad(m, lRd, 0, vS, lLd, 1, vS, nLd, 1, vE, nRd, 0, vE, sL, sL, eL, eL);
    }
}
