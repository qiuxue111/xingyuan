package com.fireflysword.client;

import com.fireflysword.FireflySwordMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;

public class FireflySwordClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ParticleProviderRegistry.getInstance().register(
				FireflySwordMod.FIREFLY_SLASH_PARTICLE,
				FireflySlashParticle.Provider::new
		);
	}
}
