package com.skottie.justbelts.dev.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltEnds;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.dev.BeltBench;
import com.skottie.justbelts.manager.BeltManager;

import net.minecraft.core.BlockPos;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registers all GameTests. Run with {@code ./gradlew runGameTestServer} or {@code /test}. */
public final class ModGameTests {
    /** For tests without blocks. */
    public static final Identifier EMPTY_STRUCTURE = Identifier.withDefaultNamespace("empty");

    private static final DeferredRegister<Consumer<GameTestHelper>> TEST_FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, JustBelts.MODID);
    private static final List<TestDefinition> TESTS = new ArrayList<>();

    private ModGameTests() {
    }

    public static void register(IEventBus modEventBus) {
        String bench = System.getProperty(BeltBench.PROPERTY);
        if (bench != null) {
            add("belt_bench", BeltBench.MAX_TICKS, helper -> runBench(helper, bench));
        } else {
            ConveyorTests.register();
            BeltUpgradeTests.register();
            PortTests.register();
            TankTests.register();
            EntranceRouteTests.register();
            JunctionTests.register();
            CargoJunctionTests.register();
            JunctionOneWayTests.register();
            JunctionRuleTests.register();
            JunctionScreenTests.register();
            VoidTests.register();
            WarehouseTests.register();
            OnDemandTests.register();
            ToWarehouseTests.register();
            WarehouseNetworkTests.register();
            TwoPlayerTests.register();
            SensorTests.register();
            CreativeTests.register();
            RecipeTests.register();
            CompatTests.register();
            JadeTests.register();
            FilterTests.register();
            SaveTests.register();
            TestStructureTests.register();
        }
        TEST_FUNCTIONS.register(modEventBus);
        modEventBus.addListener(ModGameTests::onRegisterGameTests);
    }

    /** Runs only the benchmark ({@code <count>:<mix>}), away from the test structure. */
    private static void runBench(GameTestHelper helper, String bench) {
        String[] parts = bench.split(":");
        BeltBench.Mix mix = BeltBench.Mix.byId(parts[1]);
        if (mix == null) {
            helper.fail(Component.literal("Unknown benchmark mix: " + parts[1]));
            return;
        }
        BeltBench.start(helper.getLevel(), helper.absolutePos(BlockPos.ZERO).offset(64, 32, 64), Integer.parseInt(parts[0]), mix,
                result -> {
                }, () -> {
                });
        // tests can only finish within their own tick
        helper.succeedWhen(() -> helper.assertFalse(BeltBench.running(), "benchmark running"));
    }

    /** Name of the empty structure with this edge length. */
    public static String emptyName(int size) {
        return "empty_" + size;
    }

    /**
     * Replacement for {@code GameTestHelper#relativePos}, which returns wrong positions for unrotated tests in 26.1.2.
     */
    static BlockPos relative(GameTestHelper helper, BlockPos absolute) {
        return absolute.subtract(helper.absolutePos(BlockPos.ZERO));
    }

    /**
     * Belt ends stored on the server. Also checks that the client calculates the same ones from the block states
     * ({@link BeltEnds#of(net.minecraft.world.level.BlockGetter, BlockPos, BlockState)}).
     */
    static BeltEnds ends(GameTestHelper helper, BlockPos pos) {
        ServerLevel level = helper.getLevel();
        BlockState state = level.getBlockState(pos);
        helper.assertTrue(state.getBlock() instanceof BeltBlock, "a belt stands at " + pos.toShortString());
        BeltEnds seen = BeltEnds.of(level, pos, state);
        helper.assertValueEqual(seen, BeltStore.of(BeltManager.get(level)).endsAt(pos), "the ends the client sees at " + pos.toShortString());
        return seen;
    }

    /** For tests without blocks. */
    static void add(String name, int maxTicks, Consumer<GameTestHelper> function) {
        add(name, EMPTY_STRUCTURE, maxTicks, function);
    }

    static void add(String name, Identifier structure, int maxTicks, Consumer<GameTestHelper> function) {
        // the test report does not include stack traces
        TEST_FUNCTIONS.register(name, () -> helper -> {
            try {
                function.accept(helper);
            } catch (GameTestException e) {
                throw e;
            } catch (RuntimeException e) {
                JustBelts.LOGGER.error("GameTest {} threw", name, e);
                throw e;
            }
        });
        TESTS.add(new TestDefinition(name, structure, maxTicks));
    }

    private static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment =
                event.registerEnvironment(JustBelts.id("default"), new TestEnvironmentDefinition.AllOf());
        for (TestDefinition test : TESTS) {
            ResourceKey<Consumer<GameTestHelper>> function = ResourceKey.create(Registries.TEST_FUNCTION, JustBelts.id(test.name()));
            event.registerTest(
                    JustBelts.id(test.name()),
                    new FunctionGameTestInstance(function, new TestData<>(environment, test.structure(), test.maxTicks(), 0, true)));
        }
    }

    private record TestDefinition(String name, Identifier structure, int maxTicks) {
    }
}
