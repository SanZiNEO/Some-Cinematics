package com.immersivecinematics.some_cinematics.client;

import com.immersivecinematics.some_cinematics.api.CaptureMode;
import com.immersivecinematics.some_cinematics.generation.CaptureRequest;
import com.immersivecinematics.some_cinematics.generation.CaptureRequest.Subject;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.UUID;

final class Subjects {
    private Subjects() {}

    static boolean passenger(LocalPlayer player) {
        return player.getVehicle() != null && player.getVehicle().getControllingPassenger() != player;
    }

    static Entity find(LocalPlayer player, UUID identity, double radius) {
        for (Entity entity : player.clientLevel.entitiesForRendering()) {
            if (entity.getUUID().equals(identity) && entity.isAlive() && !entity.isInvisibleTo(player)
                    && player.distanceToSqr(entity) <= radius * radius) return entity;
        }
        return null;
    }

    static Subject resolve(LocalPlayer player, CaptureMode mode, int radius, UUID identity) {
        if (mode == CaptureMode.AFK || mode == CaptureMode.MANUAL) {
            return player.level().getEntities(player, player.getBoundingBox().inflate(15), entity ->
                    (entity instanceof Animal || entity instanceof Boat || entity instanceof AbstractMinecart)
                            && entity.isAlive() && !entity.isInvisibleTo(player) && player.distanceToSqr(entity) <= 225).stream()
                    .sorted(Comparator.comparingDouble((Entity entity) -> player.distanceToSqr(entity) - (entity.hasCustomName() ? 150 : 0))
                            .thenComparing(Entity::getUUID))
                    .limit(6).filter(player::hasLineOfSight).findFirst()
                    .map(entity -> frame(entity, entity.getBoundingBox(), entity.getYRot())).orElse(null);
        }
        if (mode == CaptureMode.DREAM) {
            BlockPos pos = player.blockPosition();
            for (BlockPos block : BlockPos.betweenClosed(pos.offset(-2, -1, -2), pos.offset(2, 1, 2))) {
                if (player.level().getBlockState(block).is(BlockTags.BEDS)) return frame(null, new AABB(block), player.getYRot());
            }
            return null;
        }
        if (mode == CaptureMode.GROUP) {
            AABB box = player.getBoundingBox();
            var members = new java.util.ArrayList<CaptureRequest.Member>();
            members.add(member(player));
            for (var other : player.clientLevel.players()) {
                if (other != player && other.isAlive() && !other.isSpectator() && !other.isInvisibleTo(player)
                        && player.distanceToSqr(other) <= 144 && player.hasLineOfSight(other)) {
                    box = box.minmax(other.getBoundingBox());
                    members.add(member(other));
                }
            }
            Vec3 center = box.getCenter();
            return new Subject(null, center.x, center.y, center.z, center.x, center.y, center.z,
                    box.getXsize(), box.getYsize(), box.getZsize(), player.getYRot(), members);
        }
        if (mode == CaptureMode.RIDE && passenger(player)) {
            Entity vehicle = player.getVehicle();
            return frame(vehicle, vehicle.getBoundingBox().minmax(player.getBoundingBox()), vehicle.getYRot() + 65);
        }
        if (mode != CaptureMode.ENTITY && mode != CaptureMode.DUEL) return null;
        Entity target = identity == null ? pointed(player, radius) : find(player, identity, radius);
        if (target == null && identity == null && mode == CaptureMode.DUEL) {
            target = player.level().getEntities(player, player.getBoundingBox().inflate(radius), entity ->
                    entity instanceof LivingEntity && entity.isAlive() && !entity.isSpectator() && !entity.isInvisibleTo(player)
                            && player.distanceToSqr(entity) <= radius * radius && player.hasLineOfSight(entity)).stream()
                    .max(Comparator.comparingDouble(Subjects::presence).thenComparing(Entity::getUUID)).orElse(null);
        }
        if (target == null || !player.hasLineOfSight(target)) return null;
        return frame(target, target.getBoundingBox(), target.getYRot());
    }

    private static CaptureRequest.Member member(Entity entity) {
        return new CaptureRequest.Member(entity.getX(), entity.getY(), entity.getZ(), entity.getBbWidth(), entity.getBbHeight());
    }

    private static double presence(Entity entity) {
        AABB box = entity.getBoundingBox();
        double size = Math.sqrt(box.getXsize() * box.getXsize() + box.getYsize() * box.getYsize() + box.getZsize() * box.getZsize());
        return Math.max(size / 2, entity instanceof LivingEntity living ? Math.sqrt(living.getMaxHealth() / 20) : 0);
    }

    private static Entity pointed(LocalPlayer player, int radius) {
        Vec3 from = player.getEyePosition();
        Vec3 end = player.pick(radius, 1, false).getLocation();
        var hit = ProjectileUtil.getEntityHitResult(player, from, end, new AABB(from, end).inflate(1),
                entity -> entity.isAlive() && entity.isPickable() && !entity.isSpectator() && !entity.isInvisibleTo(player), from.distanceToSqr(end));
        return hit == null ? null : hit.getEntity();
    }

    private static Subject frame(Entity entity, AABB box, double yaw) {
        Vec3 center = box.getCenter();
        Vec3 origin = entity == null ? center : entity.position();
        return new Subject(entity == null ? null : entity.getUUID(), origin.x, origin.y, origin.z, center.x, center.y, center.z,
                box.getXsize(), box.getYsize(), box.getZsize(), yaw);
    }
}
