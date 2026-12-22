package com.mikutwinblades.accessory;

import com.mikutwinblades.item.MikuTwinBladesItem;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Zero-hard-dependency equipment resolver for Miku Twin Blades accessory effects
 * (glowing sonic twin-tails + autonomous floating homing blades/leeks):
 * 1) Curios API (NeoForge 1.21.1, mod id "curios") via reflection — works in any Curios slot!
 * 2) Accessories API (mod id "accessories") via reflection — works in any Accessories slot!
 * 3) Vanilla Helmet slot (EquipmentSlot.HEAD) — always available as built-in fallback (and works alongside accessory mods)!
 */
public final class MikuEquippedSlotResolver {
    public record EquippedInfo(boolean active, int highestTier, int weaponForm) {
        public static final EquippedInfo NONE = new EquippedInfo(false, 0, MikuTwinBladesItem.FORM_TANGDAO);
    }

    private static volatile boolean curiosChecked = false;
    private static volatile boolean curiosAvailable = false;
    private static Method curiosGetInventoryMethod = null;
    private static Method curiosFindCuriosMethod = null;
    private static Method curiosGetCuriosMapMethod = null;
    private static Method slotResultStackMethod = null;

    private static volatile boolean accessoriesChecked = false;
    private static volatile boolean accessoriesAvailable = false;
    private static Method accessoriesGetCapMethod = null;
    private static Method accessoriesContainersMethod = null;

    private MikuEquippedSlotResolver() {
    }

    public static boolean hasMikuWeaponEquipped(LivingEntity entity) {
        return inspect(entity).active();
    }

    public static EquippedInfo inspect(LivingEntity entity) {
        if (entity == null) {
            return EquippedInfo.NONE;
        }
        int bestTier = 0;
        int bestForm = MikuTwinBladesItem.FORM_TANGDAO;

        for (ItemStack stack : collectEquippedMikuStacks(entity)) {
            int tier = MikuTwinBladesItem.getTierOf(stack);
            if (tier > bestTier) {
                bestTier = tier;
                bestForm = MikuTwinBladesItem.getWeaponForm(stack);
            }
        }
        return (bestTier > 0) ? new EquippedInfo(true, bestTier, bestForm) : EquippedInfo.NONE;
    }

    /**
     * Toggles Short Tang-Dao <-> Twin Leeks form across all Miku Twin Blades equipped in
     * Curios, Accessories, and Vanilla Helmet slot. Returns the new form, or -1 if none equipped.
     */
    public static int toggleEquippedMikuForm(LivingEntity entity) {
        EquippedInfo info = inspect(entity);
        if (!info.active()) {
            return -1;
        }
        int nextForm = (info.weaponForm() == MikuTwinBladesItem.FORM_TWIN_LEEKS)
                ? MikuTwinBladesItem.FORM_TANGDAO
                : MikuTwinBladesItem.FORM_TWIN_LEEKS;

        // 1. Vanilla Helmet slot
        ItemStack head = entity.getItemBySlot(EquipmentSlot.HEAD);
        if (head.getItem() instanceof MikuTwinBladesItem) {
            MikuTwinBladesItem.setWeaponForm(head, nextForm);
            entity.setItemSlot(EquipmentSlot.HEAD, head);
        }

        // 2. Curios API slots (mutate stack & write back via handler so Curios syncs component change cleanly)
        toggleInCurios(entity, nextForm);

        // 3. Accessories API slots
        toggleInAccessories(entity, nextForm);

        return nextForm;
    }

    private static List<ItemStack> collectEquippedMikuStacks(LivingEntity entity) {
        List<ItemStack> found = new ArrayList<>(4);

        // 1. Vanilla Helmet slot
        ItemStack head = entity.getItemBySlot(EquipmentSlot.HEAD);
        if (!head.isEmpty() && head.getItem() instanceof MikuTwinBladesItem) {
            found.add(head);
        }

        // 2. Curios API (soft reflection)
        collectFromCurios(entity, found);

        // 3. Accessories API (soft reflection)
        collectFromAccessories(entity, found);

        return found;
    }

    private static void initCuriosIfNeeded() {
        if (curiosChecked) {
            return;
        }
        curiosChecked = true;
        if (!ModList.get().isLoaded("curios")) {
            return;
        }
        try {
            Class<?> apiClass = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            curiosGetInventoryMethod = apiClass.getMethod("getCuriosInventory", LivingEntity.class);
            Class<?> handlerClass = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
            curiosFindCuriosMethod = handlerClass.getMethod("findCurios", Predicate.class);
            curiosGetCuriosMapMethod = handlerClass.getMethod("getCurios");
            Class<?> slotResultClass = Class.forName("top.theillusivec4.curios.api.SlotResult");
            slotResultStackMethod = slotResultClass.getMethod("stack");
            curiosAvailable = true;
        } catch (Throwable ignored) {
            curiosAvailable = false;
        }
    }

    private static void collectFromCurios(LivingEntity entity, List<ItemStack> out) {
        initCuriosIfNeeded();
        if (!curiosAvailable) {
            return;
        }
        try {
            Object optObj = curiosGetInventoryMethod.invoke(null, entity);
            if (!(optObj instanceof Optional<?> opt) || opt.isEmpty()) {
                return;
            }
            Object handler = opt.get();
            Predicate<ItemStack> pred = s -> s != null && !s.isEmpty() && s.getItem() instanceof MikuTwinBladesItem;
            Object listObj = curiosFindCuriosMethod.invoke(handler, pred);
            if (listObj instanceof List<?> results) {
                for (Object sr : results) {
                    Object stackObj = slotResultStackMethod.invoke(sr);
                    if (stackObj instanceof ItemStack st && !st.isEmpty()) {
                        out.add(st);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void toggleInCurios(LivingEntity entity, int nextForm) {
        initCuriosIfNeeded();
        if (!curiosAvailable || curiosGetCuriosMapMethod == null) {
            return;
        }
        try {
            Object optObj = curiosGetInventoryMethod.invoke(null, entity);
            if (!(optObj instanceof Optional<?> opt) || opt.isEmpty()) {
                return;
            }
            Object mapObj = curiosGetCuriosMapMethod.invoke(opt.get());
            if (!(mapObj instanceof Map<?, ?> map)) {
                return;
            }
            for (Object stacksHandler : map.values()) {
                if (stacksHandler == null) continue;
                Method getStacks = stacksHandler.getClass().getMethod("getStacks");
                Object dyn = getStacks.invoke(stacksHandler);
                if (dyn == null) continue;
                Method getSlots = dyn.getClass().getMethod("getSlots");
                Method getStackInSlot = dyn.getClass().getMethod("getStackInSlot", int.class);
                Method setStackInSlot = dyn.getClass().getMethod("setStackInSlot", int.class, ItemStack.class);
                int slots = (Integer) getSlots.invoke(dyn);
                for (int i = 0; i < slots; i++) {
                    Object stObj = getStackInSlot.invoke(dyn, i);
                    if (stObj instanceof ItemStack st && !st.isEmpty() && st.getItem() instanceof MikuTwinBladesItem) {
                        MikuTwinBladesItem.setWeaponForm(st, nextForm);
                        setStackInSlot.invoke(dyn, i, st);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void initAccessoriesIfNeeded() {
        if (accessoriesChecked) {
            return;
        }
        accessoriesChecked = true;
        if (!ModList.get().isLoaded("accessories")) {
            return;
        }
        try {
            Class<?> capClass = Class.forName("io.wispforest.accessories.api.AccessoriesCapability");
            accessoriesGetCapMethod = capClass.getMethod("get", LivingEntity.class);
            accessoriesContainersMethod = capClass.getMethod("containers");
            accessoriesAvailable = true;
        } catch (Throwable ignored) {
            accessoriesAvailable = false;
        }
    }

    private static Container resolveAccessoriesContainer(Object containerObj) {
        if (containerObj instanceof Container c) {
            return c;
        }
        if (containerObj == null) {
            return null;
        }
        try {
            Method getAcc = containerObj.getClass().getMethod("getAccessories");
            Object inner = getAcc.invoke(containerObj);
            if (inner instanceof Container c) {
                return c;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void collectFromAccessories(LivingEntity entity, List<ItemStack> out) {
        initAccessoriesIfNeeded();
        if (!accessoriesAvailable) {
            return;
        }
        try {
            Object cap = accessoriesGetCapMethod.invoke(null, entity);
            if (cap == null) {
                return;
            }
            Object mapObj = accessoriesContainersMethod.invoke(cap);
            if (!(mapObj instanceof Map<?, ?> map)) {
                return;
            }
            for (Object entry : map.values()) {
                Container c = resolveAccessoriesContainer(entry);
                if (c == null) continue;
                int size = c.getContainerSize();
                for (int i = 0; i < size; i++) {
                    ItemStack st = c.getItem(i);
                    if (!st.isEmpty() && st.getItem() instanceof MikuTwinBladesItem) {
                        out.add(st);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void toggleInAccessories(LivingEntity entity, int nextForm) {
        initAccessoriesIfNeeded();
        if (!accessoriesAvailable) {
            return;
        }
        try {
            Object cap = accessoriesGetCapMethod.invoke(null, entity);
            if (cap == null) {
                return;
            }
            Object mapObj = accessoriesContainersMethod.invoke(cap);
            if (!(mapObj instanceof Map<?, ?> map)) {
                return;
            }
            for (Object entry : map.values()) {
                Container c = resolveAccessoriesContainer(entry);
                if (c == null) continue;
                int size = c.getContainerSize();
                for (int i = 0; i < size; i++) {
                    ItemStack st = c.getItem(i);
                    if (!st.isEmpty() && st.getItem() instanceof MikuTwinBladesItem) {
                        MikuTwinBladesItem.setWeaponForm(st, nextForm);
                        c.setItem(i, st);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
