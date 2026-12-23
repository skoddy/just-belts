package com.skottie.justbelts.client.conveyor;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.conveyor.CargoShredderBlock;
import com.skottie.justbelts.conveyor.LiftEndChanges;

import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Hum of the turning rollers. Only one plays, at the nearest shredder, since a row of them would add up and get loud. */
public final class ShredderSound extends AbstractTickableSoundInstance {
    /** Per tick. */
    private static final float FADE = 0.1F;
    /** Part of the way to the nearest shredder per tick, so the sound does not jump from ear to ear. */
    private static final double GLIDE = 0.2;
    private static @Nullable ShredderSound current;

    private ShredderSound(Vec3 at) {
        super(CargoShredderBlock.TURNING, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        looping = true;
        volume = 0;
        moveTo(at);
    }

    static void onClientTick() {
        var sounds = Minecraft.getInstance().getSoundManager();
        if (current != null && !current.isStopped() && sounds.isActive(current)) {
            return;
        }
        Vec3 nearest = nearest();
        current = nearest == null ? null : new ShredderSound(nearest);
        if (current != null) {
            sounds.play(current);
        }
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        Vec3 nearest = nearest();
        if (nearest != null) {
            volume = Math.min(1, volume + FADE);
            moveTo(new Vec3(x, y, z).lerp(nearest, GLIDE));
        } else {
            volume -= FADE;
            if (volume <= 0) {
                volume = 0;
                stop();
            }
        }
    }

    private void moveTo(Vec3 at) {
        x = at.x;
        y = at.y;
        z = at.z;
    }

    /** Center of the nearest shredder in range whose rollers turn. */
    private static @Nullable Vec3 nearest() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || !level.tickRateManager().runsNormally()) {
            return null;
        }
        Vec3 ears = minecraft.gameRenderer.getMainCamera().position();
        Vec3 nearest = null;
        double closest = CargoShredderBlock.TURNING_RANGE * CargoShredderBlock.TURNING_RANGE;
        for (LongIterator shredders = LiftEndChanges.shredders().iterator(); shredders.hasNext(); ) {
            BlockPos pos = BlockPos.of(shredders.nextLong());
            double distance = pos.distToCenterSqr(ears);
            if (distance < closest) {
                BlockState state = level.getBlockState(pos);
                if (state.getBlock() instanceof CargoShredderBlock && CargoShredderBlock.turns(state)) {
                    nearest = Vec3.atCenterOf(pos);
                    closest = distance;
                }
            }
        }
        return nearest;
    }
}
