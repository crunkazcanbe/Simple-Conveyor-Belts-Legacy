package com.pride.belts;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/** Port of rearth.belts.util.SplineUtil. A "point" is Vec3d[]{position, tangent}. */
public final class SplineUtil {

    private SplineUtil() {
    }

    public static Vec3d center(BlockPos p) {
        return new Vec3d(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
    }

    public static Vec3d vec(EnumFacing f) {
        return new Vec3d(f.getFrontOffsetX(), f.getFrontOffsetY(), f.getFrontOffsetZ());
    }

    /** Supports that still exist, as {center, facing vector}. */
    public static List<Vec3d[]> supportPoints(World world, List<BlockPos> positions) {
        List<Vec3d[]> res = new ArrayList<>();
        for (BlockPos p : positions) {
            IBlockState s = world.getBlockState(p);
            if (s.getBlock() == SimpleBelts.SUPPORT)
                res.add(new Vec3d[]{center(p), vec(s.getValue(BlockSupport.FACING))});
        }
        return res;
    }

    public static Vec3d getPositionOnSpline(BeltData data, double t) {
        return getPositionOnSpline(data.points, data.totalLength, data.segmentLengths, t);
    }

    public static Vec3d getPositionOnSpline(Vec3d start, Vec3d startDir, Vec3d end, Vec3d endDir, List<Vec3d[]> middlePoints, double t) {
        List<Vec3d[]> all = getPointPairs(start, startDir, end, endDir, middlePoints);
        double[] lengths = new double[all.size() - 1];
        double total = 0;
        for (int i = 0; i < all.size() - 1; i++) {
            lengths[i] = getLineLength(all.get(i)[0], all.get(i)[1], all.get(i + 1)[0], all.get(i + 1)[1]);
            total += lengths[i];
        }
        return getPositionOnSpline(all, total, lengths, t);
    }

    public static Vec3d getPositionOnSpline(List<Vec3d[]> allPoints, double totalLength, double[] segmentLengths, double t) {
        t = Math.max(0, Math.min(1, t));
        double target = totalLength * t;
        double traversed = 0;
        for (int i = 0; i < allPoints.size() - 1; i++) {
            double seg = segmentLengths[i];
            if (target < traversed + seg) {
                Vec3d[] from = allPoints.get(i);
                Vec3d[] to = allPoints.get(i + 1);
                double mapped = remapProgress((target - traversed) / seg);
                return getPointOnHermiteSpline(from[0], from[1].scale(seg * 1.5f), to[0], to[1].scale(seg * 1.5f), mapped);
            }
            traversed += seg;
        }
        return allPoints.get(allPoints.size() - 1)[0];
    }

    private static double remapProgress(double x) {
        return 0.4791667 * x + 1.5625 * x * x - 1.041667 * x * x * x;
    }

    public static double getLineLength(Vec3d from, Vec3d fromTangent, Vec3d to, Vec3d toTangent) {
        double approx = from.distanceTo(to);
        if (fromTangent.squareDistanceTo(toTangent) < 0.1) approx += 1;
        Vec3d a = fromTangent.scale(approx), b = toTangent.scale(approx);
        Vec3d mA = getPointOnHermiteSpline(from, a, to, b, 0.33f);
        Vec3d mB = getPointOnHermiteSpline(from, a, to, b, 0.66f);
        return from.distanceTo(mA) + mA.distanceTo(mB) + mB.distanceTo(to);
    }

    public static double getTotalLength(List<Vec3d[]> points) {
        double res = 0;
        for (int i = 0; i < points.size() - 1; i++)
            res += getLineLength(points.get(i)[0], points.get(i)[1], points.get(i + 1)[0], points.get(i + 1)[1]);
        return res;
    }

    /** Orients each support's tangent towards the travel direction. */
    public static List<Vec3d[]> getPointPairs(Vec3d start, Vec3d startDir, Vec3d end, Vec3d endDir, List<Vec3d[]> middlePoints) {
        List<Vec3d[]> res = new ArrayList<>();
        res.add(new Vec3d[]{start, startDir});
        Vec3d currentFrom = start.add(startDir.scale(0.3f));
        for (Vec3d[] pair : middlePoints) {
            if (pair[0].equals(end)) {
                res.add(new Vec3d[]{end, endDir});
                return res;
            }
            double distA = currentFrom.distanceTo(pair[0].add(pair[1]));
            double distB = currentFrom.distanceTo(pair[0].subtract(pair[1]));
            Vec3d toDir = distA > distB ? pair[1] : pair[1].scale(-1);
            currentFrom = pair[0].add(toDir.scale(-0.3f));
            res.add(new Vec3d[]{pair[0], toDir});
        }
        res.add(new Vec3d[]{end, endDir});
        return res;
    }

    public static Vec3d getPointOnHermiteSpline(Vec3d pA, Vec3d tA, Vec3d pB, Vec3d tB, double t) {
        if (t < 0) t = 0;
        if (t > 1) t = 1;
        double t2 = t * t, t3 = t2 * t;
        double h00 = 2 * t3 - 3 * t2 + 1, h10 = t3 - 2 * t2 + t, h01 = -2 * t3 + 3 * t2, h11 = t3 - t2;
        return new Vec3d(
                h00 * pA.x + h10 * tA.x + h01 * pB.x + h11 * tB.x,
                h00 * pA.y + h10 * tA.y + h01 * pB.y + h11 * tB.y,
                h00 * pA.z + h10 * tA.z + h01 * pB.z + h11 * tB.z);
    }

    public static Vec3d lerp(Vec3d a, Vec3d b, double f) {
        return new Vec3d(a.x + f * (b.x - a.x), a.y + f * (b.y - a.y), a.z + f * (b.z - a.z));
    }

    /** Port of MathHelpers.rotateVoxelShape for floor-attached horizontal blocks (model faces NORTH). */
    public static net.minecraft.util.math.AxisAlignedBB rotate(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, EnumFacing f) {
        switch (f) {
            case SOUTH: return new net.minecraft.util.math.AxisAlignedBB(1 - maxX, minY, 1 - maxZ, 1 - minX, maxY, 1 - minZ);
            case EAST: return new net.minecraft.util.math.AxisAlignedBB(1 - maxZ, minY, minX, 1 - minZ, maxY, maxX);
            case WEST: return new net.minecraft.util.math.AxisAlignedBB(minZ, minY, 1 - maxX, maxZ, maxY, 1 - minX);
            default: return new net.minecraft.util.math.AxisAlignedBB(minX, minY, minZ, maxX, maxY, maxZ);
        }
    }
}
