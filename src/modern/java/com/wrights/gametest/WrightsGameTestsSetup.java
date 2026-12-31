package com.wrights.gametest;

import java.lang.annotation.ElementType;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.registries.RegisterEvent;

import com.wrights.WrightsMod;

import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;

/**
 * Finds the tests by their annotations and registers them, as NeoForge did before 26.1. Left out of the finished jar, like the tests.
 * The namespaces to run come from the same system property as on 1.21.1.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class WrightsGameTestsSetup {
    private record Found(Identifier id, TestFunction test) {
    }

    /** No lid on the box around a test, or no wright comes out of its port. */
    private static final boolean OPEN_ABOVE = true;

    private static List<Found> tests;

    private WrightsGameTestsSetup() {
    }

    @SubscribeEvent
    static void functions(RegisterEvent event) {
        if (event.getRegistryKey().equals(Registries.TEST_FUNCTION) && GameTestHooks.isGametestEnabled()) {
            for (Found each : tests()) {
                event.register(Registries.TEST_FUNCTION, each.id, () -> each.test.function());
            }
        }
    }

    @SubscribeEvent
    static void instances(RegisterGameTestsEvent event) {
        // Tests of one batch share an environment, and different batches never run at the same time.
        Map<String, Holder<TestEnvironmentDefinition<?>>> batches = new HashMap<>();
        for (Found each : tests()) {
            var batch = batches.computeIfAbsent(each.test.batchName(), name -> event.registerEnvironment(id(WrightsMod.MOD_ID, name), new TestEnvironmentDefinition.AllOf()));
            ResourceKey<Consumer<GameTestHelper>> function = ResourceKey.create(Registries.TEST_FUNCTION, each.id);
            event.registerTest(each.id, new FunctionGameTestInstance(function, new TestData<>(batch, Identifier.parse(each.test.structureName()),
                    each.test.maxTicks(), (int) each.test.setupTicks(), each.test.required(), Rotation.NONE, false, 1, 1, OPEN_ABOVE, 0)));
        }
    }

    /** Curios gives a player their slots when they come into the world, and a player who is only made for a test never does. */
    @SubscribeEvent
    static void slots(EntityEvent.EntityConstructing event) {
        if (event.getEntity() instanceof FakePlayer player) {
            CuriosApi.getCuriosInventory(player).ifPresent(ICuriosItemHandler::reset);
        }
    }

    private static Identifier id(String namespace, String name) {
        return Identifier.fromNamespaceAndPath(namespace, name.toLowerCase(Locale.ROOT));
    }

    private static synchronized List<Found> tests() {
        if (tests != null) {
            return tests;
        }
        String wanted = System.getProperty("neoforge.enabledGameTestNamespaces", "");
        Set<String> namespaces = Set.of(wanted.isBlank() ? new String[0] : wanted.split(","));
        List<Found> found = new ArrayList<>();
        ModList.get().getModContainerById(WrightsMod.MOD_ID).orElseThrow().getModInfo().getOwningFile().getFile().getScanResult()
                .getAnnotatedBy(GameTestHolder.class, ElementType.TYPE).map(each -> each.clazz().getClassName()).sorted().forEach(name -> {
                    try {
                        Class<?> kind = Class.forName(name, false, WrightsGameTestsSetup.class.getClassLoader());
                        String namespace = kind.getAnnotation(GameTestHolder.class).value();
                        if (namespaces.isEmpty() || namespaces.contains(namespace)) {
                            read(kind, namespace, found);
                        }
                    } catch (ReflectiveOperationException ex) {
                        throw new IllegalStateException("The tests in " + name + " cannot be read", ex);
                    }
                });
        tests = found.stream().sorted(Comparator.comparing(each -> each.id.toString())).toList();
        if (tests.stream().map(Found::id).distinct().count() != tests.size()) {
            throw new IllegalStateException("Two tests have the same name");
        }
        return tests;
    }

    private static void read(Class<?> kind, String namespace, List<Found> found) throws ReflectiveOperationException {
        // Some tests in different classes have the same name.
        String group = kind.getSimpleName().replaceFirst("^WrightsGameTests(?=.)", "") + "/";
        for (Method method : kind.getDeclaredMethods()) {
            GameTest test = method.getAnnotation(GameTest.class);
            if (test != null) {
                method.setAccessible(true);
                found.add(new Found(id(namespace, group + method.getName()), new TestFunction(test.batch(), method.getName(), namespace + ":" + test.template(),
                        test.timeoutTicks(), test.setupTicks(), test.required(), helper -> run(method, helper))));
            } else if (method.isAnnotationPresent(GameTestGenerator.class)) {
                method.setAccessible(true);
                for (Object each : (Collection<?>) method.invoke(null)) {
                    TestFunction made = (TestFunction) each;
                    found.add(new Found(id(namespace, group + made.testName()), made));
                }
            }
        }
    }

    private static void run(Method method, GameTestHelper helper) {
        try {
            method.invoke(null, helper);
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof RuntimeException wrong) {
                throw wrong;
            }
            if (ex.getCause() instanceof Error wrong) {
                throw wrong;
            }
            throw new IllegalStateException(ex.getCause());
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
