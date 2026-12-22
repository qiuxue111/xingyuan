package com.mikutwinblades.client.music;

import com.mikutwinblades.network.OpenAccessoryScreenPayload;
import com.mikutwinblades.network.ToggleWeaponFormPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Rebindable client keybindings for the local DSP custom music & rhythm tempo system.
 */
public final class MikuKeyMappings {
    public static final String CATEGORY = "key.categories.miku_twinblades";

    public static final KeyMapping PLAY_PAUSE = new KeyMapping(
            "key.miku_twinblades.music_play_pause", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, CATEGORY);
    public static final KeyMapping NEXT_TRACK = new KeyMapping(
            "key.miku_twinblades.music_next", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET, CATEGORY);
    public static final KeyMapping PREV_TRACK = new KeyMapping(
            "key.miku_twinblades.music_prev", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_BRACKET, CATEGORY);
    public static final KeyMapping OCTAVE_FIX = new KeyMapping(
            "key.miku_twinblades.music_octave", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_EQUAL, CATEGORY);
    public static final KeyMapping TAP_TEMPO = new KeyMapping(
            "key.miku_twinblades.music_tap_tempo", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_APOSTROPHE, CATEGORY);
    public static final KeyMapping OPEN_FOLDER = new KeyMapping(
            "key.miku_twinblades.music_open_folder", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, CATEGORY);
    // Uses Alt + K (new key ID so options.txt never keeps old K binding that conflicts with Iris toggle shaders!)
    public static final KeyMapping OPEN_ACCESSORY = new KeyMapping(
            "key.miku_twinblades.open_accessory_slots",
            KeyConflictContext.IN_GAME,
            KeyModifier.ALT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            CATEGORY);
    // [N] (Negi / 葱拟态): 100% conflict-free keybind to toggle Short Tang-Dao <-> Twin Leeks!
    public static final KeyMapping TOGGLE_FORM = new KeyMapping(
            "key.miku_twinblades.toggle_weapon_form",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_N,
            CATEGORY);
    // Unified Arsenal Ultimate keybind: Mouse Side Button 5 (Hold -> Release to unfold Sound Domain!)
    public static final KeyMapping ULTIMATE_DOMAIN = new KeyMapping(
            "key.miku_twinblades.ultimate_domain",
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_5,
            CATEGORY);

    private MikuKeyMappings() {
    }

    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(PLAY_PAUSE);
        event.register(NEXT_TRACK);
        event.register(PREV_TRACK);
        event.register(OCTAVE_FIX);
        event.register(TAP_TEMPO);
        event.register(OPEN_FOLDER);
        event.register(OPEN_ACCESSORY);
        event.register(TOGGLE_FORM);
        event.register(ULTIMATE_DOMAIN);
    }

    public static void handleClientTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) {
            return;
        }
        while (PLAY_PAUSE.consumeClick()) {
            MikuMusicEngine.togglePlayPause();
        }
        while (NEXT_TRACK.consumeClick()) {
            MikuMusicEngine.nextTrack();
        }
        while (PREV_TRACK.consumeClick()) {
            MikuMusicEngine.prevTrack();
        }
        while (OCTAVE_FIX.consumeClick()) {
            MikuMusicEngine.cycleOctaveCorrection();
        }
        while (TAP_TEMPO.consumeClick()) {
            MikuMusicEngine.tapTempo();
        }
        while (OPEN_FOLDER.consumeClick()) {
            MikuMusicEngine.openMusicFolderAndRescan();
        }
        while (OPEN_ACCESSORY.consumeClick()) {
            PacketDistributor.sendToServer(new OpenAccessoryScreenPayload());
        }
        while (TOGGLE_FORM.consumeClick()) {
            PacketDistributor.sendToServer(new ToggleWeaponFormPayload(false));
        }
    }
}
