package com.onion.onionshopcoins.client;

import com.onion.onionshopcoins.OnionsShopCoins;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.neoforged.fml.ModList;

record XaeroMinimapBounds(int x, int y, int width, int height) {
    private static Access access;
    private static boolean unavailable;

    static XaeroMinimapBounds read() {
        if (unavailable || !ModList.get().isLoaded("xaerominimap")) {
            return null;
        }
        try {
            if (access == null) {
                access = Access.resolve();
            }
            return access.read();
        } catch (ReflectiveOperationException | LinkageError error) {
            unavailable = true;
            OnionsShopCoins.LOGGER.debug("Could not read Xaero's minimap bounds", error);
            return null;
        }
    }

    // Read the renderer's final rectangle in GUI pixels, after anchors and pushboxes.
    private record Access(Object module, Method currentSession, Method active, Method pushState,
                          Field x, Field y, Field width, Field height) {
        static Access resolve() throws ReflectiveOperationException {
            var modules = Class.forName("xaero.hud.minimap.BuiltInHudModules");
            var minimap = modules.getField("MINIMAP");
            var moduleType = minimap.getType();
            var session = moduleType.getMethod("getCurrentSession");
            var state = moduleType.getMethod("getPushState");
            var bounds = state.getReturnType();
            return new Access(minimap.get(null), session, session.getReturnType().getMethod("isActive"), state,
                    bounds.getField("x"), bounds.getField("y"), bounds.getField("w"), bounds.getField("h"));
        }

        XaeroMinimapBounds read() throws ReflectiveOperationException {
            Object session = currentSession.invoke(module);
            if (session == null || !(boolean) active.invoke(session)) {
                return null;
            }
            Object state = pushState.invoke(module);
            int w = width.getInt(state);
            int h = height.getInt(state);
            return w > 0 && h > 0 ? new XaeroMinimapBounds(x.getInt(state), y.getInt(state), w, h) : null;
        }
    }
}
