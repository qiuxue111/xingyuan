package com.modaoqianren.client.renderer;

import com.modaoqianren.ModaoQianrenMod;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;

import java.util.function.Function;

/**
 * Iris-native & Vanilla-compatible RenderTypes for Thousand Demon Daggers (魔刀千刃):
 * - CRYSTAL_SHARD: Vanilla entityTranslucentCull on BLOCK_ATLAS (translucent faceted crystal base).
 * - CRYSTAL_SHARD_GLOW: RENDERTYPE_EYES_SHADER additive radiance pass (routes to Iris gbuffers_spidereyes:
 *   smooth vertex color, ZERO lighting/fog darkening, native HDR bloom, crisp readability at 15–60m!).
 * - TRANSLUCENT_RIBBON: Textured entity-translucent violet body (visible even against bright noon sky/clouds).
 * - ADDITIVE_RIBBON / ADDITIVE_WAKE: RENDERTYPE_EYES_SHADER + white/soft-feathered ribbon texture (routes to
 *   Iris gbuffers_spidereyes so trails NEVER get broken by gbuffers_basic flat-color or untextured fallbacks!).
 */
public final class ModaoRenderTypes extends RenderType {
    public static final ResourceLocation TRAIL_WHITE_TEX = ModaoQianrenMod.id("textures/entity/modao_trail_white.png");
    public static final ResourceLocation TRAIL_SOFT_TEX = ModaoQianrenMod.id("textures/entity/modao_trail_soft.png");

    private ModaoRenderTypes(
            String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
            boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState
    ) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
    }

    /** Backface-culled translucent crystal base for held blade and flying shards. */
    public static final RenderType CRYSTAL_SHARD = RenderType.entityTranslucentCull(InventoryMenu.BLOCK_ATLAS);

    /**
     * Pass-2 self-luminous amethyst crystal radiance overlay for flying shards (gbuffers_spidereyes under Iris).
     * Cuts cleanly through shaderpack sunset lighting, night shadows, and 60m atmospheric fog!
     */
    public static final RenderType CRYSTAL_SHARD_GLOW = RenderType.create(
            "modao_qianren_crystal_shard_glow",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            false,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_EYES_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(InventoryMenu.BLOCK_ATLAS, false, false))
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.CULL)
                    .setLayeringState(RenderStateShard.POLYGON_OFFSET_LAYERING)
                    .createCompositeState(false)
    );

    /**
     * Textured translucent violet ribbon body (visible even against bright white clouds / daytime sky).
     */
    public static final RenderType TRANSLUCENT_RIBBON = RenderType.create(
            "modao_qianren_translucent_ribbon",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(TRAIL_WHITE_TEX, false, false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setLightmapState(RenderStateShard.LIGHTMAP)
                    .setOverlayState(RenderStateShard.OVERLAY)
                    .createCompositeState(false)
    );

    /**
     * Soft-feathered bilinear-filtered additive amethyst energy trail (gbuffers_spidereyes under Iris).
     * Used for Stage 2 curved shard trails, Stage 3 60m dash streaks, and blade-return comet tails!
     */
    public static final RenderType ADDITIVE_RIBBON = RenderType.create(
            "modao_qianren_additive_ribbon",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            false,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_EYES_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(TRAIL_SOFT_TEX, true, false))
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false)
    );

    /**
     * Solid-white additive amethyst wake for Stage 1's 18.5m 3-band radial curved slash ribbon (gbuffers_spidereyes under Iris).
     */
    public static final RenderType ADDITIVE_WAKE = RenderType.create(
            "modao_qianren_additive_wake",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            false,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_EYES_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(TRAIL_WHITE_TEX, false, false))
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false)
    );

    /** 2D GUI pure additive sheen & corner accent pass (matches Firefly/Castorice slot decorators). */
    public static final RenderType GUI_ADDITIVE = RenderType.create(
            "modao_qianren_gui_additive",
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

    /** 2D GUI bilinear-smoothed additive optical bloom orb & starlight flare for inventory/hotbar slots. */
    private static final Function<ResourceLocation, RenderType> GUI_ADDITIVE_GLOW = Util.memoize(texture ->
            RenderType.create(
                    "modao_qianren_gui_additive_glow",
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

    /** Universal Arsenal Pass-1 Crisp Inverted-Hull Silhouette Outline Core (CULL + reversed winding -> outer silhouette only!). */
    public static final RenderType ARSENAL_OUTLINE_CORE = RenderType.create(
            "arsenal_outline_core",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            false,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.CULL)
                    .createCompositeState(false)
    );

    /** Universal Arsenal Pass-2 HDR Additive Flowing Silhouette Halo (CULL + reversed winding -> flowing light & Iris bloom!). */
    public static final RenderType ARSENAL_OUTLINE_FLOW = RenderType.create(
            "arsenal_outline_flow",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            false,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setCullState(RenderStateShard.CULL)
                    .createCompositeState(false)
    );
}
