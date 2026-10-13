package com.ultramega.playershells.utils;

import net.minecraft.resources.ResourceLocation;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

public final class ShellSelectionHooks {
    private static final List<RegisteredOption> OPTIONS = new CopyOnWriteArrayList<>();

    private record RegisteredOption(ResourceLocation id,
                                    String title,
                                    Predicate<Player> visible,
                                    BiPredicate<ServerPlayer, PositionReference> handler) {
    }

    private ShellSelectionHooks() {
    }

    public static void registerOption(final ResourceLocation id,
                                      final String title,
                                      final Predicate<Player> visible,
                                      final BiPredicate<ServerPlayer, PositionReference> handler) {
        OPTIONS.add(new RegisteredOption(id, title, visible, handler));
    }

    public static List<ShellSelectionOption> getOptions(final Player player, final PositionReference source) {
        return OPTIONS.stream()
            .filter(option -> option.visible().test(player))
            .map(option -> new ShellSelectionOption(option.id(), option.title()))
            .toList();
    }

    public static boolean handle(final ServerPlayer player,
                                 final PositionReference source,
                                 final ShellSelectionOption option) {
        for (final RegisteredOption registered : OPTIONS) {
            if (registered.id().equals(option.id()) && registered.handler().test(player, source)) {
                return true;
            }
        }
        return false;
    }
}
