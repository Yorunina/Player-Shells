package com.ultramega.playershells;

import net.minecraftforge.common.ForgeConfigSpec;

public final class Config {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.IntValue SHELL_FORGE_CREATION_COOLDOWN = BUILDER
        .comment("Time required to progress by 1% during Shell creation (in ticks)")
        .defineInRange("shellForgeCreationCooldown", 20, 1, Integer.MAX_VALUE);
    public static final ForgeConfigSpec.IntValue SHELL_FORGE_DECAY_COOLDOWN = BUILDER
        .comment("Time required to progress by 1% during Shell decay (in ticks)")
        .defineInRange("shellForgeDecayCooldown", 10, 1, Integer.MAX_VALUE);

    public static final ForgeConfigSpec.IntValue CENTRIFUGE_ENERGY_CAPACITY = BUILDER
        .comment("Maximum energy storage capacity of the Centrifuge")
        .defineInRange("centrifugeEnergyCapacity", 100_000, 1, Integer.MAX_VALUE);
    public static final ForgeConfigSpec.IntValue CENTRIFUGE_ENERGY_USAGE = BUILDER
        .comment("Energy consumed by the Centrifuge per tick")
        .defineInRange("centrifugeEnergyUsage", 3_000, 1, Integer.MAX_VALUE);

    public static final ForgeConfigSpec.BooleanValue TRANSFER_INTO_SHELL_AFTER_DEATH = BUILDER
        .comment("If enabled, the player will respawn in the nearest shell after death, even in hardcore mode. When disabled, death in hardcore mode remains permanent")
        .define("transferIntoShellAfterDeath", true);

    static final ForgeConfigSpec SPEC = BUILDER.build();

    private Config() {
    }
}