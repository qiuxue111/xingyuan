package com.cyrenebow.client.renderer;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Function;

/**
 * Pure vanilla-shader-backed RenderTypes for Cyrene's Bow (Sodium, Iris, ImmediatelyFast & YSM 2.6.5 safe).
 */
public final class CyreneRenderTypes extends RenderType {
    private CyreneRenderTypes(
            String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
            boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState
    ) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
    }

    /**
     * Solid opaque 100% self-luminous item RenderType (Vanilla, Sodium & Iris/ComplementaryReimagined safe!):
     * Uses RENDERTYPE_ENERGY_SWIRL_SHADER + NO_TRANSPARENCY + LIGHTMAP:
     * - Vanilla/Sodium: 100% unlit, alpha-cutout (<0.1 discard), crisp solid colors
     * - Iris Shaders: routes to HAND_CUTOUT (gbuffers_hand DRAWBUFFERS:036 opaque hand mask!) & ENTITIES_CUTOUT
     *   with LightingModel.LIGHTMAP (no directional shadow darkening, zero see-through ghostly white wash-out!).
     */
    public static final RenderType ITEM_EMISSIVE_BODY = RenderType.create(
            "cyrene_item_emissive_body",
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

    /** Double-sided solid opaque 100% self-luminous item RenderType for bow wings, prism, string & 2D GUI icons. */
    public static final RenderType ITEM_EMISSIVE_WINGS = RenderType.create(
            "cyrene_item_emissive_wings",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            2048,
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

    /** Iris-safe solid emissive body pass alias. */
    public static final RenderType ITEM_SOFT_EMISSIVE_BODY = RenderType.create(
            "cyrene_item_soft_emissive_body",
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

    /** Iris-safe double-sided emissive wing pass alias (marks non-prism body/wings for Pass-2 bloom calibration). */
    public static final RenderType ITEM_SOFT_EMISSIVE_WINGS = RenderType.create(
            "cyrene_item_soft_emissive_wings",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            2048,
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
     * Pass-2 Iris HDR additive self-emissive bloom overlay (backface culled):
     * Flushes strictly AFTER Pass-1 opaque (TransparencyType.GENERAL_TRANSPARENT > OPAQUE),
     * routes to Iris ProgramId.SpiderEyes (DRAWBUFFERS:0, SRC_ALPHA, ONE) writing pure HDR radiance
     * into R11F_G11F_B10F colortex0 while preserving Pass-1 solid depth, colortex3 opacity & colortex6 hand mask!
     */
    public static final RenderType ITEM_BLOOM_CULL = RenderType.create(
            "cyrene_item_bloom_cull",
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

    /** Double-sided Pass-2 Iris HDR additive self-emissive bloom overlay for wings, prism, and bowstring. */
    public static final RenderType ITEM_BLOOM_NOCULL = RenderType.create(
            "cyrene_item_bloom_nocull",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            2048,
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

    /** Pure additive 3D energy ribbon/starburst/arrow beam pass (SRC_ALPHA, ONE). */
    public static final RenderType ADDITIVE_VFX = RenderType.create(
            "cyrene_additive_vfx",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false)
    );

    /** Smooth translucent 3D crystal dome/ring pass for Elysium Domain & Nova. */
    public static final RenderType TRANSLUCENT_DOMAIN = RenderType.create(
            "cyrene_translucent_domain",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false)
    );

    /** 2D GUI additive ribbon pass. */
    public static final RenderType GUI_ADDITIVE = RenderType.create(
            "cyrene_gui_additive",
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

    /** 2D GUI bilinear additive optical glow orb & 4-point starlight flare. */
    private static final Function<ResourceLocation, RenderType> GUI_ADDITIVE_GLOW = Util.memoize(texture ->
            RenderType.create(
                    "cyrene_gui_additive_glow",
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
}
