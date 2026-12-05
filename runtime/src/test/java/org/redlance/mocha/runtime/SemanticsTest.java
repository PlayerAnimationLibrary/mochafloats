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
package org.redlance.mocha.runtime;

import org.junit.jupiter.api.Test;
import org.redlance.mocha.runtime.value.MutableObjectBinding;
import org.redlance.mocha.runtime.value.Value;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Behaviour decided by what Bedrock and the majority of other MoLang
 * implementations (MolangJS, bridge's molang, bedrockk/MoLang, Moonflower's
 * molang-compiler, molang-py) do.
 */
class SemanticsTest {
    private static final int SAMPLES = 5_000;

    @Test
    void strings_compare_by_text() {
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(0F, molang.eval("'a' == 'b'"));
        assertEquals(1F, molang.eval("'a' == 'a'"));
        assertEquals(1F, molang.eval("'a' != 'b'"));
        assertEquals(0F, molang.eval("'a' != 'a'"));
        assertEquals(1F, molang.eval("v.name = 'steve'; return v.name == 'steve';"));
        assertEquals(0F, molang.eval("v.name = 'steve'; return v.name == 'alex';"));
        // a string and a number still compare as numbers, a string being 0
        assertEquals(1F, molang.eval("'a' == 0"));
    }

    @Test
    void halves_round_away_from_zero() {
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(-3F, molang.eval("math.round(-2.5)"));
        assertEquals(3F, molang.eval("math.round(2.5)"));
        assertEquals(-2F, molang.eval("math.round(-2.4)"));
        assertEquals(11F, molang.eval("math.round(10.5)"));
        assertEquals(0F, molang.eval("math.round(0.49999997)"));
    }

    @Test
    void sign_of_zero_is_one() {
        // results from a Bedrock 1.26.60 client, PAL probe add-on, 2026-12-05
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(1F, molang.eval("math.sign(0)"));
    }

    @Test
    void min_angle_excludes_180() {
        // results from a Bedrock 1.26.60 client, PAL probe add-on, 2026-12-05
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(-180F, molang.eval("math.min_angle(180)"));
        assertEquals(-180F, molang.eval("math.min_angle(540)"));
        assertEquals(-180F, molang.eval("math.min_angle(-180)"));
        assertEquals(179.9999F, molang.eval("math.min_angle(-180.0001)"), 1e-4F);
    }

    @Test
    void clamp_applies_the_lower_bound_first() {
        // results from a Bedrock 1.26.60 client, PAL probe add-on, 2026-12-05
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(0F, molang.eval("math.clamp(5, 10, 0)"));
    }

    @Test
    void lerprotate_starts_from_the_first_angle() {
        // results from a Bedrock 1.26.60 client, PAL probe add-on, 2026-12-05
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(-90F, molang.eval("math.lerprotate(0, 180, 0.5)"));
        assertEquals(-175F, molang.eval("math.lerprotate(-170, 170, 0.25)"));
        assertEquals(5F, molang.eval("math.lerprotate(10, 350, 0.25)"));
    }

    @Test
    void die_roll_truncates_the_roll_count() {
        // results from a Bedrock 1.26.60 client, PAL probe add-on, 2026-12-05
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(2F, molang.eval("math.die_roll_integer(2.7, 1, 1)"));
        assertEquals(2F, molang.eval("math.die_roll(2.5, 1, 1)"));
    }

    @Test
    void die_roll_integer_truncates_its_bounds() {
        // results from a Bedrock 1.26.60 client, PAL probe add-on, 2026-12-05
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(Set.of(0F, 1F, 2F, 3F), sample(molang, "math.die_roll_integer(1, 0.5, 3.5)"));
    }

    @Test
    void random_integer_clamps_the_floor_of_a_random_number() {
        // results from a Bedrock 1.26.60 client, PAL probe add-on, 2026-12-05
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(2.7F, molang.eval("math.random_integer(2.7, 2.7)"));
        assertEquals(Set.of(1.4F, 2F, 3F, 3.4F), sample(molang, "math.random_integer(1.4, 3.4)"));
        // the floor of a number in [0.9, 2.1) is 1 five times in six
        final Map<Float, Integer> counts = new HashMap<>();
        for (int i = 0; i < SAMPLES; i++) {
            counts.merge(molang.eval("math.random_integer(0.9, 1.1)"), 1, Integer::sum);
        }
        assertEquals(Set.of(0.9F, 1F, 1.1F), counts.keySet(), counts::toString);
        final int share = counts.get(1F) * 100 / SAMPLES;
        assertTrue(share >= 75 && share <= 90, counts::toString);
    }

    @Test
    void nan_and_infinities_are_kept() {
        // results from a Bedrock 1.26.60 client, PAL probe add-on, 2026-12-05
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(0F, molang.eval("math.sqrt(-1) == math.sqrt(-1)"));
        assertEquals(1F, molang.eval("math.sqrt(-1) ? 1 : 2"));
        assertEquals(1F, molang.eval("math.ln(0) < -1000000"));
        assertEquals(1F, molang.eval("math.exp(100) > 1000000"));
        assertTrue(Float.isNaN(molang.eval("math.acos(2)")));
        assertTrue(Float.isNaN(molang.eval("math.asin(-2)")));
        assertTrue(Float.isNaN(molang.eval("math.inverse_lerp(5, 5, 5)")));
    }

    @Test
    void assignments_create_the_structs_on_their_path() {
        // results from a Bedrock 1.26.60 client, PAL probe add-on, 2026-12-05
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(5F, molang.eval("t.pos.x = 5; return t.pos.x;"));
        assertEquals(5F, molang.eval("t.s.a = 2; t.s.b = 3; return t.s.a + t.s.b;"));
        assertEquals(7F, molang.eval("t.a.x = 7; t.b = t.a; return t.b.x;"));
        assertEquals(4F, molang.eval("v.vs.y = 4; return v.vs.y;"));
    }

    @Test
    void blocks_in_conditionals_run() {
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(4F, molang.eval("v.w = 0; 1 ? { v.w = 4; } : { v.w = 5; }; return v.w;"));
        assertEquals(5F, molang.eval("v.w = 0; 0 ? { v.w = 4; } : { v.w = 5; }; return v.w;"));
        assertEquals(4F, molang.eval("v.q = 0; 1 ? { v.q = 4; }; return v.q;"));
        assertEquals(2F, molang.eval("t.i = 0; t.x = 0; loop(5, { t.i = t.i + 1; (t.i > 2) ? { break; } : { t.x = t.i; }; }); return t.x;"));
    }

    @Test
    void return_in_a_loop_ends_the_expression() {
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        // results from a Bedrock 1.26.60 client, PAL probe add-on, 2026-12-05
        assertEquals(2F, molang.eval("t.n = 1; loop(3, { t.n = t.n + 1; return t.n; }); return 9;"));
        // through every loop it is in
        assertEquals(5F, molang.eval("loop(3, { loop(3, { return 5; }); }); return 1;"));
    }

    @Test
    void parenthesized_statement_lists_run_like_blocks() {
        // results from a Bedrock Dedicated Server 1.26.66.1 behavior pack
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(34F, molang.eval("v.first = 0; v.first ? (v.a = 1; v.b = 2;) : (v.a = 3; v.b = 4;); return v.a * 10 + v.b;"));
        assertEquals(56F, molang.eval("v.first = 1; v.first ? (v.first = 0; v.c = 5; v.d = 6;) : (v.c = 7; v.d = 8;); return v.c * 10 + v.d + v.first;"));
        // return inside a scope must both set the return value and stop subsequent statements
        assertEquals(42F, molang.eval("v.s = 1; v.r = 1 ? (v.s = 0; return 42; v.s = 99;) : 0; return 7;"));
        assertEquals(0F, molang.eval("return v.s;"));
        // bare statement lists at top level and nested in scopes also run
        assertEquals(12F, molang.eval("(v.g = 1; v.h = 2;); return v.g * 10 + v.h;"));
        assertEquals(34F, molang.eval("{ (v.g = 3; v.h = 4;); }; return v.g * 10 + v.h;"));
    }

    @Test
    void float_suffixes_are_ignored() {
        // results from a Bedrock Dedicated Server 1.26.66.1 behavior pack
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(1.5F, molang.eval("v.b = 1.5f; return v.b;"));
        assertEquals(2F, molang.eval("v.b2 = 2f + 0.0F; return v.b2;"));
        assertEquals(1.5F, molang.eval("1 ? 1.5f : 1.0f"));
        assertEquals(0.25F, molang.eval("0.25 - 0 * 0.01f"));
    }

    @Test
    void decimals_without_a_leading_zero() {
        // results from a Bedrock Dedicated Server 1.26.66.1 behavior pack
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(0.5F, molang.eval("v.a = .5; return v.a;"));
        assertEquals(0.5F, molang.eval("v.a2 = .25 + .25; return v.a2;"));
    }

    @Test
    void resource_aliases_resolve_as_one_name() {
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        final MutableObjectBinding textures = new MutableObjectBinding();
        textures.set("num.0", Value.of(7));
        textures.set("num.1", Value.of(8));
        textures.set("num.0f", Value.of(9));
        textures.block();
        molang.scope().set("texture", textures);
        assertEquals(7F, molang.eval("Texture.num.0"));
        assertEquals(8F, molang.eval("0 ? Texture.num.0 : texture.num.1"));
        assertEquals(9F, molang.eval("Texture.num.0f"));
        assertEquals(9.5F, molang.eval("Texture.num.0 + 2.5"));

        // flat namespaces can be disabled or customized per interpreter
        final MutableObjectBinding nested = new MutableObjectBinding();
        nested.set("b", Value.of(11));
        final MutableObjectBinding textureObj = new MutableObjectBinding();
        textureObj.set("a", nested);
        final MolangInterpreter<?> strict = MolangInterpreter.standard().flatNamespaces(Set.of());
        strict.scope().set("texture", textureObj);
        assertEquals(11F, strict.eval("texture.a.b"));
    }

    @Test
    void only_missing_values_fall_back() {
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        molang.scope().set("q", new MutableObjectBinding());
        assertEquals(0F, molang.eval("v.zero = 0; return v.zero ?? 7;"));
        assertEquals(2F, molang.eval("v.two = 2; return v.two ?? 7;"));
        assertEquals(7F, molang.eval("v.never ?? 7"));
        assertEquals(3F, molang.eval("t.x ?? 3"));
        assertEquals(4F, molang.eval("q.missing ?? 4"));
        assertEquals(5F, molang.eval("unknown ?? 5"));
        assertEquals(6F, molang.eval("unknown.thing ?? 6"));
        assertEquals((float) Math.PI, molang.eval("math.pi ?? 1"), 1e-6F);
    }

    @Test
    void empty_and_reversed_ranges() {
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(1F, molang.eval("math.random(1, 1)"));
        assertEquals(2F, molang.eval("math.random_integer(2, 2)"));
        assertEquals(3F, molang.eval("math.die_roll(3, 1, 1)"));
        assertEquals(2F, molang.eval("math.die_roll_integer(2, 1, 1)"));
        for (int i = 0; i < SAMPLES; i++) {
            final float value = molang.eval("math.random(5, 1)");
            assertTrue(value >= 1 && value <= 5, () -> "math.random(5, 1) = " + value);
        }
        assertEquals(Set.of(1F, 2F, 3F), sample(molang, "math.random_integer(3, 1)"));
    }

    @Test
    void integer_ranges_include_both_bounds() {
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        assertEquals(Set.of(1F, 2F, 3F), sample(molang, "math.random_integer(1, 3)"));
        assertEquals(Set.of(1F, 2F, 3F), sample(molang, "math.die_roll_integer(1, 1, 3)"));
        assertEquals(Set.of(2F, 3F, 4F), sample(molang, "math.die_roll_integer(2, 1, 2)"));
    }

    @Test
    void die_roll_sums_rolls_between_the_bounds() {
        final MolangInterpreter<?> molang = MolangInterpreter.standard();
        boolean fractional = false;
        for (int i = 0; i < SAMPLES; i++) {
            final float value = molang.eval("math.die_roll(1, 5, 6)");
            assertTrue(value >= 5 && value <= 6, () -> "math.die_roll(1, 5, 6) = " + value);
            fractional |= value != (int) value;
        }
        assertTrue(fractional, "math.die_roll returns fractional rolls");
        for (int i = 0; i < SAMPLES; i++) {
            final float value = molang.eval("math.die_roll(2, 1, 2)");
            assertTrue(value >= 2 && value <= 4, () -> "math.die_roll(2, 1, 2) = " + value);
        }
    }

    private static Set<Float> sample(final MolangInterpreter<?> molang, final String code) {
        final Set<Float> values = new HashSet<>();
        for (int i = 0; i < SAMPLES; i++) {
            values.add(molang.eval(code));
        }
        return values;
    }
}
