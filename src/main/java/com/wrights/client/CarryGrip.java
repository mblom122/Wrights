package com.wrights.client;

import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import com.wrights.drone.WrightTier;

/**
 * How a Fabricator Head holds a block that is carried for a player: like {@code WrightModel.Grip}, for a larger block
 * that hangs under the head. All in head pixels before the head is turned under the belly.
 *
 * @param height centre of the block along the head's axis
 * @param size block edge
 * @param light the laser, hologram or beam that holds it, or null for a claw
 */
record CarryGrip(float height, float size, @Nullable Light light) {
    /**
     * @param bone what it is called in the model
     * @param from where it starts
     * @param length its length as modelled
     * @param end where it ends on the carried block
     * @param wide how much wider its end is drawn than modelled; its start stays as it is
     */
    record Light(String bone, float from, float length, float end, float wide) {
        /** This head with its light reaching that far. Made once for each mesh that is loaded. */
        DroneMesh reaching(DroneMesh head) {
            return STRETCHED.computeIfAbsent(head, mesh -> new java.util.HashMap<>()).computeIfAbsent(this, light -> head.bent(Set.of(bone), point -> {
                float along = (point.y - from) / length;
                float across = 1.0F + (wide - 1.0F) * along;
                point.set(8.0F + (point.x - 8.0F) * across, from + along * (end - from), 8.0F + (point.z - 8.0F) * across);
            }));
        }
    }

    /** A light ends this far over the block, or the two would flicker through each other. */
    static final float OVER = 0.15F;

    /** Where a carried block starts under a claw, and under a light. */
    private static final float UNDER_CLAW = 7.0F;
    private static final float UNDER_LIGHT = 10.0F;
    /** Where the sparks of the Vector head are modelled: at the end of its laser. */
    private static final float SPARKS = 8.5F;

    /** Scout to Apex, with the block's edge in chassis pixels. A light is as wide at its end as the shell round the block, also when it swells. */
    private static final CarryGrip[] GRIPS = {
            hanging(6.5F, UNDER_CLAW, null),
            hanging(6.5F, UNDER_CLAW, null),
            // The laser stops on top of the block.
            hanging(7.0F, UNDER_LIGHT, new Light("laser", 5.5F, 3.0F, UNDER_LIGHT, 1.6F)),
            lit(7.5F, "hologram", 3.15F, 18.52F, 2.47F),
            lit(8.0F, "beam", 3.5F, 18.35F, 2.45F),
    };
    private static final Map<DroneMesh, Map<Light, DroneMesh>> STRETCHED = new WeakHashMap<>();

    private static CarryGrip hanging(float chassis, float top, @Nullable Light light) {
        float size = chassis / WrightModel.FABRICATOR_SCALE;
        return new CarryGrip(top + size / 2.0F, size, light);
    }

    /** The light ends on top of the block, as wide there as the shell round it. */
    private static CarryGrip lit(float chassis, String bone, float from, float length, float wide) {
        CarryGrip grip = hanging(chassis, UNDER_LIGHT, null);
        return new CarryGrip(grip.height, grip.size, new Light(bone, from, length, UNDER_LIGHT - OVER, wide));
    }

    static CarryGrip of(int tier) {
        return GRIPS[Math.max(WrightTier.SCOUT, Math.min(WrightTier.APEX, tier)) - WrightTier.SCOUT];
    }

    void pose(DroneMesh head, DroneMesh.Pose pose) {
        if (light != null) {
            // The hologram has four sides. They stay along the sides of the block, or its corners would stick out.
            pose.unturn(head.bone("hologram"));
            pose.move(head.bone("sparks"), 0.0F, light.end - SPARKS, 0.0F);
        }
    }
}
