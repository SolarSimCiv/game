package net.notaglitch.SolarSim.mods;

import android.graphics.Canvas;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.client.MapOverlayLayer;
import net.notaglitch.solarsim.api.client.ModActionButton;
import net.notaglitch.solarsim.api.client.ModHudWidget;
import net.notaglitch.solarsim.api.client.ModPanel;
import net.notaglitch.solarsim.api.client.ModUi;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Manages mod-registered HUD widgets, map overlays, body-card buttons, and modal panels. */
public final class ModUiBridge {
    private record Owned<T>(String modId, ModId id, T item) {}

    private final CrashIsolator isolator;
    private final List<Owned<ModHudWidget>> hudWidgets = new CopyOnWriteArrayList<>();
    private final List<Owned<ModActionButton>> bodyActions = new CopyOnWriteArrayList<>();
    private final List<Owned<MapOverlayLayer>> mapOverlays = new CopyOnWriteArrayList<>();
    private volatile Owned<ModPanel> activePanel;
    private volatile Consumer<String> toastHandler;

    public ModUiBridge(CrashIsolator isolator) {
        this.isolator = isolator;
    }

    public void setToastHandler(Consumer<String> toastHandler) {
        this.toastHandler = toastHandler;
    }

    public ModUi forMod(String modId) {
        return new ModUi() {
            @Override
            public void registerHudWidget(ModHudWidget widget) {
                if (widget == null) return;
                hudWidgets.removeIf(o -> o.id.equals(widget.id()));
                hudWidgets.add(new Owned<>(modId, widget.id(), widget));
            }

            @Override
            public void unregisterHudWidget(ModId id) {
                hudWidgets.removeIf(o -> o.id.equals(id));
            }

            @Override
            public void registerBodyAction(ModActionButton button) {
                if (button == null) return;
                bodyActions.removeIf(o -> o.id.equals(button.id()));
                bodyActions.add(new Owned<>(modId, button.id(), button));
            }

            @Override
            public void registerMapOverlay(MapOverlayLayer layer) {
                if (layer == null) return;
                mapOverlays.removeIf(o -> o.id.equals(layer.id()));
                mapOverlays.add(new Owned<>(modId, layer.id(), layer));
            }

            @Override
            public void openPanel(ModPanel panel) {
                if (panel != null) activePanel = new Owned<>(modId, panel.id(), panel);
            }

            @Override
            public void closePanel() {
                activePanel = null;
            }

            @Override
            public void toast(String message) {
                Consumer<String> th = toastHandler;
                if (th != null && message != null) th.accept(message);
            }
        };
    }

    public void renderHud(Canvas canvas, float w, float h, float d) {
        if (hudWidgets.isEmpty() && activePanel == null) return;
        ModCanvasBridge mc = new ModCanvasBridge(canvas);
        float margin = 10f * d;
        float rightY = 66f * d;
        float leftY = 66f * d;
        for (Owned<ModHudWidget> o : hudWidgets) {
            ModHudWidget hw = o.item;
            float ww = hw.widthDp() * d;
            float wh = hw.heightDp() * d;
            float x, y;
            switch (hw.anchor()) {
                case TOP_RIGHT: x = w - ww - margin; y = rightY; rightY += wh + 6f * d; break;
                case BOTTOM_LEFT: x = margin; y = h - wh - margin; break;
                case BOTTOM_RIGHT: x = w - ww - margin; y = h - wh - margin; break;
                case TOP_CENTER: x = (w - ww) * 0.5f; y = margin + 48f * d; break;
                default: x = margin; y = leftY; leftY += wh + 6f * d; break;
            }
            float fx = x, fy = y;
            isolator.runGuarded(o.modId, "hud:" + o.id, () -> hw.render(mc, fx, fy, ww, wh, d));
        }
        Owned<ModPanel> p = activePanel;
        if (p != null) {
            float pw = Math.min(w - 32f * d, 460f * d);
            float ph = Math.min(h - 64f * d, 360f * d);
            float px = (w - pw) * 0.5f;
            float py = (h - ph) * 0.5f;
            isolator.runGuarded(p.modId, "panel:" + p.id, () -> p.item.render(mc, px, py, pw, ph, d));
        }
    }

    public void renderGalaxyOverlays(Canvas canvas, float w, float h, float panX, float panY, float zoom) {
        if (mapOverlays.isEmpty()) return;
        ModCanvasBridge mc = new ModCanvasBridge(canvas);
        for (Owned<MapOverlayLayer> o : mapOverlays) {
            if (!o.item.isGalaxyMapLayer()) continue;
            isolator.runGuarded(o.modId, "overlay:" + o.id, () -> o.item.renderGalaxyOverlay(mc, w, h, panX, panY, zoom));
        }
    }

    public void renderSystemOverlays(Canvas canvas, float w, float h, int systemId) {
        if (mapOverlays.isEmpty()) return;
        ModCanvasBridge mc = new ModCanvasBridge(canvas);
        for (Owned<MapOverlayLayer> o : mapOverlays) {
            isolator.runGuarded(o.modId, "sysoverlay:" + o.id, () -> o.item.renderSystemOverlay(mc, w, h, systemId));
        }
    }

    public void removeMod(String modId) {
        hudWidgets.removeIf(o -> modId.equals(o.modId));
        bodyActions.removeIf(o -> modId.equals(o.modId));
        mapOverlays.removeIf(o -> modId.equals(o.modId));
        Owned<ModPanel> p = activePanel;
        if (p != null && modId.equals(p.modId)) activePanel = null;
    }

    public List<ModActionButton> bodyActions() {
        List<ModActionButton> out = new java.util.ArrayList<>(bodyActions.size());
        for (Owned<ModActionButton> o : bodyActions) out.add(o.item);
        return out;
    }
}
