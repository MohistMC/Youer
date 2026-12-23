package ca.spottedleaf.dataconverter.minecraft.converters.helpers;

import ca.spottedleaf.converter.types.MapType;
import ca.spottedleaf.dataconverter.util.NamespaceUtil;
import java.util.ArrayList;

public final class HelperDataComponentPatch {

    // "!id" keys mark removed components
    public static void replaceRemovedComponent(final MapType components, final String from, final String... to) {
        for (final String key : new ArrayList<>(components.keys())) {
            if (!key.startsWith("!") || !from.equals(NamespaceUtil.correctNamespace(key.substring(1)))) {
                continue;
            }

            final Object value = components.getGeneric(key);
            components.remove(key);
            for (final String component : to) {
                components.setGeneric("!" + component, value instanceof MapType map ? map.copy() : value);
            }
        }
    }

    private HelperDataComponentPatch() {}
}
