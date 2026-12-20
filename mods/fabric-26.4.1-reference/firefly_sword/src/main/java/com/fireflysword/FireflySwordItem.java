package com.fireflysword;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Consumer;

public class FireflySwordItem extends Item {
	public FireflySwordItem(Properties properties) {
		super(properties);
	}

	@Override
	public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
		super.postHurtEnemy(stack, target, attacker);
		if (target.level() instanceof ServerLevel serverLevel) {
			target.igniteForSeconds(2.0F);
			double cx = target.getX();
			double cy = target.getY() + target.getBbHeight() * 0.55;
			double cz = target.getZ();
			serverLevel.sendParticles(ParticleTypes.FIREFLY, cx, cy, cz, 14, 0.35, 0.45, 0.35, 0.04);
			serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, cx, cy, cz, 7, 0.25, 0.30, 0.25, 0.03);
		}
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		player.getCooldowns().addCooldown(stack, 24);
		player.swing(hand, FireflySwordMod.SKILL_SWING, true);

		if (level instanceof ServerLevel serverLevel) {
			Vec3 eye = player.getEyePosition().add(0.0, -0.22, 0.0);
			Vec3 look = player.getLookAngle().normalize();
			float yaw = player.getYRot();
			float pitch = player.getXRot();

			// Trailing Firefly sparks around the slash plane (twin 3D X-crescents now spawn synced to cut-launch on client!)
			Vec3 sparkPos = eye.add(look.scale(2.1));
			serverLevel.sendParticles(ParticleTypes.FIREFLY, sparkPos.x, sparkPos.y, sparkPos.z, 22, 1.15, 0.65, 1.15, 0.04);
			serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, sparkPos.x, sparkPos.y, sparkPos.z, 10, 0.95, 0.45, 0.95, 0.03);

			// Forward cone slash damage (4.4 blocks reach)
			Vec3 center = eye.add(look.scale(2.3));
			AABB box = AABB.ofSize(center, 4.8, 3.0, 4.8);
			List<LivingEntity> targets = serverLevel.getEntitiesOfClass(
					LivingEntity.class,
					box,
					e -> e != player && e.isAlive() && !e.isAlliedTo(player)
			);
			for (LivingEntity target : targets) {
				Vec3 toTarget = target.getBoundingBox().getCenter().subtract(eye);
				double dist = toTarget.length();
				if (dist <= 4.5 && (dist < 0.8 || toTarget.normalize().dot(look) > 0.32)) {
					target.hurtServer(serverLevel, player.damageSources().playerAttack(player), 7.5F);
					target.igniteForSeconds(2.5F);
					target.push(look.x * 0.48, 0.20, look.z * 0.48);
					serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
							target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
							9, 0.3, 0.35, 0.3, 0.05);
				}
			}

			serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.95F, 1.05F);
			serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.35F);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay tooltipDisplay,
			Consumer<Component> tooltipAdder, TooltipFlag flag) {
		tooltipAdder.accept(Component.translatable("item.firefly_sword.firefly_sword.tooltip")
				.withStyle(ChatFormatting.AQUA));
		tooltipAdder.accept(Component.translatable("item.firefly_sword.firefly_sword.skill_tip")
				.withStyle(ChatFormatting.GRAY));
	}
}
