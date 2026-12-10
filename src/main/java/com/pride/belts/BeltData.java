package com.pride.belts;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/** Port of ChuteBlockEntity.BeltData: the spline of one belt (world coordinates). */
public final class BeltData {
    public final List<Vec3d[]> points;
    public final double totalLength;
    public final double[] segmentLengths;

    private BeltData(List<Vec3d[]> points, double totalLength, double[] segmentLengths) {
        this.points = points;
        this.totalLength = totalLength;
        this.segmentLengths = segmentLengths;
    }

    public static BeltData create(TileChute e) {
        if (e.getWorld() == null || e.getTarget() == null) return null;
        TileEntity t = e.getWorld().getTileEntity(e.getTarget());
        if (!(t instanceof TileChute)) return null;

        Vec3d startDir = SplineUtil.vec(e.getOwnFacing());
        Vec3d endDir = SplineUtil.vec(((TileChute) t).getOwnFacing().getOpposite());
        Vec3d start = SplineUtil.center(e.getPos()).add(startDir.scale(-0.5f));
        Vec3d end = SplineUtil.center(e.getTarget()).add(endDir.scale(0.5f));

        List<Vec3d[]> pts = SplineUtil.getPointPairs(start, startDir, end, endDir, SplineUtil.supportPoints(e.getWorld(), e.getMidPoints()));
        double[] lengths = new double[pts.size() - 1];
        double total = 0;
        for (int i = 0; i < pts.size() - 1; i++) {
            lengths[i] = SplineUtil.getLineLength(pts.get(i)[0], pts.get(i)[1], pts.get(i + 1)[0], pts.get(i + 1)[1]);
            total += lengths[i];
        }
        return new BeltData(pts, total, lengths);
    }
}
