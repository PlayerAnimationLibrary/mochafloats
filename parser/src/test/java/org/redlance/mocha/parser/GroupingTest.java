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
package org.redlance.mocha.parser;

import org.junit.jupiter.api.Test;
import org.redlance.mocha.parser.ast.*;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.redlance.mocha.parser.ParserAssertions.assertCreateSameTree;
import static org.redlance.mocha.parser.ParserAssertions.assertCreateTree;

/**
 * Grouping of assignments and conditionals, and incomplete scripts, decided
 * by what Bedrock and the majority of other MoLang implementations do.
 */
class GroupingTest {
    private static Expression access(final String object, final String property) {
        return new AccessExpression(new IdentifierExpression(object), property);
    }

    @Test
    void assignment_takes_the_whole_conditional() throws ParseException {
        assertCreateTree("v.x = 1 ? 5 : 6", new BinaryExpression(
                BinaryExpression.Op.ASSIGN,
                access("v", "x"),
                new TernaryConditionalExpression(FloatExpression.ONE, FloatExpression.of(5), FloatExpression.of(6))
        ));
        assertCreateSameTree("v.a = (v.b = 1)", "v.a = v.b = 1");
        assertCreateSameTree("t.a = (t.b ?? 3)", "t.a = t.b ?? 3");
        assertCreateSameTree("v.x = (q.a ? 1)", "v.x = q.a ? 1");
    }

    @Test
    void conditionals_group_from_the_right() throws ParseException {
        assertCreateTree("1 ? 2 : 3 ? 4 : 5", new TernaryConditionalExpression(
                FloatExpression.ONE,
                FloatExpression.of(2),
                new TernaryConditionalExpression(FloatExpression.of(3), FloatExpression.of(4), FloatExpression.of(5))
        ));
        assertCreateTree("(1 ? 2 : 3) ? 4 : 5", new TernaryConditionalExpression(
                new TernaryConditionalExpression(FloatExpression.ONE, FloatExpression.of(2), FloatExpression.of(3)),
                FloatExpression.of(4),
                FloatExpression.of(5)
        ));
        assertCreateSameTree("q.a ? 1 : (q.b + 1)", "q.a ? 1 : q.b + 1");
        assertCreateSameTree("(q.a == 1) ? 2 : 3", "q.a == 1 ? 2 : 3");
    }

    @Test
    void null_coalescing_takes_the_whole_conditional() throws ParseException {
        // a Bedrock 1.26.60 client, PAL probe add-on, 2026-12-05: "v.p = 5; v.p ?? 0 ? 2 : 3" gives 5
        assertCreateSameTree("v.p ?? (0 ? 2 : 3)", "v.p ?? 0 ? 2 : 3");
    }

    @Test
    void incomplete_scripts_are_errors() {
        for (final String code : new String[]{
                "1 +",
                "math.abs(1,)",
                "q.a ? : 1",
                "return;"
        }) {
            assertThrows(ParseException.class, () -> MolangParser.parseAll(code), code);
        }
    }

    @Test
    void empty_statements_are_skipped() throws IOException {
        assertEquals(MolangParser.parseAll("v.a = 1; v.b = 2; return v.b;"), MolangParser.parseAll("v.a = 1;; v.b = 2; return v.b;"));
        assertEquals(MolangParser.parseAll("v.a = 1; return 5;"), MolangParser.parseAll("v.a = 1; ; return 5;"));
        assertEquals(MolangParser.parseAll("v.a = 1"), MolangParser.parseAll(";; v.a = 1;;"));
        assertEquals(MolangParser.parseAll("{ v.a = 1; }"), MolangParser.parseAll("{ ; v.a = 1;; }"));
    }

    @Test
    void parenthesized_statement_lists_are_execution_scopes() throws ParseException {
        // Bedrock 1.26.66.1 runs these, The Hive's studio lights and vanilla entities use them
        assertCreateSameTree("v.t ? (v.a = 1; v.b = 2;) : (v.a = 3;)", "v.t ? { v.a = 1; v.b = 2; } : { v.a = 3; }");
        assertCreateSameTree("(v.g = 1; v.h = 2;)", "{ v.g = 1; v.h = 2; }");
        assertCreateSameTree("q.done ? (v.scared = 0; return true;) : 0", "q.done ? { v.scared = 0; return true; } : 0");
        assertCreateSameTree("(v.a = 1;)", "{ v.a = 1; }");
        // a single wrapped expression is still just that expression
        assertCreateSameTree("(v.a = 1)", "v.a = 1");
    }

    @Test
    void decimals_may_omit_the_leading_zero() throws ParseException {
        // Bedrock 1.26.66.1 evaluates "v.a = .5;" to 0.5 and ".25 + .25" to 0.5
        assertCreateSameTree("v.a = .5", "v.a = 0.5");
        assertCreateSameTree(".25 + .25", "0.25 + 0.25");
        assertCreateSameTree("-.5 * v.x", "-0.5 * v.x");
        assertCreateSameTree("math.random(-.3, .3)", "math.random(-0.3, 0.3)");
        assertCreateSameTree(".5e1", "5");
        assertCreateSameTree(".5f", "0.5");
        for (final String code : new String[]{".", ". 5", ".a", "v.a = .;", ".5.3", ".5e", ".5foo"}) {
            assertThrows(ParseException.class, () -> MolangParser.parseAll(code), code);
        }
    }

    @Test
    void resource_aliases_are_flat_names() throws ParseException {
        // Bedrock render controllers name entity textures, geometries and materials with flat aliases
        assertCreateTree("Texture.num.0", new AccessExpression(new IdentifierExpression("Texture"), "num.0"));
        assertCreateTree("Geometry.hologram.digit.1", new AccessExpression(new IdentifierExpression("Geometry"), "hologram.digit.1"));
        assertCreateTree("material.evoker.v1.8", new AccessExpression(new IdentifierExpression("material"), "evoker.v1.8"));
        assertCreateTree("Texture.num.00", new AccessExpression(new IdentifierExpression("Texture"), "num.00"));
        assertCreateTree("Texture.num.1.5", new AccessExpression(new IdentifierExpression("Texture"), "num.1.5"));
        assertCreateTree("Texture.default", new AccessExpression(new IdentifierExpression("Texture"), "default"));
        assertCreateTree("Texture.0", new AccessExpression(new IdentifierExpression("Texture"), "0"));
        // segments are read raw, so float suffixes, scientific notation and keywords stay intact
        assertCreateTree("Texture.num.0f", new AccessExpression(new IdentifierExpression("Texture"), "num.0f"));
        assertCreateTree("Texture.num.0final", new AccessExpression(new IdentifierExpression("Texture"), "num.0final"));
        assertCreateTree("Texture.num.1e", new AccessExpression(new IdentifierExpression("Texture"), "num.1e"));
        assertCreateTree("Texture.num.1e-2", new BinaryExpression(BinaryExpression.Op.SUB,
                new AccessExpression(new IdentifierExpression("Texture"), "num.1e"), FloatExpression.of(2)));
        assertCreateTree("Texture.num.1e+2", new BinaryExpression(BinaryExpression.Op.ADD,
                new AccessExpression(new IdentifierExpression("Texture"), "num.1e"), FloatExpression.of(2)));
        assertCreateTree("Texture.true", new AccessExpression(new IdentifierExpression("Texture"), "true"));
        assertCreateTree("Texture.num.return", new AccessExpression(new IdentifierExpression("Texture"), "num.return"));
        assertCreateTree("q.a ? Texture.num.0 : Texture.num.1", new TernaryConditionalExpression(
                access("q", "a"),
                new AccessExpression(new IdentifierExpression("Texture"), "num.0"),
                new AccessExpression(new IdentifierExpression("Texture"), "num.1")
        ));
        // an alias ends where its parts stop touching
        assertCreateTree("Texture.num + 1", new BinaryExpression(BinaryExpression.Op.ADD,
                new AccessExpression(new IdentifierExpression("Texture"), "num"), FloatExpression.ONE));
        assertCreateTree("Texture + 1", new BinaryExpression(BinaryExpression.Op.ADD,
                new IdentifierExpression("Texture"), FloatExpression.ONE));
        // malformed aliases with missing segments, trailing/double dots, or spaces
        for (final String code : new String[]{
                "Texture.",
                "Texture.num.",
                "Texture.num..0",
                "Texture.num.0.+1",
                "Texture. num.0",
                "Texture.num .0",
                "v.num.0"
        }) {
            assertThrows(ParseException.class, () -> MolangParser.parseAll(code), code);
        }
        // other identifiers keep nested members
        assertCreateTree("v.a.b", new AccessExpression(access("v", "a"), "b"));
        assertCreateTree("v.texture.a.b", new AccessExpression(new AccessExpression(access("v", "texture"), "a"), "b"));
    }

    @Test
    void flat_namespaces_are_configurable() throws IOException {
        // passing Set.of() disables flat parsing so texture.a.b stays nested
        assertEquals(
                List.of(new AccessExpression(access("texture", "a"), "b")),
                MolangParser.parseAll("texture.a.b", Set.of())
        );
        assertThrows(ParseException.class, () -> MolangParser.parseAll("Texture.num.0", Set.of()));
        // custom namespaces (matched case-insensitively) can be added
        assertEquals(
                List.of(new AccessExpression(new IdentifierExpression("Custom"), "foo.0")),
                MolangParser.parseAll("Custom.foo.0", Set.of("CUSTOM"))
        );
    }

    @Test
    void unclosed_statement_lists_are_errors() {
        // Bedrock 1.26.66.1: "Could not find Right Parenthesis ')' to close section"
        for (final String code : new String[]{
                "v.t ? (v.k = 1; v.l = 2; : (v.k = 3;)",
                "(v.a = 1; v.b = 2;",
                "(v.a = 1; v.b = 2 v.c = 3;)"
        }) {
            assertThrows(ParseException.class, () -> MolangParser.parseAll(code), code);
        }
    }

    private static String nested(final int depth) {
        final StringBuilder builder = new StringBuilder("v.d = ");
        for (int i = 0; i < depth; i++) builder.append('(');
        builder.append('1');
        for (int i = 0; i < depth; i++) builder.append(')');
        return builder.append(';').toString();
    }

    @Test
    void nesting_is_bounded_like_bedrock() throws IOException {
        // Bedrock 1.26.66.1 loads "v.d = (((...1...)));" with 253 parentheses and rejects 254:
        // "Expression could not be parsed due to stack depth overflow (too many sub-expressions)"
        assertEquals(1, MolangParser.parseAll(nested(253)).size());
        assertThrows(ParseException.class, () -> MolangParser.parseAll(nested(254)));
    }

    @Test
    void untrusted_deep_scripts_fail_to_parse_instead_of_overflowing() {
        final StringBuilder negations = new StringBuilder();
        final StringBuilder calls = new StringBuilder();
        final StringBuilder additions = new StringBuilder("1");
        final StringBuilder accesses = new StringBuilder("a");
        final StringBuilder indices = new StringBuilder("a");
        final StringBuilder chainedCalls = new StringBuilder("a");
        final StringBuilder unaryChainedCalls = new StringBuilder("-a");
        final StringBuilder nestedScopes = new StringBuilder();
        for (int i = 0; i < 100_000; i++) {
            negations.append('-');
            calls.append("math.abs(");
            additions.append("+1");
            accesses.append(".b");
            indices.append("[0]");
            chainedCalls.append("()");
            unaryChainedCalls.append("()");
            nestedScopes.append("(1; ");
        }
        for (final String code : new String[]{
                nested(100_000),
                negations + "1",
                calls + "1",
                additions.toString(),
                accesses.toString(),
                indices.toString(),
                chainedCalls.toString(),
                unaryChainedCalls.toString(),
                nestedScopes + "1;"
        }) {
            assertThrows(ParseException.class, () -> MolangParser.parseAll(code));
        }
    }

    @Test
    void complete_scripts_still_parse() throws IOException {
        assertEquals(1, MolangParser.parseAll("math.pi;").size());
        assertEquals(2, MolangParser.parseAll("v.a = 1; return v.a;").size());
        assertEquals(1, MolangParser.parseAll("loop(2, {})").size());
        assertEquals(1, MolangParser.parseAll("loop(2, { v.a = v.a + 1; })").size());
        assertEquals(1, MolangParser.parseAll("loop(2, { v.a = v.a + 1; v.b = 1 })").size());
        assertEquals(0, MolangParser.parseAll("").size());
    }
}
