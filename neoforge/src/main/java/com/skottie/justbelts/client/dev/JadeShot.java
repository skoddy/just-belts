package com.skottie.justbelts.client.dev;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.dev.DevEnvironment;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Takes screenshots of the Jade overlay on cargo ports. Run with {@code ./gradlew runTest -PjadeShot=true}, saved as
 * {@code run/screenshots/jade_<name>.png}. Dev only.
 */
public final class JadeShot {
    private static final boolean ACTIVE = Boolean.getBoolean("justbelts.dev.jadeShot") && DevEnvironment.isActive();
    /** The superflat floor is at y = -61. */
    private static final int GROUND = -60;
    private static final int ROW = 12;
    /** Aims at the port, which is 3 px deep. */
    private static final double IN_PORT = 1.5 / 16;

    private record Step(int delay, Consumer<Minecraft> action) {
    }

    private static final List<Step> STEPS = steps();
    private static int ticks;
    private static int next;
    private static int due = 100;

    private JadeShot() {
    }

    private static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(new Step(0, minecraft -> {
            minecraft.options.pauseOnLostFocus = false;
            command(minecraft, "gamemode creative");
            command(minecraft, "time set noon");
            clear(minecraft);
            setblock(minecraft, 0, "chest");
            setblock(minecraft, 1, "justbelts:simple_belt[facing=east,port=west]");
            setblock(minecraft, 2, "justbelts:simple_belt[facing=east]");
            setblock(minecraft, 3, "justbelts:simple_belt[facing=east]");
            setblock(minecraft, 4, "justbelts:simple_belt[facing=east,port=east]");
            setblock(minecraft, 5, "chest");
            setblock(minecraft, 7, "chest");
            setblock(minecraft, 8, "justbelts:cargo_port[facing=east]");
        }));
        look(steps, "out_port", 1, 1 + IN_PORT);
        look(steps, "out_belt", 1, 1.7);
        look(steps, "in_port", 4, 5 - IN_PORT);
        look(steps, "in_belt", 4, 4.3);
        look(steps, "lone_port", 8, 8 + IN_PORT);
        steps.add(new Step(10, minecraft -> {
            clear(minecraft);
            minecraft.stop();
        }));
        return steps;
    }

    /** Looks at the south face of block {@code x} from two blocks away. */
    private static void look(List<Step> steps, String name, int x, double atX) {
        steps.add(new Step(10, minecraft -> command(minecraft, "tp @s " + (x + 0.5) + " " + GROUND + " " + (ROW + 3.5))));
        steps.add(new Step(10, minecraft -> minecraft.player.lookAt(EntityAnchorArgument.Anchor.EYES, new Vec3(atX, GROUND + 0.5, ROW + 1))));
        steps.add(new Step(20, minecraft -> {
            String hit = minecraft.hitResult instanceof BlockHitResult block ? block.getBlockPos() + " at " + block.getLocation()
                    + ", on a port: " + BeltBlock.hitsPort(minecraft.level.getBlockState(block.getBlockPos()), block.getBlockPos(), block)
                    : String.valueOf(minecraft.hitResult);
            JustBelts.LOGGER.info("[jade shot] {}: {}", name, hit);
            Screenshot.grab(minecraft.gameDirectory, "jade_" + name + ".png", minecraft.gameRenderer.mainRenderTarget(), 1,
                    message -> JustBelts.LOGGER.info("[jade shot] {}", message.getString()));
        }));
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!ACTIVE || minecraft.level == null || minecraft.player == null || next >= STEPS.size()) {
            return;
        }
        if (ticks++ < due) {
            return;
        }
        STEPS.get(next++).action().accept(minecraft);
        if (next < STEPS.size()) {
            due = ticks + STEPS.get(next).delay();
        }
    }

    private static void setblock(Minecraft minecraft, int x, String block) {
        command(minecraft, "setblock " + x + " " + GROUND + " " + ROW + " " + block);
    }

    private static void clear(Minecraft minecraft) {
        // strict: no neighbor updates, otherwise the ports would drop
        command(minecraft, "fill -1 " + GROUND + " " + (ROW - 1) + " 9 " + (GROUND + 2) + " " + (ROW + 1) + " air strict");
    }

    private static void command(Minecraft minecraft, String command) {
        minecraft.player.connection.sendCommand(command);
    }
}
