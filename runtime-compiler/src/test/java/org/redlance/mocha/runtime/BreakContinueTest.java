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
import org.redlance.mocha.runtime.binding.Binding;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BreakContinueTest {
    @Test
    void test_break() {
        final float value = MochaEngine.createStandard().interpreter().eval(String.join("\n",
                "t.i = 0;",
                "loop(10, {",
                "    t.i = t.i + 1;",
                "    (t.i >= 5) ? break;",
                "});",
                "return t.i;"
        ));
        assertEquals(5.0F, value);
    }

    @Test
    void test_continue() {
        final float value = MochaEngine.createStandard().interpreter().eval(
                "t.i = 0;" +
                        "t.sum = 0;" +
                        "loop(20, {" +
                        "t.i = t.i + 1;" +
                        "((t.i < 8) || (t.i > 17)) ? continue;" +
                        "t.sum = t.sum + t.i;" +
                        "});" +
                        "return t.sum;"
        );
        assertEquals(125.0F, value);
    }

    @Test
    void test_for_each_break() {
        final MolangInterpreter<?> interpreter = withFive();
        assertEquals(2.0F, interpreter.eval("t.n = 0; for_each(t.e, q.five(), { t.n = t.n + 1; (t.n >= 2) ? break; }); return t.n;"));
        // it ends only the for_each
        assertEquals(1.0F, interpreter.eval("t.r = 0; 1 ? { for_each(t.e, q.five(), { break; }); t.r = 1; }; return t.r;"));
        assertEquals(3.0F, interpreter.eval("t.c = 0; loop(3, { for_each(t.e, q.five(), { break; }); t.c = t.c + 1; }); return t.c;"));
    }

    @Test
    void test_for_each_continue() {
        assertEquals(5.0F, withFive().eval("t.s = 0; for_each(t.e, q.five(), { t.k = 1; t.s = t.s + 1; (t.s == 1) ? continue; }); return t.s;"));
    }

    private static MolangInterpreter<?> withFive() {
        final MolangInterpreter<?> interpreter = MochaEngine.createStandard().interpreter();
        interpreter.bind(Five.class);
        return interpreter;
    }

    @Binding({"query", "q"})
    public static final class Five {
        @Binding("five")
        public static double[] five() {
            return new double[]{1D, 2D, 3D, 4D, 5D};
        }
    }
}
