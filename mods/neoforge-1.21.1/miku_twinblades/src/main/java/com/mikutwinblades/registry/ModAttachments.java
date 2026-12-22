package com.mikutwinblades.registry;

import com.mikutwinblades.MikuTwinBladesMod;
import com.mikutwinblades.accessory.MikuAccessoryInventory;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class ModAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MikuTwinBladesMod.MOD_ID);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<MikuAccessoryInventory>> ACCESSORY_INVENTORY =
            ATTACHMENT_TYPES.register("accessory_inventory",
                    () -> AttachmentType.serializable(MikuAccessoryInventory::new).copyOnDeath().build());

    private ModAttachments() {
    }
}
