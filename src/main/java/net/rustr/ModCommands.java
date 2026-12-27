package net.rustr;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.rustr.compat.CompatRegistry;
import net.rustr.engine.AdaptiveFpsMonitor;
import net.rustr.engine.ConfigCommandHelper;
import net.rustr.engine.G1HeapUncommitter;
import net.rustr.engine.HardwareProfile;
import net.rustr.engine.LagAuditor;
import net.rustr.engine.MemoryGuardian;
import net.rustr.engine.RecipeGenTracker;
import net.rustr.engine.SelfTestRunner;
import net.rustr.nativecore.RustBridge;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLEnvironment;

public final class ModCommands {
    private ModCommands() {
    }

    public static void registerServer(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
            Commands.literal("rustr")
                .executes(ctx -> sendStatus(ctx.getSource()))
                .then(Commands.literal("status").executes(ctx -> sendStatus(ctx.getSource())))
                .then(Commands.literal("report").executes(ctx -> sendReport(ctx.getSource())))
                .then(Commands.literal("audit").requires(ModCommands::canAdministerServer).executes(ctx -> sendAudit(ctx.getSource())))
                .then(Commands.literal("test").requires(ModCommands::canAdministerServer).executes(ctx -> runTest(ctx.getSource(), false)))
                .then(buildSettingsNode(false, null))
                .then(Commands.literal("mem").executes(ctx -> sendMem(ctx.getSource())))
                .then(Commands.literal("trim").requires(ModCommands::canAdministerServer).executes(ctx -> runTrim(ctx.getSource())))
                .then(Commands.literal("compat").executes(ctx -> sendCompat(ctx.getSource())))
                .then(Commands.literal("info").executes(ctx -> sendInfo(ctx.getSource())))
                .then(Commands.literal("help").executes(ctx -> sendHelp(ctx.getSource(), "/rustr")))
        );
    }

    public static void registerClient(CommandDispatcher<CommandSourceStack> dispatcher, Runnable onClientReload) {
        dispatcher.register(
            Commands.literal("rustrc")
                .executes(ctx -> sendStatus(ctx.getSource()))
                .then(Commands.literal("status").executes(ctx -> sendStatus(ctx.getSource())))
                .then(Commands.literal("report").executes(ctx -> sendReport(ctx.getSource())))
                .then(Commands.literal("audit").executes(ctx -> sendAudit(ctx.getSource())))
                .then(Commands.literal("test").executes(ctx -> runTest(ctx.getSource(), true)))
                .then(buildSettingsNode(true, onClientReload))
                .then(Commands.literal("mem").executes(ctx -> sendMem(ctx.getSource())))
                .then(Commands.literal("trim").executes(ctx -> runTrim(ctx.getSource())))
                .then(Commands.literal("compat").executes(ctx -> sendCompat(ctx.getSource())))
                .then(Commands.literal("info").executes(ctx -> sendInfo(ctx.getSource())))
                .then(Commands.literal("help").executes(ctx -> sendHelp(ctx.getSource(), "/rustrc")))
        );
    }

    private static int sendStatus(CommandSourceStack src) {
        long[] stats = RustBridge.getStats();
        double savedMb = stats[2] / 1048576.0;
        double compMb = stats[1] / 1048576.0;
        String fpsPart = FMLEnvironment.dist.isClient()
            ? String.format(Locale.ROOT, " | AdaptiveBudget=%s", AdaptiveFpsMonitor.isLowFps() ? "ACTIVE" : "IDLE")
            : "";
        src.sendSuccess(
            () -> Component.literal(
                String.format(
                    Locale.ROOT,
                    "[RustR] Backend=%s | Profile=%s | Cold=%d (%.1f->%.1f MB) | Recipes=%d | Mipmaps=%d | Net=%d | Chunks=%d (hits=%d)%s | Skipped=%d",
                    RustBridge.getBackendStatus(),
                    HardwareProfile.getTier(),
                    stats[0],
                    savedMb,
                    compMb,
                    Math.max(stats[6], RecipeGenTracker.getIndexedItems()),
                    stats[7],
                    stats[8],
                    stats[9],
                    stats[10],
                    fpsPart,
                    CompatRegistry.getSkippedMixins().size()
                )
            ),
            false
        );
        return 1;
    }

    private static int sendMem(CommandSourceStack src) {
        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / 1048576L;
        long totalMb = rt.totalMemory() / 1048576L;
        long maxMb = rt.maxMemory() / 1048576L;
        long softMb = G1HeapUncommitter.getCurrentSoftMaxMb();
        long[] stats = RustBridge.getStats();
        String softPart = softMb > 0L ? (" | SoftMax: " + softMb + " MB") : "";
        src.sendSuccess(
            () -> Component.literal(
                String.format(
                    Locale.ROOT,
                    "[RustR] Heap: %d MB used / %d MB committed (max %d MB)%s | Off-heap saved: %.1f MB (%d sections) | Trims: %d",
                    usedMb,
                    totalMb,
                    maxMb,
                    softPart,
                    stats[2] / 1048576.0,
                    stats[0],
                    MemoryGuardian.getTotalTrims()
                )
            ),
            false
        );
        return 1;
    }

    private static int runTrim(CommandSourceStack src) {
        long reclaimed = MemoryGuardian.trimMemory("Manual Command Trim", true);
        src.sendSuccess(
            () -> Component.literal(String.format(Locale.ROOT, "[RustR] Trim complete: reclaimed %d MB.", reclaimed / 1048576L)),
            false
        );
        return 1;
    }

    private static int sendCompat(CommandSourceStack src) {
        Map<String, String> skipped = CompatRegistry.getSkippedMixins();
        if (skipped.isEmpty()) {
            src.sendSuccess(() -> Component.literal("[RustR] All optimizations active (0 conflicts)."), false);
            return 1;
        }
        StringBuilder sb = new StringBuilder("[RustR] Auto-disabled (").append(skipped.size()).append("): ");
        int i = 0;
        for (Map.Entry<String, String> e : skipped.entrySet()) {
            if (i++ > 0) {
                sb.append(", ");
            }
            sb.append(e.getKey()).append(" (").append(e.getValue()).append(")");
        }
        String text = sb.toString();
        src.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int sendInfo(CommandSourceStack src) {
        src.sendSuccess(
            () -> Component.literal(
                String.format(
                    Locale.ROOT,
                    "[RustR] v%s | MC 1.21.1 NeoForge | Java %s | Engine=%s | GC=%s",
                    RustR.VERSION,
                    System.getProperty("java.version", "?"),
                    RustBridge.getBackendStatus(),
                    MemoryGuardian.getGcSummary()
                )
            ),
            false
        );
        return 1;
    }

    private static int sendReport(CommandSourceStack src) {
        long[] stats = RustBridge.getStats();
        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / 1048576L;
        long committedMb = rt.totalMemory() / 1048576L;
        long maxMb = rt.maxMemory() / 1048576L;
        long softMb = G1HeapUncommitter.getCurrentSoftMaxMb();
        String softPart = softMb > 0L ? String.format(Locale.ROOT, " (SoftMax %d MB)", softMb) : "";
        String fpsLine = FMLEnvironment.dist.isClient()
            ? String.format(
                Locale.ROOT,
                "FPS: avg %.0f | 1%% low %.0f | Budget triggers: %d",
                AdaptiveFpsMonitor.getAverageFps(),
                AdaptiveFpsMonitor.getOnePercentLowFps(),
                AdaptiveFpsMonitor.getTriggerCount()
            )
            : "Side: Dedicated Server";

        String nearbyLine = "";
        try {
            ServerLevel level = src.getLevel();
            if (level != null) {
                Vec3 pos = src.getPosition();
                AABB box = new AABB(pos.x - 64.0, pos.y - 64.0, pos.z - 64.0, pos.x + 64.0, pos.y + 64.0, pos.z + 64.0);
                int items = 0;
                int living = 0;
                int total = 0;
                for (Entity e : level.getEntities((Entity)null, box, ent -> ent != null && !ent.isRemoved())) {
                    total++;
                    if (e instanceof ItemEntity) {
                        items++;
                    } else if (e instanceof LivingEntity) {
                        living++;
                    }
                }
                nearbyLine = String.format(
                    Locale.ROOT,
                    " | Nearby (64b): %d (%d living, %d items)",
                    total,
                    living,
                    items
                );
            }
        } catch (Throwable ignored) {
        }

        final String msg = String.format(
            Locale.ROOT,
            "[RustR Report] %s | %s | Heap %d/%d/%d MB%s | LZ4 %.1f MB (%d sec) | Mipmaps %d | Net %d | Chunks %d (hits %d) | Skipped %d | %s%s",
            RustBridge.getBackendStatus(),
            HardwareProfile.getTier(),
            usedMb,
            committedMb,
            maxMb,
            softPart,
            stats[2] / 1048576.0,
            stats[0],
            stats[7],
            stats[8],
            stats[9],
            stats[10],
            CompatRegistry.getSkippedMixins().size(),
            fpsLine,
            nearbyLine
        );
        src.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    private static int sendAudit(CommandSourceStack src) {
        ServerLevel level = null;
        try {
            level = src.getLevel();
        } catch (Throwable ignored) {
        }
        List<String> lines = LagAuditor.runAudit(level);
        for (String line : lines) {
            src.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }

    private static int runTest(CommandSourceStack src, boolean clientCommand) {
        ServerLevel level = null;
        try {
            level = src.getLevel();
        } catch (Throwable ignored) {
        }
        SelfTestRunner.TestResult result = SelfTestRunner.runAndWriteLog(level, clientCommand);
        if (!result.ok()) {
            src.sendSuccess(() -> Component.literal("[RustR] Test failed: " + result.errorMessage()), false);
            return 0;
        }
        String filePathStr = result.filePath().toAbsolutePath().toString();
        Path parentDir = result.filePath().getParent();
        String folderPathStr = parentDir != null ? parentDir.toAbsolutePath().toString() : filePathStr;
        ClickEvent clickEvent = clientCommand
            ? new ClickEvent(ClickEvent.Action.OPEN_FILE, folderPathStr)
            : new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, filePathStr);
        String hoverText = clientCommand ? "Click to open logs folder" : "Click to copy report path";
        MutableComponent clickablePath = Component.literal(filePathStr)
            .withStyle(style -> style
                .withColor(ChatFormatting.AQUA)
                .withUnderlined(true)
                .withClickEvent(clickEvent)
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hoverText))));
        MutableComponent msg = Component.literal(
            String.format(Locale.ROOT, "[RustR] Diagnostic report saved (%d/%d PASS): ", result.passed(), result.total())
        ).append(clickablePath);
        src.sendSuccess(() -> msg, false);
        return 1;
    }

    private static boolean canAdministerServer(CommandSourceStack src) {
        if (src == null) {
            return false;
        }
        return src.getServer() == null || !src.getServer().isDedicatedServer() || src.hasPermission(2);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildSettingsNode(boolean client, Runnable onClientReload) {
        LiteralArgumentBuilder<CommandSourceStack> node = Commands.literal("settings");
        if (!client) {
            node.requires(ModCommands::canAdministerServer);
        }
        node.executes(ctx -> {
            for (String line : ConfigCommandHelper.listSettingLines(client)) {
                ctx.getSource().sendSuccess(() -> Component.literal(line), false);
            }
            return 1;
        });
        node.then(
            Commands.literal("reset").executes(ctx -> {
                String res = ConfigCommandHelper.resetAll(client, onClientReload);
                ctx.getSource().sendSuccess(() -> Component.literal(res), false);
                return 1;
            })
        );
        node.then(
            Commands.argument("key", StringArgumentType.word())
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                    client ? ConfigCommandHelper.clientKeys() : ConfigCommandHelper.commonKeys(),
                    builder
                ))
                .executes(ctx -> {
                    String key = StringArgumentType.getString(ctx, "key");
                    ctx.getSource().sendSuccess(() -> Component.literal(ConfigCommandHelper.getSetting(client, key)), false);
                    return 1;
                })
                .then(
                    Commands.argument("value", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            String key = "";
                            try {
                                key = StringArgumentType.getString(ctx, "key");
                            } catch (Throwable ignored) {
                            }
                            return SharedSuggestionProvider.suggest(ConfigCommandHelper.suggestValues(client, key), builder);
                        })
                        .executes(ctx -> {
                            String key = StringArgumentType.getString(ctx, "key");
                            String value = StringArgumentType.getString(ctx, "value");
                            String res = ConfigCommandHelper.setSetting(client, key, value, onClientReload);
                            ctx.getSource().sendSuccess(() -> Component.literal(res), false);
                            return 1;
                        })
                )
        );
        return node;
    }

    private static int sendHelp(CommandSourceStack src, String root) {
        src.sendSuccess(
            () -> Component.literal(
                root + " <status|mem|report|audit|test|settings [key|reset] [value|default]|trim|compat|info|help>"
            ),
            false
        );
        return 1;
    }
}
