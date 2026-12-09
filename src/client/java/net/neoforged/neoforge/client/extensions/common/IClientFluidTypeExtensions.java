/*
 * Copyright (c) Forge Development LLC and contributors
 * SPDX-License-Identifier: LGPL-2.1-only
 */

package net.neoforged.neoforge.client.extensions.common;

import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.fml.LogicalSide;

/**
 * {@linkplain LogicalSide#CLIENT Client-only} extensions to fluids.
 *
 * @see IClientFluidExtensions
 * @see RegisterClientExtensionsEvent
 */
@Deprecated
public interface IClientFluidTypeExtensions extends IClientFluidExtensions {
    @Deprecated
    static IClientFluidExtensions of(FluidState state) {
        return IClientFluidExtensions.of(state);
    }

    @Deprecated
    static IClientFluidExtensions of(Fluid fluid) {
        return IClientFluidExtensions.of(fluid);
    }
}
