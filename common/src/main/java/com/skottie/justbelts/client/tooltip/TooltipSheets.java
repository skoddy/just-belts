package com.skottie.justbelts.client.tooltip;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;

/** Content of an item tooltip: facts and controls. */
public final class TooltipSheets {
    public static final int GRAY = TooltipParts.GRAY;
    public static final String[] OUTPUTS = Pictograms.OUTPUTS;
    public static final String[] INPUTS = Pictograms.INPUTS;
    public static final String[] FUNNEL = Pictograms.FUNNEL;
    public static final String[] IN = Pictograms.IN;
    public static final String[] OUT = Pictograms.OUT;
    public static final String[] LIFT = Pictograms.LIFT;

    private TooltipSheets() {
    }

    public record Row(List<TooltipParts.Keys.Key> keys, Component effect) {
    }

    /** Facts are always shown, controls only with Shift. */
    public static final class Sheet {
        private final List<ClientTooltipComponent> facts = new ArrayList<>();
        private final List<Row> controls = new ArrayList<>();

        public void fact(ClientTooltipComponent fact) {
            facts.add(fact);
        }

        /** {@code effect} is a translation key. */
        public void control(String effect, TooltipParts.Keys.Key... keys) {
            controls.add(new Row(List.of(keys), Component.translatable(effect)));
        }

        public List<ClientTooltipComponent> facts() {
            return facts;
        }

        public List<Row> controls() {
            return controls;
        }

        /** True for items of other mods. */
        public boolean isEmpty() {
            return facts.isEmpty();
        }
    }

    public static TooltipParts.Spec spec(String[] icon, int iconColor, TooltipParts.Spec.Value... values) {
        return new TooltipParts.Spec(icon, iconColor, List.of(values));
    }
}
