package net.trique.mythicupgrades.util;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.ProtectionEnchantment;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Radius-2 burst that matches {@code ExplosionInteraction.NONE}: same entity
 * damage and knockback, same client explosion packet, no block ray march,
 * and no damage to dropped items.
 */
public final class MythicBurstExplosions {

    private static final float RADIUS = 2.0F;

    private MythicBurstExplosions() {}

    public static void explodeWithoutItemDamage(ServerLevel level, Entity source, double x, double y, double z) {
        level.gameEvent(source, GameEvent.EXPLODE, new Vec3(x, y, z));

        float reach = RADIUS * 2.0F;
        int minX = Mth.floor(x - (double) reach - 1.0D);
        int maxX = Mth.floor(x + (double) reach + 1.0D);
        int minY = Mth.floor(y - (double) reach - 1.0D);
        int maxY = Mth.floor(y + (double) reach + 1.0D);
        int minZ = Mth.floor(z - (double) reach - 1.0D);
        int maxZ = Mth.floor(z + (double) reach + 1.0D);
        List<Entity> entities = level.getEntities(source, new AABB(minX, minY, minZ, maxX, maxY, maxZ));

        LivingEntity indirect = source instanceof LivingEntity living ? living : null;
        DamageSource damage = level.damageSources().explosion(source, indirect);
        Vec3 origin = new Vec3(x, y, z);
        Map<Player, Vec3> hitPlayers = new HashMap<>();

        for (int i = 0; i < entities.size(); i++) {
            Entity entity = entities.get(i);
            if (entity instanceof ItemEntity || entity.ignoreExplosion()) {
                continue;
            }
            double scaledDistance = Math.sqrt(entity.distanceToSqr(origin)) / (double) reach;
            if (scaledDistance > 1.0D) {
                continue;
            }
            double dx = entity.getX() - x;
            double dy = (entity instanceof PrimedTnt ? entity.getY() : entity.getEyeY()) - y;
            double dz = entity.getZ() - z;
            double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (length == 0.0D) {
                continue;
            }
            dx /= length;
            dy /= length;
            dz /= length;
            double exposure = (1.0D - scaledDistance) * (double) Explosion.getSeenPercent(origin, entity);
            entity.hurt(damage, (float) ((int) ((exposure * exposure + exposure) / 2.0D * 7.0D * (double) reach + 1.0D)));
            double knockback = entity instanceof LivingEntity living
                    ? ProtectionEnchantment.getExplosionKnockbackAfterDampener(living, exposure)
                    : exposure;
            dx *= knockback;
            dy *= knockback;
            dz *= knockback;
            Vec3 push = new Vec3(dx, dy, dz);
            entity.setDeltaMovement(entity.getDeltaMovement().add(push));
            if (entity instanceof Player player
                    && !player.isSpectator()
                    && (!player.isCreative() || !player.getAbilities().flying)) {
                hitPlayers.put(player, push);
            }
        }

        List<BlockPos> noBlocks = List.of();
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(x, y, z) < 4096.0D) {
                player.connection.send(new ClientboundExplodePacket(x, y, z, RADIUS, noBlocks, hitPlayers.get(player)));
            }
        }
    }
}
