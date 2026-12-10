package com.pride.belts;

import net.minecraft.block.material.EnumPushReaction;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MoverType;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Port of rearth.belts.collision.BeltCollisionRegistry: thin slabs along every belt that entities stand on
 * (fed into Forge's GetCollisionBoxesEvent instead of upstream's mixin) and that carry them along.
 */
public final class BeltCollisionRegistry {

    private static final double SAMPLE_LENGTH = 0.2;
    private static final double BELT_HALF_WIDTH = 0.33;
    private static final double BELT_THICKNESS = 0.1;
    private static final double BELT_SURFACE_OFFSET = -2 / 16d + 0.08;
    private static final double CONTACT_HEIGHT_BELOW = 0.08;
    private static final double CONTACT_HEIGHT_ABOVE = 0.12;
    private static final Vec3d UP = new Vec3d(0, 1, 0);

    // client and server world share this map in single player -> synchronized; inner data is per world/thread
    private static final Map<World, LevelData> LEVEL_DATA = Collections.synchronizedMap(new WeakHashMap<World, LevelData>());

    private BeltCollisionRegistry() {
    }

    public static void register(TileChute te) {
        BeltData data = te.getBeltData();
        if (te.getWorld() == null || data == null || te.getTarget() == null) return;
        LevelData ld;
        synchronized (LEVEL_DATA) {
            ld = LEVEL_DATA.get(te.getWorld());
            if (ld == null) LEVEL_DATA.put(te.getWorld(), ld = new LevelData());
        }
        Belt cur = ld.belts.get(te.getPos());
        if (cur != null && cur.source == data && cur.speed == te.getBeltSpeed()) return;
        ld.belts.put(te.getPos().toImmutable(), createBelt(data, te.getBeltSpeed()));
        ld.rebuildIndex();
    }

    public static void unregister(TileChute te) {
        if (te.getWorld() == null) return;
        LevelData ld = LEVEL_DATA.get(te.getWorld());
        if (ld == null || ld.belts.remove(te.getPos()) == null) return;
        if (ld.belts.isEmpty()) LEVEL_DATA.remove(te.getWorld());
        else ld.rebuildIndex();
    }

    public static void addCollisionBoxes(World world, AxisAlignedBB query, List<AxisAlignedBB> out) {
        LevelData ld = LEVEL_DATA.get(world);
        if (ld != null) ld.collect(query, out);
    }

    public static void moveServerEntities(World world) {
        if (world.isRemote) return;
        LevelData ld = LEVEL_DATA.get(world);
        if (ld == null) return;

        Map<Entity, Contact> contacts = new IdentityHashMap<>();
        for (Belt belt : ld.belts.values()) {
            for (Entity e : world.getEntitiesWithinAABB(Entity.class, belt.bounds.grow(0.5, 0.4, 0.5), BeltCollisionRegistry::canBeMoved)) {
                Contact c = belt.findContact(e);
                if (c == null) continue;
                Contact prev = contacts.get(e);
                if (prev == null || c.distSq < prev.distSq) contacts.put(e, c);
            }
        }
        for (Map.Entry<Entity, Contact> en : contacts.entrySet()) {
            Entity e = en.getKey();
            Vec3d m = en.getValue().tangent.scale(en.getValue().speed / 20d);
            e.move(MoverType.SELF, m.x, m.y, m.z);
            e.fallDistance = 0;
        }
    }

    public static void moveLocalPlayer(World world, EntityPlayer player) {
        if (!world.isRemote || player.isSpectator()) return;
        LevelData ld = LEVEL_DATA.get(world);
        if (ld == null) return;

        Contact closest = null;
        for (Belt belt : ld.belts.values()) {
            if (!belt.bounds.grow(0.5, 0.4, 0.5).intersects(player.getEntityBoundingBox())) continue;
            Contact c = belt.findContact(player);
            if (c != null && (closest == null || c.distSq < closest.distSq)) closest = c;
        }
        if (closest == null) return;

        double target = closest.speed / 20d;
        double current = player.motionX * closest.tangent.x + player.motionY * closest.tangent.y + player.motionZ * closest.tangent.z;
        if (current < target) {
            Vec3d add = closest.tangent.scale(target - current);
            player.motionX += add.x;
            player.motionY += add.y;
            player.motionZ += add.z;
        }
        player.fallDistance = 0;
    }

    private static boolean canBeMoved(Entity e) {
        return e != null && e.isEntityAlive() && !e.noClip && !e.isRiding() && !(e instanceof EntityPlayer)
                && e.getPushReaction() != EnumPushReaction.IGNORE;
    }

    private static Vec3d surface(Vec3d p) {
        return p.addVector(0, BELT_SURFACE_OFFSET, 0);
    }

    private static Belt createBelt(BeltData data, double speed) {
        int count = Math.max(1, (int) Math.ceil(data.totalLength / SAMPLE_LENGTH));
        List<Vec3d[]> segments = new ArrayList<>(count);
        List<AxisAlignedBB> slabs = new ArrayList<>(count);
        AxisAlignedBB bounds = null;

        Vec3d from = surface(SplineUtil.getPositionOnSpline(data, 0));
        for (int i = 0; i < count; i++) {
            Vec3d to = surface(SplineUtil.getPositionOnSpline(data, (i + 1d) / count));
            Vec3d tangent = to.subtract(from);
            if (tangent.lengthSquared() < 1.0E-8) {
                from = to;
                continue;
            }
            Vec3d nt = tangent.normalize();
            Vec3d right = nt.crossProduct(UP);
            if (right.lengthSquared() < 1.0E-8) right = new Vec3d(1, 0, 0);
            right = right.normalize().scale(BELT_HALF_WIDTH);

            AxisAlignedBB slab = slabAround(from, to, right);
            slabs.add(slab);
            segments.add(new Vec3d[]{from, to, nt});
            bounds = bounds == null ? slab : bounds.union(slab);
            from = to;
        }
        if (bounds == null) {
            Vec3d p = surface(SplineUtil.getPositionOnSpline(data, 0));
            bounds = new AxisAlignedBB(p, p).grow(BELT_HALF_WIDTH, BELT_THICKNESS, BELT_HALF_WIDTH);
        }
        return new Belt(data, speed, segments, slabs, bounds);
    }

    private static AxisAlignedBB slabAround(Vec3d from, Vec3d to, Vec3d right) {
        Vec3d a = from.add(right), b = from.subtract(right), c = to.add(right), d = to.subtract(right);
        return new AxisAlignedBB(
                Math.min(Math.min(a.x, b.x), Math.min(c.x, d.x)), Math.min(from.y, to.y) - BELT_THICKNESS, Math.min(Math.min(a.z, b.z), Math.min(c.z, d.z)),
                Math.max(Math.max(a.x, b.x), Math.max(c.x, d.x)), Math.max(from.y, to.y), Math.max(Math.max(a.z, b.z), Math.max(c.z, d.z)));
    }

    /** segment = {from, to, normalized tangent} */
    private static Contact segmentContact(Vec3d[] seg, Entity entity, double speed) {
        Vec3d from = seg[0], to = seg[1];
        Vec3d feet = new Vec3d(entity.posX, entity.getEntityBoundingBox().minY, entity.posZ);
        Vec3d s = to.subtract(from);
        double hLenSq = s.x * s.x + s.z * s.z;
        double progress = hLenSq > 1.0E-8
                ? ((feet.x - from.x) * s.x + (feet.z - from.z) * s.z) / hLenSq
                : (feet.y - from.y) / s.y;
        progress = Math.max(0, Math.min(1, progress));

        Vec3d surface = SplineUtil.lerp(from, to, progress);
        double heightDiff = feet.y - Math.max(from.y, to.y);
        if (heightDiff < -CONTACT_HEIGHT_BELOW || heightDiff > CONTACT_HEIGHT_ABOVE) return null;

        double dx = feet.x - surface.x, dz = feet.z - surface.z;
        double hDistSq = dx * dx + dz * dz;
        double width = BELT_HALF_WIDTH + Math.min(entity.width * 0.5, 0.35);
        if (hDistSq > width * width) return null;
        double sh = feet.y - surface.y;
        return new Contact(seg[2], speed, hDistSq + sh * sh);
    }

    private static final class Contact {
        final Vec3d tangent;
        final double speed, distSq;

        Contact(Vec3d tangent, double speed, double distSq) {
            this.tangent = tangent;
            this.speed = speed;
            this.distSq = distSq;
        }
    }

    private static final class Belt {
        final BeltData source;
        final double speed;
        final List<Vec3d[]> segments;
        final List<AxisAlignedBB> slabs;
        final AxisAlignedBB bounds;

        Belt(BeltData source, double speed, List<Vec3d[]> segments, List<AxisAlignedBB> slabs, AxisAlignedBB bounds) {
            this.source = source;
            this.speed = speed;
            this.segments = segments;
            this.slabs = slabs;
            this.bounds = bounds;
        }

        Contact findContact(Entity e) {
            Contact best = null;
            for (Vec3d[] seg : segments) {
                Contact c = segmentContact(seg, e, speed);
                if (c != null && (best == null || c.distSq < best.distSq)) best = c;
            }
            return best;
        }
    }

    private static final class LevelData {
        final Map<BlockPos, Belt> belts = new HashMap<>();
        final Map<Long, List<AxisAlignedBB>> sections = new HashMap<>();

        void rebuildIndex() {
            sections.clear();
            for (Belt b : belts.values())
                for (AxisAlignedBB slab : b.slabs)
                    for (long key : sectionKeys(slab))
                        sections.computeIfAbsent(key, k -> new ArrayList<>()).add(slab);
        }

        void collect(AxisAlignedBB query, List<AxisAlignedBB> out) {
            AxisAlignedBB q = query.grow(1.0E-7);
            Map<AxisAlignedBB, Boolean> seen = new IdentityHashMap<>();
            for (long key : sectionKeys(q)) {
                List<AxisAlignedBB> list = sections.get(key);
                if (list == null) continue;
                for (AxisAlignedBB slab : list)
                    if (slab.intersects(q) && seen.put(slab, Boolean.TRUE) == null) out.add(slab);
            }
        }

        static List<Long> sectionKeys(AxisAlignedBB b) {
            List<Long> keys = new ArrayList<>();
            int x0 = (int) Math.floor(b.minX) >> 4, y0 = (int) Math.floor(b.minY) >> 4, z0 = (int) Math.floor(b.minZ) >> 4;
            int x1 = (int) Math.floor(b.maxX) >> 4, y1 = (int) Math.floor(b.maxY) >> 4, z1 = (int) Math.floor(b.maxZ) >> 4;
            for (int x = x0; x <= x1; x++)
                for (int y = y0; y <= y1; y++)
                    for (int z = z0; z <= z1; z++)
                        keys.add(new BlockPos(x, y, z).toLong());
            return keys;
        }
    }
}
