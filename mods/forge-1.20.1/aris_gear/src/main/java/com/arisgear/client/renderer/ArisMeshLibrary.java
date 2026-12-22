package com.arisgear.client.renderer;

import com.arisgear.ArisGearMod;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

import java.util.HashMap;
import java.util.Map;

/**
 * Cached library of the 13 lightweight floating Aris Gear OBJ meshes (Steve/YSM floating mode only).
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
                // Helmet slot (floating halo + twin cyber ears)
                "gear_parts/gear_halo",
                "gear_parts/gear_headset_l",
                "gear_parts/gear_headset_r",
                // Chestplate slot (floating backpack + twin wings + twin rail-cannons + missile pods)
                "gear_parts/gear_backpack_core",
                "gear_parts/gear_wing_l",
                "gear_parts/gear_wing_r",
                "gear_parts/gear_cannon_l",
                "gear_parts/gear_cannon_r",
                "gear_parts/gear_missilepod_l",
                "gear_parts/gear_missilepod_r",
                // Leggings slot (floating waist wings)
                "gear_parts/gear_waist_wings",
                // Boots slot (floating heel vernier jet thruster pods)
                "gear_parts/gear_thruster_pod_l",
                "gear_parts/gear_thruster_pod_r",
        };
        for (String key : keys) {
            meshes.put(key, ArisObjMesh.load(rm, key + ".obj"));
        }
        loaded = true;
        ArisGearMod.LOGGER.info("Loaded {} floating Aris Gear OBJ meshes.", meshes.size());
    }

    public ArisObjMesh get(String key) {
        ensureLoaded();
        return meshes.get(key);
    }
}
