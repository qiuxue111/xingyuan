package com.arisgear.client.renderer;

import com.arisgear.ArisGearMod;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

import java.util.HashMap;
import java.util.Map;

/**
 * Cached library of all modular Aris character and gear OBJ meshes, reloaded cleanly on F3+T.
 */
public final class ArisMeshLibrary implements ResourceManagerReloadListener {
    public static final ArisMeshLibrary INSTANCE = new ArisMeshLibrary();

    private final Map<String, ArisObjMesh> meshes = new HashMap<>();
    private boolean loaded = false;

    private ArisMeshLibrary() {
    }

    @Override
    public void onResourceManagerReload(ResourceManager resourceManager) {
        meshes.clear();
        loaded = false;
        ensureLoaded(resourceManager);
    }

    public void ensureLoaded() {
        if (!loaded) {
            ensureLoaded(Minecraft.getInstance().getResourceManager());
        }
    }

    private synchronized void ensureLoaded(ResourceManager rm) {
        if (loaded) return;
        String[] keys = {
                // Articulated Aris character
                "character/aris_torso",
                "character/aris_head",
                "character/aris_hair_tail_l",
                "character/aris_hair_tail_r",
                "character/aris_arm_l",
                "character/aris_arm_r",
                "character/aris_leg_l",
                "character/aris_leg_r",
                // Helmet slot
                "gear_parts/gear_halo",
                "gear_parts/gear_headset_l",
                "gear_parts/gear_headset_r",
                // Chestplate slot
                "gear_parts/gear_backpack_core",
                "gear_parts/gear_wing_l",
                "gear_parts/gear_wing_r",
                "gear_parts/gear_cannon_l",
                "gear_parts/gear_cannon_r",
                "gear_parts/gear_missilepod_l",
                "gear_parts/gear_missilepod_r",
                "gear_parts/gear_chest_plate",
                "gear_parts/gear_arm_bracer_l",
                "gear_parts/gear_arm_bracer_r",
                // Leggings slot
                "gear_parts/gear_waist_wings",
                "gear_parts/gear_knee_thruster_l",
                "gear_parts/gear_knee_thruster_r",
                // Boots slot (Aris fitted boots + Steve pure vernier jet pods)
                "gear_parts/gear_boot_l",
                "gear_parts/gear_boot_r",
                "gear_parts/gear_thruster_pod_l",
                "gear_parts/gear_thruster_pod_r",
        };
        for (String key : keys) {
            meshes.put(key, ArisObjMesh.load(rm, key + ".obj"));
        }
        loaded = true;
        ArisGearMod.LOGGER.info("Loaded {} modular Aris Gear OBJ meshes.", meshes.size());
    }

    public ArisObjMesh get(String key) {
        ensureLoaded();
        return meshes.get(key);
    }
}
