package com.arisgear.item;

import com.arisgear.util.ArisTextGradient;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;

/**
 * Aris's high-mobility electromagnetic railgun ("Sword of Light").
 * Right-click discharges a high-velocity cyan-white electromagnetic beam without destroying terrain.
 */
public class ArisRailgunItem extends Item {
    private static final double RANGE = 48.0;
    private static final float BEAM_DAMAGE = 14.0F;
    private static final int COOLDOWN_TICKS = 14;
    private static final DustParticleOptions CYAN_DUST = new DustParticleOptions(new Vector3f(0.18F, 0.86F, 1.00F), 1.15F);
    private static final DustParticleOptions WHITE_DUST = new DustParticleOptions(new Vector3f(0.95F, 0.99F, 1.00F), 0.85F);

    public ArisRailgunItem(Properties properties) {
        super(properties);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.CROSSBOW;
    }

    @Override
    public Component getName(ItemStack stack) {
        return ArisTextGradient.cyberTranslated(this.getDescriptionId(stack), true, 0.0F, true);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.pass(stack);
        }

        player.getCooldowns().addCooldown(this, COOLDOWN_TICKS);

        if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
            Vec3 eye = player.getEyePosition();
            Vec3 look = player.getLookAngle().normalize();
            Vec3 right = look.cross(new Vec3(0, 1, 0));
            if (right.lengthSqr() < 1e-4) {
                right = new Vec3(1, 0, 0);
            } else {
                right = right.normalize();
            }
            double sideSign = (hand == InteractionHand.MAIN_HAND) ? 1.0 : -1.0;
            Vec3 muzzle = eye.add(look.scale(0.85)).add(right.scale(0.28 * sideSign)).add(0, -0.14, 0);
            Vec3 end = eye.add(look.scale(RANGE));

            HitResult blockHit = level.clip(new ClipContext(
                    eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
            ));
            double maxDist = blockHit.getType() == HitResult.Type.MISS ? RANGE : eye.distanceTo(blockHit.getLocation());
            Vec3 clippedEnd = eye.add(look.scale(maxDist));

            AABB searchBox = player.getBoundingBox().expandTowards(look.scale(maxDist)).inflate(1.2);
            EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                    level, player, eye, clippedEnd, searchBox,
                    e -> !e.isSpectator() && e.isPickable() && e instanceof LivingEntity && e != player
            );

            Vec3 impact = clippedEnd;
            if (entityHit != null) {
                Entity target = entityHit.getEntity();
                impact = entityHit.getLocation();
                if (target instanceof LivingEntity living) {
                    living.hurt(player.damageSources().playerAttack(player), BEAM_DAMAGE);
                    living.push(look.x * 0.65, 0.22, look.z * 0.65);
                }
            }

            spawnBeamVfx(serverLevel, muzzle, impact);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.9F, 1.75F);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 0.7F, 1.55F);

            if (!player.getAbilities().instabuild) {
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            }
        }

        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    private static void spawnBeamVfx(ServerLevel level, Vec3 start, Vec3 end) {
        Vec3 delta = end.subtract(start);
        double dist = delta.length();
        int steps = Math.max(8, Math.min(120, (int) (dist * 3.0)));
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double x = start.x + delta.x * t;
            double y = start.y + delta.y * t;
            double z = start.z + delta.z * t;
            level.sendParticles(WHITE_DUST, x, y, z, 1, 0.015, 0.015, 0.015, 0.0);
            if ((i & 1) == 0) {
                level.sendParticles(CYAN_DUST, x, y, z, 1, 0.045, 0.045, 0.045, 0.0);
            }
            if (i % 6 == 0) {
                level.sendParticles(ParticleTypes.END_ROD, x, y, z, 1, 0.02, 0.02, 0.02, 0.01);
            }
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, 18, 0.25, 0.25, 0.25, 0.12);
        level.sendParticles(CYAN_DUST, end.x, end.y, end.z, 14, 0.30, 0.30, 0.30, 0.02);
        level.sendParticles(WHITE_DUST, end.x, end.y, end.z, 10, 0.18, 0.18, 0.18, 0.02);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.railgun.tagline", false, 1.0F, true));
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.railgun.skill", false, 2.0F, true));
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.railgun.stats", false, 3.0F, true));
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.railgun.pose", false, 4.0F, true));
    }
}
