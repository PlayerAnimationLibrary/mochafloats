/*
 * This file is part of mocha, licensed under the MIT license
 *
 * Copyright (c) 2021-2025 Unnamed Team
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package org.redlance.mocha.runtime.value;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Map;

public non-sealed interface ObjectValue extends Value {
    /**
     * Returns the property for the given name ignoring
     * its case. This method is CASE-INSENSITIVE.
     *
     * @param name The name of the property
     * @return The property for the given name
     * @since 3.0.0
     */
    @Nullable ObjectProperty getProperty(final @NotNull String name);

    /**
     * Gets the value of the specified property,
     * ignoring its casing. This method is
     * CASE-INSENSITIVE.
     *
     * @param name The name of the property
     * @return The value of the property
     * @since 3.0.0
     */
    default @NotNull Value get(final @NotNull String name) {
        final ObjectProperty property = getProperty(name);
        if (property == null) {
            return Value.nil();
        } else {
            return property.value();
        }
    }

    default boolean set(final @NotNull String name, final @Nullable Value value) {
        return false;
    }

    /**
     * Returns the object stored under the given name that an
     * assignment passes through, as {@code t.pos} in
     * {@code t.pos.x = 5}. This method is CASE-INSENSITIVE.
     *
     * @param name The name of the property
     * @return The object, or null if the property holds none
     * @since 6.3.0
     */
    default @Nullable ObjectValue objectToAssign(final @NotNull String name) {
        return get(name) instanceof ObjectValue object ? object : null;
    }

    default @NotNull Map<String, ObjectProperty> entries() {
        return Collections.emptyMap();
    }

    // :) overloads
    default void setFunction(final @NotNull String name, final @NotNull ObjectValue.FloatFunction function) {
        set(name, (Function<?>) (ctx, args) -> NumberValue.of(function.apply()));
    }

    default void setFunction(final @NotNull String name, final @NotNull ObjectValue.FloatFunction1 function) {
        set(name, (Function<?>) (ctx, args) -> NumberValue.of(function.apply(args.next().eval().getAsNumber())));
    }

    default void setFunction(final @NotNull String name, final @NotNull ObjectValue.FloatFunction2 function) {
        set(name, (Function<?>) (ctx, args) -> NumberValue.of(function.apply(args.next().eval().getAsNumber(), args.next().eval().getAsNumber())));
    }

    default void setFunction(final @NotNull String name, final @NotNull ObjectValue.FloatFunction3 function) {
        set(name, (Function<?>) (ctx, args) -> NumberValue.of(function.apply(args.next().eval().getAsNumber(), args.next().eval().getAsNumber(), args.next().eval().getAsNumber())));
    }

    /**
     * Like {@link #setFunction(String, FloatFunction3)}, but charges the
     * execution context's step budget by the first argument before calling.
     * Use it for a function whose body iterates that many times (such as
     * {@code math.die_roll}), so it cannot run past the budget.
     */
    default void setIterationFunction(final @NotNull String name, final @NotNull ObjectValue.FloatFunction3 function) {
        set(name, (Function<?>) (ctx, args) -> {
            final float count = args.next().eval().getAsNumber();
            ctx.charge((long) count); // reject a huge count before the first iteration
            final float n2 = args.next().eval().getAsNumber();
            final float n3 = args.next().eval().getAsNumber();
            return NumberValue.of(function.apply(count, n2, n3));
        });
    }

    interface FloatFunction {
        float apply();
    }

    interface FloatFunction1 {
        float apply(float n);
    }

    interface FloatFunction2 {
        float apply(float n1, float n2);
    }

    interface FloatFunction3 {
        float apply(float n1, float n2, float n3);
    }
}
