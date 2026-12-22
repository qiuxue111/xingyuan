package com.fireflysword.client.renderer;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

import java.util.OptionalDouble;
import java.util.function.Function;

/**
 * Custom vanilla-shader-backed RenderTypes for Firefly Sword v2.5.0:
 * - GLASS_CRYSTAL: Pure vertex-shaded translucent crystal glass (NO pixelated texture, depth-write OFF
 *   so back facets & internal plasma core shine through the front glass surface!).
 * - ADDITIVE_LIGHT: Pure vertex-shaded true additive volumetric light (SRC_ALPHA, ONE, depth-write OFF,
 *   hardware-interpolated fade to 0 alpha -> zero quad/texture edges!).
 * - ADDITIVE_GLASS_EDGE: Crisp additive glowing crystal bevel rim lines.
 * - additiveGlow(tex): Bilinear-filtered (blur=true) additive optical bloom orb & starlight flare.
 *
 * Uses ONLY vanilla built-in shader shards so Vanilla, Sodium, and Iris all render it cleanly!
 */
public final class FireflyRenderTypes extends RenderType {
	private FireflyRenderTypes(
			String name,
			VertexFormat format,
			VertexFormat.Mode mode,
			int bufferSize,
			boolean affectsCrumbling,
			boolean sortOnUpload,
			Runnable setupState,
			Runnable clearState
	) {
		super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
	}

	/**
	 * Translucent frosted crystal glass pass (alpha blend, depth write OFF, no texture pixelation).
	 */
	public static final RenderType GLASS_CRYSTAL = RenderType.create(
			"firefly_glass_crystal",
			DefaultVertexFormat.POSITION_COLOR,
			VertexFormat.Mode.QUADS,
			1536,
			false,
			true,
			RenderType.CompositeState.builder()
					.setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
					.setWriteMaskState(RenderStateShard.COLOR_WRITE)
					.setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
					.setCullState(RenderStateShard.NO_CULL)
					.createCompositeState(false)
	);

	/**
	 * Pure volumetric additive light pass (SRC_ALPHA, ONE, depth write OFF, zero texture borders).
	 */
	public static final RenderType ADDITIVE_LIGHT = RenderType.create(
			"firefly_additive_light",
			DefaultVertexFormat.POSITION_COLOR,
			VertexFormat.Mode.QUADS,
			1536,
			false,
			true,
			RenderType.CompositeState.builder()
					.setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
					.setWriteMaskState(RenderStateShard.COLOR_WRITE)
					.setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
					.setCullState(RenderStateShard.NO_CULL)
					.createCompositeState(false)
	);

	/**
	 * Additive glowing specular crystal bevel edge lines.
	 */
	public static final RenderType ADDITIVE_GLASS_EDGE = RenderType.create(
			"firefly_additive_glass_edge",
			DefaultVertexFormat.POSITION_COLOR_NORMAL,
			VertexFormat.Mode.LINES,
			1536,
			false,
			false,
			RenderType.CompositeState.builder()
					.setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER)
					.setLineState(new RenderStateShard.LineStateShard(OptionalDouble.of(2.0)))
					.setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
					.setWriteMaskState(RenderStateShard.COLOR_WRITE)
					.setCullState(RenderStateShard.NO_CULL)
					.createCompositeState(false)
	);

	/**
	 * Bilinear-smoothed (blur=true) additive optical bloom orb & diffraction starlight flare.
	 */
	private static final Function<ResourceLocation, RenderType> ADDITIVE_GLOW = Util.memoize(texture ->
			RenderType.create(
					"firefly_additive_glow",
					DefaultVertexFormat.NEW_ENTITY,
					VertexFormat.Mode.QUADS,
					1536,
					false,
					true,
					RenderType.CompositeState.builder()
							.setShaderState(RenderStateShard.RENDERTYPE_EYES_SHADER)
							.setTextureState(new RenderStateShard.TextureStateShard(texture, true, false))
							.setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
							.setWriteMaskState(RenderStateShard.COLOR_WRITE)
							.setCullState(RenderStateShard.NO_CULL)
							.createCompositeState(false)
			)
	);

	public static RenderType additiveGlow(ResourceLocation texture) {
		return ADDITIVE_GLOW.apply(texture);
	}

	/**
	 * 2D GUI translucent crystal glass pass for 1st-person screen-flank charge wings & shards.
	 */
	public static final RenderType GUI_GLASS = RenderType.create(
			"firefly_gui_glass",
			DefaultVertexFormat.POSITION_COLOR,
			VertexFormat.Mode.QUADS,
			1536,
			false,
			false,
			RenderType.CompositeState.builder()
					.setShaderState(RenderStateShard.RENDERTYPE_GUI_OVERLAY_SHADER)
					.setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
					.setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
					.setWriteMaskState(RenderStateShard.COLOR_WRITE)
					.setCullState(RenderStateShard.NO_CULL)
					.createCompositeState(false)
	);

	/**
	 * 2D GUI pure additive light pass (SRC_ALPHA, ONE) for 1st-person peripheral energy bloom & chevrons.
	 */
	public static final RenderType GUI_ADDITIVE = RenderType.create(
			"firefly_gui_additive",
			DefaultVertexFormat.POSITION_COLOR,
			VertexFormat.Mode.QUADS,
			1536,
			false,
			false,
			RenderType.CompositeState.builder()
					.setShaderState(RenderStateShard.RENDERTYPE_GUI_OVERLAY_SHADER)
					.setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
					.setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
					.setWriteMaskState(RenderStateShard.COLOR_WRITE)
					.setCullState(RenderStateShard.NO_CULL)
					.createCompositeState(false)
	);

	/**
	 * 2D GUI bilinear-smoothed additive optical bloom orb & starlight flare for 1st-person screen flanks.
	 */
	private static final Function<ResourceLocation, RenderType> GUI_ADDITIVE_GLOW = Util.memoize(texture ->
			RenderType.create(
					"firefly_gui_additive_glow",
					DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP,
					VertexFormat.Mode.QUADS,
					1536,
					false,
					false,
					RenderType.CompositeState.builder()
							.setShaderState(RenderStateShard.POSITION_COLOR_TEX_LIGHTMAP_SHADER)
							.setTextureState(new RenderStateShard.TextureStateShard(texture, true, false))
							.setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
							.setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
							.setWriteMaskState(RenderStateShard.COLOR_WRITE)
							.setCullState(RenderStateShard.NO_CULL)
							.setLightmapState(RenderStateShard.LIGHTMAP)
							.createCompositeState(false)
			)
	);

	public static RenderType guiAdditiveGlow(ResourceLocation texture) {
		return GUI_ADDITIVE_GLOW.apply(texture);
	}

	/**
	 * Solid opaque 100% self-luminous item RenderType for the sword hilt (depth-write ON, backface cull ON).
	 * Uses RENDERTYPE_ENERGY_SWIRL_SHADER + NO_TRANSPARENCY: routes to Iris HAND_CUTOUT (DRAWBUFFERS:036 opaque hand!)
	 * so it NEVER turns see-through ghostly white under ComplementaryReimagined / Iris shaders!
	 */
	public static final RenderType ITEM_EMISSIVE_HILT = RenderType.create(
			"firefly_item_emissive_hilt",
			DefaultVertexFormat.NEW_ENTITY,
			VertexFormat.Mode.QUADS,
			1536,
			true,
			false,
			RenderType.CompositeState.builder()
					.setShaderState(RenderStateShard.RENDERTYPE_ENERGY_SWIRL_SHADER)
					.setTextureState(new RenderStateShard.TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
					.setTransparencyState(RenderStateShard.NO_TRANSPARENCY)
					.setCullState(RenderStateShard.CULL)
					.setLightmapState(RenderStateShard.LIGHTMAP)
					.setOverlayState(RenderStateShard.OVERLAY)
					.setWriteMaskState(RenderStateShard.COLOR_DEPTH_WRITE)
					.createCompositeState(false)
	);

	/**
	 * Double-sided solid opaque 100% self-luminous item RenderType for the crystal blade & 2D GUI icons.
	 */
	public static final RenderType ITEM_EMISSIVE_BLADE = RenderType.create(
			"firefly_item_emissive_blade",
			DefaultVertexFormat.NEW_ENTITY,
			VertexFormat.Mode.QUADS,
			1536,
			true,
			false,
			RenderType.CompositeState.builder()
					.setShaderState(RenderStateShard.RENDERTYPE_ENERGY_SWIRL_SHADER)
					.setTextureState(new RenderStateShard.TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
					.setTransparencyState(RenderStateShard.NO_TRANSPARENCY)
					.setCullState(RenderStateShard.NO_CULL)
					.setLightmapState(RenderStateShard.LIGHTMAP)
					.setOverlayState(RenderStateShard.OVERLAY)
					.setWriteMaskState(RenderStateShard.COLOR_DEPTH_WRITE)
					.createCompositeState(false)
	);

	/**
	 * Pass-2 Iris HDR additive self-emissive bloom overlay (backface culled, for SAM hilt).
	 * Flushes strictly AFTER Pass-1 opaque (TransparencyType.GENERAL_TRANSPARENT > OPAQUE),
	 * writing pure HDR radiance into R11F_G11F_B10F colortex0 via ProgramId.SpiderEyes (DRAWBUFFERS:0)
	 * while leaving Pass-1 solid depth, colortex3 opacity & colortex6 hand mask completely intact!
	 */
	public static final RenderType ITEM_BLOOM_CULL = RenderType.create(
			"firefly_item_bloom_cull",
			DefaultVertexFormat.NEW_ENTITY,
			VertexFormat.Mode.QUADS,
			1536,
			false,
			false,
			RenderType.CompositeState.builder()
					.setShaderState(RenderStateShard.RENDERTYPE_EYES_SHADER)
					.setTextureState(new RenderStateShard.TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
					.setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
					.setCullState(RenderStateShard.CULL)
					.setWriteMaskState(RenderStateShard.COLOR_WRITE)
					.setLayeringState(RenderStateShard.POLYGON_OFFSET_LAYERING)
					.createCompositeState(false)
	);

	/** Double-sided Pass-2 Iris HDR additive self-emissive bloom overlay for the emerald plasma blade. */
	public static final RenderType ITEM_BLOOM_NOCULL = RenderType.create(
			"firefly_item_bloom_nocull",
			DefaultVertexFormat.NEW_ENTITY,
			VertexFormat.Mode.QUADS,
			1536,
			false,
			false,
			RenderType.CompositeState.builder()
					.setShaderState(RenderStateShard.RENDERTYPE_EYES_SHADER)
					.setTextureState(new RenderStateShard.TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
					.setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
					.setCullState(RenderStateShard.NO_CULL)
					.setWriteMaskState(RenderStateShard.COLOR_WRITE)
					.setLayeringState(RenderStateShard.POLYGON_OFFSET_LAYERING)
					.createCompositeState(false)
	);

	/**
	 * Depth-free translucent cosmic sky-dome veil rendered at Stage.AFTER_SKY to dye the entire sky
	 * into an Abyssal Star-Eclipse during the Ultimate Cataclysm!
	 */
	public static final RenderType SKY_VEIL = RenderType.create(
			"firefly_sky_veil",
			DefaultVertexFormat.POSITION_COLOR,
			VertexFormat.Mode.QUADS,
			1536,
			false,
			false,
			RenderType.CompositeState.builder()
					.setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
					.setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
					.setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
					.setWriteMaskState(RenderStateShard.COLOR_WRITE)
					.setCullState(RenderStateShard.NO_CULL)
					.createCompositeState(false)
	);

	/**
	 * Depth-free additive cosmic aurora & eclipse corona rendered at Stage.AFTER_SKY.
	 */
	public static final RenderType SKY_ADDITIVE = RenderType.create(
			"firefly_sky_additive",
			DefaultVertexFormat.POSITION_COLOR,
			VertexFormat.Mode.QUADS,
			1536,
			false,
			false,
			RenderType.CompositeState.builder()
					.setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
					.setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
					.setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
					.setWriteMaskState(RenderStateShard.COLOR_WRITE)
					.setCullState(RenderStateShard.NO_CULL)
					.createCompositeState(false)
	);
}
