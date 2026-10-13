package com.ultramega.playershells.utils;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.resources.ResourceLocation;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

public final class ShellSelectionHooks {
    private static final List<ShellSelectionExtension> EXTENSIONS = new CopyOnWriteArrayList<>();

    private ShellSelectionHooks() {
    }

    public static void register(final ShellSelectionExtension extension) {
        EXTENSIONS.add(extension);
    }

    public static void registerOption(final ResourceLocation id,
                                      final String title,
                                      final Predicate<Player> visible,
                                      final BiPredicate<ServerPlayer, PositionReference> handler) {
        register(new ShellSelectionExtension() {
            @Override
            public List<ShellSelectionOption> getOptions(final Player player, final PositionReference source) {
                return visible.test(player) ? List.of(new ShellSelectionOption(id, title)) : List.of();
            }

            @Override
            public boolean handle(final ServerPlayer player,
                                  final PositionReference source,
                                  final ShellSelectionOption option) {
                return id.equals(option.id()) && handler.test(player, source);
            }
        });
    }

    public static List<ShellSelectionOption> getOptions(final Player player, final PositionReference source) {
        return EXTENSIONS.stream()
            .flatMap(extension -> extension.getOptions(player, source).stream())
            .toList();
    }

    public static boolean handle(final ServerPlayer player,
                                 final PositionReference source,
                                 final ShellSelectionOption option) {
        for (final ShellSelectionExtension extension : EXTENSIONS) {
            if (extension.handle(player, source, option)) {
                return true;
            }
        }
        return false;
    }
}
