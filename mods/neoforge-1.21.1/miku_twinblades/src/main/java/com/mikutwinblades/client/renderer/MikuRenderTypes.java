package com.mikutwinblades.client.renderer;

import com.mikutwinblades.MikuTwinBladesMod;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;

import java.util.function.Function;

/**
 * Iris-native (gbuffers_spidereyes) & Vanilla-compatible RenderTypes for Miku Twin Tang-Dao · 01:
 * - FROSTED_GLOW: Self-luminous Miku-teal traveling HDR flow pass over miku_tangdao_blade.obj.
 * - SPIN_DISC: Translucent frosted-teal & sakura-pink spinning boomerang speed halo.
 * - TRANSLUCENT_RIBBON / ADDITIVE_RIBBON: Dual-layer curved boomerang flight arc ribbons.
 */
public final class MikuRenderTypes extends RenderType {
    public static final ResourceLocation TRAIL_WHITE_TEX = MikuTwinBladesMod.id("textures/entity/miku_trail_white.png");
    public static final ResourceLocation TRAIL_SOFT_TEX = MikuTwinBladesMod.id("textures/entity/miku_trail_soft.png");
    public static final ResourceLocation SPIN_DISC_TEX = MikuTwinBladesMod.id("textures/entity/miku_spin_disc.png");
    public static final ResourceLocation DOMAIN_NOTES_TEX = MikuTwinBladesMod.id("textures/entity/miku_domain_notes.png");

    private MikuRenderTypes(
            String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
            boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState
    ) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
    }

    /** True self-luminous base glow over blade + trim (respects vertexColor & ignores world darkness in Vanilla + Iris!). */
    public static final RenderType BLADE_EMISSIVE_BASE = RenderType.create(
            "miku_twinblades_emissive_base",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(InventoryMenu.BLOCK_ATLAS, false, false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setOverlayState(RenderStateShard.OVERLAY)
                    .setLayeringState(RenderStateShard.POLYGON_OFFSET_LAYERING)
                    .createCompositeState(false)
    );

    /** Pure additive traveling cyan-white light bands over the blade geometry (100% vertex-color driven in Vanilla + Iris!). */
    public static final RenderType BLADE_FLOW_ADDITIVE = RenderType.create(
            "miku_twinblades_blade_flow_additive",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            false,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setLayeringState(RenderStateShard.POLYGON_OFFSET_LAYERING)
                    .createCompositeState(false)
    );

    /** Full-bright 6-symbol musical note sprite atlas rendered inside Sound Domain in a single batched call. */
    public static final RenderType DOMAIN_NOTES = RenderType.create(
            "miku_twinblades_domain_notes",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(DOMAIN_NOTES_TEX, true, false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setOverlayState(RenderStateShard.OVERLAY)
                    .createCompositeState(false)
    );

    public static final RenderType FROSTED_GLOW = RenderType.create(
            "miku_twinblades_frosted_glow",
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

    public static final RenderType SPIN_DISC = RenderType.create(
            "miku_twinblades_spin_disc",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            2048,
            false,
            false,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_EYES_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(SPIN_DISC_TEX, true, false))
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false)
    );

    public static final RenderType TRANSLUCENT_RIBBON = RenderType.create(
            "miku_twinblades_translucent_ribbon",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(TRAIL_WHITE_TEX, true, false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setLightmapState(RenderStateShard.LIGHTMAP)
                    .setOverlayState(RenderStateShard.OVERLAY)
                    .createCompositeState(false)
    );

    public static final RenderType ADDITIVE_RIBBON = RenderType.create(
            "miku_twinblades_additive_ribbon",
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

    /** Pure additive 3D energy core / beam ribbon / shockring pass (Iris & Vanilla safe). */
    public static final RenderType ADDITIVE_VFX = RenderType.create(
            "miku_twinblades_additive_vfx",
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

    /** Smooth translucent 3D outer beam shell & Sound Domain perimeter equalizer pass. */
    public static final RenderType TRANSLUCENT_DOMAIN = RenderType.create(
            "miku_twinblades_translucent_domain",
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

    /** Pass-1 Crisp Inverted-Hull Silhouette Outline Core (CULL + reversed winding -> hugs ONLY outer silhouette, never muddies body!). */
    public static final RenderType OUTLINE_CORE_TRANSLUCENT = RenderType.create(
            "miku_twinblades_outline_core",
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

    /** Pass-2 HDR Additive Flowing Silhouette Halo (CULL + reversed winding -> crisp traveling light wave & Iris bloom rim!). */
    public static final RenderType OUTLINE_FLOW_ADDITIVE = RenderType.create(
            "miku_twinblades_outline_flow",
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

    /** 2D GUI pure additive sheen & glowing corner accent pass (matches Arsenal slot decorators!). */
    public static final RenderType GUI_ADDITIVE = RenderType.create(
            "miku_twinblades_gui_additive",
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
                    "miku_twinblades_gui_additive_glow",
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
