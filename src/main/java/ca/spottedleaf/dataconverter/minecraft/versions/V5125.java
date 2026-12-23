package ca.spottedleaf.dataconverter.minecraft.versions;

import ca.spottedleaf.converter.DataConverter;
import ca.spottedleaf.converter.types.MapType;
import ca.spottedleaf.dataconverter.minecraft.MCVersions;
import ca.spottedleaf.dataconverter.minecraft.datatypes.MCTypeRegistry;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

@NullMarked
public final class V5125 {

    private static final int VERSION = MCVersions.V26_4_SNAPSHOT5;

    private static void setIfAbsent(final @Nullable MapType data, final String path, final String value) {
        if (data != null && !data.hasKey(path)) {
            data.setString(path, value);
        }
    }

    public static void register() {
        MCTypeRegistry.DATA_COMPONENTS.addStructureConverter(new DataConverter<>(VERSION) {
            @Override
            public @Nullable MapType convert(final MapType data, final long sourceVersion, final long toVersion) {
                final MapType equippable = data.getMap("minecraft:equippable");
                setIfAbsent(equippable, "equip_sound", "minecraft:item.armor.equip_generic");
                setIfAbsent(equippable, "shearing_sound", "minecraft:item.shears.snip");
                setIfAbsent(data.getMap("minecraft:consumable"), "sound", "minecraft:entity.generic.eat");
                return null;
            }
        });
    }

    private V5125() {}
}
