package com.skottie.justbelts;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.belongTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.core.importer.Location;
import com.tngtech.archunit.core.importer.Locations;
import com.tngtech.archunit.library.freeze.FreezingArchRule;

/**
 * Architecture rules for both loaders.
 * <p>Rules 1 to 4 have no exceptions other than the ones listed here. Rule 5 is frozen: existing cycles are stored in
 * {@code src/test/resources/archunit_store}, only new ones fail.
 * <p>Checks the NeoForge classes on the test classpath, including common, and the Fabric classes from the folders in
 * {@value #FABRIC_CLASSES} and {@value #COMMON_CLASSES}. Minecraft imports in linecore and loader imports in common
 * already fail to compile.
 * <p>Classes are referenced by name, because Minecraft and optional mods are not on the test classpath.
 */
class ArchitectureTest {
    private static final String MOD = "com.skottie.justbelts..";
    private static final String CLIENT = "com.skottie.justbelts.client..";
    private static final String CLIENT_MIXINS = "com.skottie.justbelts.mixin.client..";
    private static final String DEV = "com.skottie.justbelts.dev..";
    private static final String CLIENT_DEV = "com.skottie.justbelts.client.dev..";
    private static final String DATAGEN = "com.skottie.justbelts.datagen..";
    private static final String REGISTRY = "com.skottie.justbelts.registry..";

    private static final String REGISTRAR = "com.skottie.justbelts.registry.Registrar";
    private static final String NEOFORGE_REGISTRAR = "com.skottie.justbelts.registry.NeoForgeRegistrar";
    private static final String JADE_PLUGIN = "com.skottie.justbelts.compat.jade.JustBeltsJadePlugin";

    /** System property with the class folders of the Fabric project. */
    static final String FABRIC_CLASSES = "justbelts.architecture.fabric";
    /** System property with the class folders of the common project. */
    static final String COMMON_CLASSES = "justbelts.architecture.common";

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        List<Location> locations = new ArrayList<>(Locations.ofPackage("com.skottie.justbelts"));
        fabricOnlyClassFiles().forEach(file -> locations.add(Location.of(file)));
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importLocations(locations);
    }

    /** Without the common classes, which are already on the classpath. */
    private static List<Path> fabricOnlyClassFiles() {
        Set<Path> shared = new HashSet<>();
        for (Path folder : folders(COMMON_CLASSES)) {
            classFiles(folder).forEach(file -> shared.add(folder.relativize(file)));
        }
        List<Path> fabricOnly = new ArrayList<>();
        for (Path folder : folders(FABRIC_CLASSES)) {
            classFiles(folder).filter(file -> !shared.contains(folder.relativize(file))).forEach(fabricOnly::add);
        }
        if (fabricOnly.isEmpty()) {
            throw new IllegalStateException("No class of the fabric project in " + System.getProperty(FABRIC_CLASSES));
        }
        return fabricOnly;
    }

    private static List<Path> folders(String property) {
        String paths = System.getProperty(property);
        if (paths == null || paths.isBlank()) {
            throw new IllegalStateException("System property " + property + " not set; run the test through Gradle");
        }
        return Stream.of(paths.split(File.pathSeparator)).map(Path::of).filter(Files::isDirectory).toList();
    }

    private static Stream<Path> classFiles(Path folder) {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(file -> file.toString().endsWith(".class")).toList().stream();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Includes nested and anonymous classes. */
    private static DescribedPredicate<JavaClass> partOf(String className) {
        return belongTo(name(className));
    }

    /**
     * Rule 1: server code must not use client code, which would crash a dedicated server. This includes the client APIs
     * of the loaders.
     * <p>Exceptions: datagen, which only runs on the client, and the Jade plugin, whose client part is only called on
     * the client.
     */
    @Test
    void serverCodeDoesNotReachClientCode() {
        noClasses()
                .that().resideInAPackage(MOD)
                .and().resideOutsideOfPackages(CLIENT, CLIENT_MIXINS, DATAGEN)
                .and(not(partOf(JADE_PLUGIN)))
                .should().dependOnClassesThat()
                .resideInAnyPackage(CLIENT, "net.minecraft.client..", "com.mojang.blaze3d..", "net.neoforged.neoforge.client..",
                        "net.fabricmc.fabric.api.client..")
                .because("client code stays in com.skottie.justbelts.client and is never referenced from the server. "
                        + "Move the client part into client/ and reach it through a payload "
                        + "handler or an event registered in the client entry (JustBeltsClient, JustBeltsFabricClient).")
                .check(classes);
    }

    /**
     * Rule 2: the release jar does not contain dev/, client/dev/ and datagen/, so production code must not use them.
     * The dev tools have their own mod entry points.
     */
    @Test
    void productionCodeNeverReachesDevTools() {
        noClasses()
                .that().resideInAPackage(MOD)
                .and().resideOutsideOfPackages(DEV, CLIENT_DEV, DATAGEN)
                .should().dependOnClassesThat().resideInAnyPackage(DEV, CLIENT_DEV, DATAGEN)
                .because("the release jar strips dev/, client/dev/ and datagen/ (multiloader-loader.gradle in buildSrc, task jar). Wire dev tools "
                        + "in DevEnvironment or DevClient, the dev mod entry points, and reach the shipped code through "
                        + "a hook such as BeltRenderer#watch.")
                .check(classes);
    }

    /**
     * Rule 3: everything is registered in the registry package. Only its Mod* classes use a {@code Registrar}, and only
     * {@code NeoForgeRegistrar} creates a DeferredRegister. Payloads are registered there as well. Dev tools are
     * exempt.
     */
    @Test
    void registrationsLiveInTheRegistryPackage() {
        DescribedPredicate<JavaMethodCall> registers = new DescribedPredicate<>("register a value") {
            @Override
            public boolean test(JavaMethodCall call) {
                String owner = call.getTargetOwner().getName();
                String method = call.getName();
                return owner.equals(REGISTRAR) && (method.equals("of") || method.equals("register"))
                        || owner.equals("net.minecraft.core.Registry") && method.startsWith("register")
                        || owner.equals("net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent")
                        || owner.equals("net.neoforged.neoforge.network.registration.PayloadRegistrar")
                        || owner.equals("net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry")
                        || owner.equals("net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking") && method.startsWith("register")
                        || owner.equals("net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry")
                        || createsDeferredRegister(call);
            }
        };
        noClasses()
                .that().resideInAPackage(MOD)
                .and().resideOutsideOfPackages(REGISTRY, DEV)
                .should().callMethodWhere(registers)
                .because("registration only through the registry package (Registrar; DeferredRegister on NeoForge). "
                        + "Add the entry to the matching Mod* class there.")
                .check(classes);
        noClasses()
                .that().resideInAPackage(REGISTRY)
                .and(not(partOf(NEOFORGE_REGISTRAR)))
                .should().callMethodWhere(DescribedPredicate.describe("create a DeferredRegister",
                        ArchitectureTest::createsDeferredRegister))
                .because("the Mod* classes register through a Registrar, so the same class serves every loader; "
                        + "on NeoForge the DeferredRegister sits only in NeoForgeRegistrar.")
                .check(classes);
    }

    private static boolean createsDeferredRegister(JavaMethodCall call) {
        return call.getTargetOwner().getName().startsWith("net.neoforged.neoforge.registries.DeferredRegister")
                && call.getName().startsWith("create");
    }

    /** Rule 4: block entities must not tick. Belts are stored per level and use timers. */
    @Test
    void noTickingBlockEntities() {
        noClasses()
                .that().resideInAPackage(MOD)
                .should().implement("net.minecraft.world.level.block.entity.BlockEntityTicker")
                .because("no block entities with a ticker; work is a timer, not a loop per tick. "
                        + "Schedule it in the BeltManager / linecore's TimerWheel.")
                .check(classes);
        noMethods()
                .that().areDeclaredInClassesThat().resideInAPackage(MOD)
                .should().haveName("getTicker")
                .because("no block entities with a ticker; work is a timer, not a loop per tick. "
                        + "Schedule it in the BeltManager / linecore's TimerWheel.")
                .check(classes);
    }

    /**
     * Rule 5 (frozen): no new dependency cycles between feature packages. Fixed cycles are removed from the store
     * automatically.
     * <p>The registry package is excluded, because it forms a cycle with every feature by design.
     * <p>Cycles are compared by their packages ({@link #sameCycle}). ArchUnit compares the full text, where any
     * additional call would count as a new cycle.
     */
    @Test
    void featurePackagesFormNoNewCycles() {
        FreezingArchRule.freeze(
                slices().matching("com.skottie.justbelts.(*)..")
                        .should().beFreeOfCycles()
                        .because("packages are cut by feature; a new cycle between two "
                                + "features means one of them should move into common/ or talk through an interface."))
                .associateViolationLinesVia(ArchitectureTest::sameCycle)
                .check(classes.that(not(resideInAnyPackage(REGISTRY))));
    }

    private static final Pattern SLICE = Pattern.compile("Slice (\\S+)");

    /** Same packages in the same order. */
    static boolean sameCycle(String recorded, String current) {
        List<String> chain = cycleChain(recorded);
        return chain.isEmpty() ? recorded.equals(current) : chain.equals(cycleChain(current));
    }

    /**
     * Packages of the cycle, starting with the alphabetically first one. Empty if the text does not describe a cycle.
     */
    private static List<String> cycleChain(String violation) {
        int details = violation.indexOf("1. Dependencies of");
        if (!violation.startsWith("Cycle detected") || details < 0) {
            return List.of();
        }
        List<String> chain = new ArrayList<>();
        Matcher slice = SLICE.matcher(violation.substring(0, details));
        while (slice.find()) {
            chain.add(slice.group(1));
        }
        if (chain.size() < 2) {
            return List.of();
        }
        chain.removeLast(); // t the last package repeats the first one
        Collections.rotate(chain, -chain.indexOf(Collections.min(chain)));
        return chain;
    }
}
