package com.wrights;

import java.lang.reflect.Constructor;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.concurrent.locks.ReentrantLock;

import com.electronwill.nightconfig.core.CommentedConfig;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforgespi.language.IModInfo;

/** The settings with their normal values, without a file. */
public final class TestConfigs {
    /** A mod nobody listens to, so saving a setting does nothing more. */
    private static final class Quiet extends ModContainer {
        private Quiet() {
            super((IModInfo) Proxy.newProxyInstance(TestConfigs.class.getClassLoader(), new Class<?>[] {IModInfo.class},
                    (proxy, method, args) -> method.getReturnType() == String.class ? "wrights" : null));
        }

        @Override
        public IEventBus getEventBus() {
            return null;
        }
    }

    private TestConfigs() {
    }

    public static void fresh() {
        fresh(null, null);
    }

    /** As {@link #fresh()}, from a player's file that has this written in it already. */
    public static void fresh(String key, Object written) {
        load(ModConfig.Type.CLIENT, WrightsClientConfig.SPEC, key, written);
        load(ModConfig.Type.SERVER, WrightsConfig.SPEC, null, null);
    }

    private static void load(ModConfig.Type type, ModConfigSpec spec, String key, Object written) {
        CommentedConfig config = CommentedConfig.inMemory();
        if (key != null) {
            config.set(key, written);
        }
        spec.correct(config);
        try {
            Constructor<ModConfig> mod = ModConfig.class.getDeclaredConstructor(ModConfig.Type.class, IConfigSpec.class, ModContainer.class, String.class, ReentrantLock.class);
            mod.setAccessible(true);
            Constructor<?> loaded = Class.forName("net.neoforged.fml.config.LoadedConfig").getDeclaredConstructor(CommentedConfig.class, Path.class, ModConfig.class);
            loaded.setAccessible(true);
            spec.acceptConfig((IConfigSpec.ILoadedConfig) loaded.newInstance(config, null, mod.newInstance(type, spec, new Quiet(), "test.toml", new ReentrantLock())));
        } catch (ReflectiveOperationException changed) {
            throw new AssertionError("NeoForge loads settings in another way now", changed);
        }
    }
}
