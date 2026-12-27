package net.rustr.client;

import javax.annotation.Nullable;
import net.rustr.compat.CompatRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

public final class ClientConfigScreenFilter implements ConfigurationScreen.ConfigurationSectionScreen.Filter {
    public static final ClientConfigScreenFilter INSTANCE = new ClientConfigScreenFilter();

    private ClientConfigScreenFilter() {
    }

    @Override
    @Nullable
    public ConfigurationScreen.ConfigurationSectionScreen.Element filterEntry(
        ConfigurationScreen.ConfigurationSectionScreen.Context context,
        String key,
        ConfigurationScreen.ConfigurationSectionScreen.Element original
    ) {
        if (original == null || key == null) {
            return original;
        }
        if (context != null && context.modConfig() != null && context.modConfig().getType() == ModConfig.Type.COMMON) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.level != null && !mc.hasSingleplayerServer() && (mc.player == null || !mc.player.hasPermissions(2))) {
                AbstractWidget widget = original.widget();
                if (widget != null) {
                    widget.active = false;
                    widget.setTooltip(
                        Tooltip.create(
                            Component.translatable("rustr.gui.requires_op").withStyle(ChatFormatting.RED)
                        )
                    );
                }
                return original;
            }
        }
        String conflict = CompatRegistry.conflictReasonForConfigKey(key);
        if (conflict == null) {
            return original;
        }
        AbstractWidget widget = original.widget();
        if (widget != null) {
            widget.active = false;
            widget.setTooltip(
                Tooltip.create(
                    Component.translatable("rustr.gui.managed_by", conflict).withStyle(ChatFormatting.YELLOW)
                )
            );
        }
        return original;
    }
}
