package net.minecraftforge.registries;

import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;

import java.util.List;

public final class TestRegistration {
    public static void post(List<DeferredRegister.EventDispatcher> listeners, ResourceKey<? extends Registry<?>> key) {
        ForgeRegistry<?> registry = RegistryManager.ACTIVE.getRegistry(key.location());
        var vanilla = (MappedRegistry<?>) BuiltInRegistries.REGISTRY.get(key.location());
        vanilla.unfreeze();
        if (registry != null) registry.unfreeze();
        var event = new RegisterEvent(key, registry, vanilla);
        listeners.forEach(listener -> listener.handleEvent(event));
        if (registry != null) registry.freeze();
        vanilla.freeze();
    }
}
