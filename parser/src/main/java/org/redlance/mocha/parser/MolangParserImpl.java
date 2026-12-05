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

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.redlance.mocha.lexer.MolangLexer;
import org.redlance.mocha.lexer.Token;
import org.redlance.mocha.lexer.TokenKind;
import org.redlance.mocha.parser.ast.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static java.util.Objects.requireNonNull;

final class MolangParserImpl implements MolangParser {

    private static final Object UNSET_FLAG = new Object();

    private final MolangLexer lexer;
    private final Set<String> flatNamespaces;

    // the last parsed expression, returned by next()
    // we have to use Object and a flag since null is a valid value too
    private @Nullable Object current = UNSET_FLAG;

    MolangParserImpl(final @NotNull MolangLexer lexer, final @NotNull Set<String> flatNamespaces) {
        this.lexer = requireNonNull(lexer, "lexer");
        requireNonNull(flatNamespaces, "flatNamespaces");
        if (flatNamespaces == RESOURCE_NAMESPACES || flatNamespaces.isEmpty()) {
            this.flatNamespaces = flatNamespaces;
        } else {
            final Set<String> normalized = new HashSet<>(flatNamespaces.size());
            for (final String name : flatNamespaces) {
                normalized.add(requireNonNull(name, "flatNamespace").toLowerCase(Locale.ROOT));
            }
            this.flatNamespaces = normalized;
        }
    }

    //
    // Parses a single expression.
    // Single expressions don't require a left-hand expression
    // to be parsed, e.g. literals, statements, identifiers,
    // wrapped expressions and execution scopes
    //
    private @Nullable Expression parseSingle(final int depth) throws IOException {
        Token token = lexer.current();
        switch (token.kind()) {
            case FLOAT:
                lexer.next();
                String tokenValue = token.value();
                if (tokenValue == null) return null;
                return FloatExpression.of(Float.parseFloat(tokenValue));
            case STRING:
                lexer.next();
                String tvalue = token.value();
                if (tvalue == null) return null;
                return new StringExpression(tvalue);
            case TRUE:
                lexer.next();
                return FloatExpression.ONE;
            case FALSE:
                lexer.next();
                return FloatExpression.ZERO;
            case LPAREN:
                lexer.next();
                // wrapped expression: (expression)
                Expression expression = parseCompoundExpression(0, depth + 1);
                token = lexer.current();
                if (token.kind() == TokenKind.SEMICOLON) {
                    // a statement list: Bedrock runs "(v.a = 1; v.b = 2;)" like the
                    // execution scope "{ v.a = 1; v.b = 2; }"
                    final List<Expression> statements = new ArrayList<>();
                    if (expression != null) statements.add(expression);
                    return parseScopeRest(statements, TokenKind.RPAREN, depth);
                }
                if (token.kind() != TokenKind.RPAREN) {
                    throw new ParseException("Non closed expression", lexer.cursor());
                }
                lexer.next();
                return expression;
            case LBRACE:
                lexer.next();
                return parseScopeRest(new ArrayList<>(), TokenKind.RBRACE, depth);
            case BREAK:
                lexer.next();
                return new StatementExpression(StatementExpression.Op.BREAK);
            case CONTINUE:
                lexer.next();
                return new StatementExpression(StatementExpression.Op.CONTINUE);
            case IDENTIFIER:
                String tovalue = token.value();
                if (tovalue == null) return null;
                Expression expr = new IdentifierExpression(tovalue);
                if (isFlatNamespace(tovalue)) {
                    final Token member = lexer.nextFlatMember();
                    if (member != null) {
                        if (member.kind() == TokenKind.ERROR) {
                            throw new ParseException(member.value(), lexer.cursor());
                        }
                        lexer.next();
                        return new AccessExpression(expr, member.value());
                    }
                }
                token = lexer.next();
                int accessDepth = depth;
                while (token.kind() == TokenKind.DOT) {
                    checkDepth(++accessDepth);
                    token = lexer.next();

                    if (token.kind() != TokenKind.IDENTIFIER) {
                        throw new ParseException("Unexpected token, expected a valid field token", lexer.cursor());
                    }

                    String tokvalue = token.value();
                    if (tokvalue != null) {
                        expr = new AccessExpression(expr, tokvalue);
                    }
                    token = lexer.next();
                }
                return expr;
            case SUB:
                lexer.next();
                final Expression operatedExpression = parseUnaryOperand(depth + 1);
                if (operatedExpression instanceof FloatExpression) {
                    // NEGATE(A) is just parsed as (-A)
                    return FloatExpression.of(-((FloatExpression) operatedExpression).value());
                } else if (operatedExpression != null) {
                    return new UnaryExpression(UnaryExpression.Op.ARITHMETICAL_NEGATION, operatedExpression);
                }
                return null;
            case BANG:
                lexer.next();
                Expression unaryExpr = parseUnaryOperand(depth + 1);
                if (unaryExpr == null) return null;
                return new UnaryExpression(UnaryExpression.Op.LOGICAL_NEGATION, unaryExpr);
            case RETURN:
                lexer.next();
                Expression compoundExpression = parseCompoundExpression(0, depth + 1);
                if (compoundExpression == null) return null;
                return new UnaryExpression(UnaryExpression.Op.RETURN, compoundExpression);
        }

        // an empty statement (";;"), a missing operand ("1 +") or argument ("f(1,)"):
        // returning null here made the caller stop parsing and drop the rest of the script
        if (token.kind() == TokenKind.ERROR) {
            throw new ParseException("Found error token: " + token.value(), lexer.cursor());
        }
        throw new ParseException("Expected an expression, but found " + token.kind(), lexer.cursor());
    }

    private boolean isFlatNamespace(final @NotNull String name) {
        return !flatNamespaces.isEmpty() && flatNamespaces.contains(name.toLowerCase(Locale.ROOT));
    }

    //
    // Parses the statements of an execution scope until its closing token,
    // after the opening token and the statements already in "expressions"
    //
    private @NotNull Expression parseScopeRest(
            final @NotNull List<Expression> expressions,
            final @NotNull TokenKind closing,
            final int depth
    ) throws IOException {
        while (true) {
            // empty statements are skipped, like Bedrock does with "{ v.a = 1;; }"
            while (lexer.current().kind() == TokenKind.SEMICOLON) {
                lexer.next();
            }
            // "{}" and a semicolon after the last statement, as in "{ v.a = 1; }"
            if (lexer.current().kind() == closing) {
                lexer.next();
                break;
            }
            Expression compoundExpression = parseCompoundExpression(0, depth + 1);
            if (compoundExpression != null) expressions.add(compoundExpression);
            final Token token = lexer.current();
            if (token.kind() == closing) {
                lexer.next();
                break;
            } else if (token.kind() == TokenKind.EOF) {
                // end reached but not closed yet, huh?
                throw new ParseException("Found the end before the execution scope closing token", lexer.cursor());
            } else if (token.kind() == TokenKind.ERROR) {
                throw new ParseException("Found an invalid token (error): " + token.value(), lexer.cursor());
            } else if (token.kind() != TokenKind.SEMICOLON) {
                throw new ParseException("Missing semicolon", lexer.cursor());
            }
            lexer.next();
        }
        return new ExecutionScopeExpression(expressions);
    }

    //
    // Bedrock 1.26.66.1 rejects scripts nested deeper than this with "Expression could not
    // be parsed due to stack depth overflow (too many sub-expressions)". Bounding it here
    // also keeps untrusted scripts from overflowing the Java stack during parsing or traversal.
    //
    static final int MAX_DEPTH = 255;

    private void checkDepth(final int depth) throws ParseException {
        if (depth > MAX_DEPTH) {
            throw new ParseException("Too many nested sub-expressions, the maximum depth is " + MAX_DEPTH, lexer.cursor());
        }
    }

    //
    // Parses the operand of an unary operator: a single expression
    // followed by its calls and array accesses, so that "-math.abs(x)"
    // is parsed as "-(math.abs(x))" and not as "(-math.abs)(x)"
    //
    private @Nullable Expression parseUnaryOperand(final int depth) throws IOException {
        checkDepth(depth);
        Expression expr = parseSingle(depth);
        int currentDepth = depth;
        while (expr != null) {
            final TokenKind kind = lexer.current().kind();
            if (kind != TokenKind.LPAREN && kind != TokenKind.LBRACKET) {
                break;
            }
            expr = parseCompound(expr, 0, currentDepth);
            checkDepth(++currentDepth);
        }
        return expr;
    }

    private @Nullable Expression parseCompoundExpression(
            final int lastPrecedence,
            final int depth
    ) throws IOException {
        checkDepth(depth);
        Expression expr = parseSingle(depth);
        if (expr == null) return null;
        int currentDepth = depth;
        while (true) {
            final Expression compoundExpr = parseCompound(expr, lastPrecedence, currentDepth);
            if (compoundExpr == expr) {
                return expr;
            }
            checkDepth(++currentDepth);

            // current token
            final Token current = lexer.current();
            if (current.kind() == TokenKind.EOF || current.kind() == TokenKind.SEMICOLON) {
                // found eof, stop parsing, return expr
                return compoundExpr;
            }

            expr = compoundExpr;
        }
    }

    private @Nullable Expression parseCompound(
            final @Nullable Expression left,
            final int lastPrecedence,
            final int depth
    ) throws IOException {
        Token current = lexer.current();

        switch (current.kind()) {
            case RPAREN:
            case EOF:
                return left;
            case LBRACKET: { // ARRAY ACCESS EXPRESSION: "left["
                current = lexer.next();
                if (current.kind() == TokenKind.RBRACKET) {
                    throw new ParseException("Expected a expression, got RBRACKET", lexer.cursor());
                } else if (current.kind() == TokenKind.EOF) {
                    throw new ParseException("Found EOF before closing RBRACKET", lexer.cursor());
                }

                final Expression index = parseCompoundExpression(0, depth + 1);

                current = lexer.current();
                if (current.kind() == TokenKind.EOF) {
                    throw new ParseException("Found EOF before closing RBRACKET", lexer.cursor());
                } else if (current.kind() != TokenKind.RBRACKET) {
                    throw new ParseException("Expected a closing RBRACKET, found " + current, lexer.cursor());
                }

                lexer.next();
                if (index == null || left == null) return null;
                return new ArrayAccessExpression(left, index);
            }
            case LPAREN: { // CALL EXPRESSION: "left("
                current = lexer.next();
                final List<Expression> arguments = new ArrayList<>();

                // start reading the arguments
                if (current.kind() == TokenKind.EOF) {
                    throw new ParseException("Found EOF before closing RPAREN", lexer.cursor());
                } else if (current.kind() == TokenKind.RPAREN) {
                    // immediately closed
                    lexer.next();
                } else {
                    while (true) {
                        arguments.add(parseCompoundExpression(0, depth + 1));
                        // update current character
                        current = lexer.current();
                        if (current.kind() == TokenKind.EOF) {
                            throw new ParseException("Found EOF before closing RPAREN", lexer.cursor());
                        } else if (current.kind() == TokenKind.RPAREN) {
                            lexer.next();
                            break;
                        } else {
                            if (current.kind() == TokenKind.ERROR) {
                                throw new ParseException("Found error token: " + current.value(), lexer.cursor());
                            } else if (current.kind() != TokenKind.COMMA) {
                                throw new ParseException("Expected a comma, got " + current.kind(), lexer.cursor());
                            }
                            lexer.next();
                        }
                    }
                }

                if (left == null) return null;
                return new CallExpression(left, arguments);
            }
            case QUES: {
                // ternary precedence is the same as the conditional operator
                final int ternaryPrecedence = BinaryExpression.Op.CONDITIONAL.precedence();
                if (lastPrecedence >= ternaryPrecedence) {
                    return left;
                }

                lexer.next();
                final Expression trueValue = parseCompoundExpression(0, depth + 1);

                if (lexer.current().kind() == TokenKind.COLON) {
                    // then it's a ternary expression, since there is a ':', indicating the next expression
                    lexer.next();
                    if (trueValue == null) return null;
                    // the false branch may hold another conditional, so "a ? 1 : b ? 2 : 3"
                    // is "a ? 1 : (b ? 2 : 3)", like in MolangJS and most other implementations
                    Expression compoundExpression = parseCompoundExpression(ternaryPrecedence - 1, depth + 1);
                    if (compoundExpression == null || left == null) return null;
                    return new TernaryConditionalExpression(left, trueValue, compoundExpression);
                } else {
                    if (trueValue == null || left == null) return null;
                    return new BinaryExpression(BinaryExpression.Op.CONDITIONAL, left, trueValue);
                }
            }
        }

        // check for binary expressions
        final BinaryExpression.Op op;

        // @formatter:off
        // I wish this was java 17
        switch (current.kind()) {
            case AMPAMP: op = BinaryExpression.Op.AND; break;
            case BARBAR: op = BinaryExpression.Op.OR; break;
            case LT: op = BinaryExpression.Op.LT; break;
            case LTE: op = BinaryExpression.Op.LTE; break;
            case GT: op = BinaryExpression.Op.GT; break;
            case GTE: op = BinaryExpression.Op.GTE; break;
            case PLUS: op = BinaryExpression.Op.ADD; break;
            case SUB: op = BinaryExpression.Op.SUB; break;
            case STAR: op = BinaryExpression.Op.MUL; break;
            case SLASH: op = BinaryExpression.Op.DIV; break;
            case QUESQUES: op = BinaryExpression.Op.NULL_COALESCE; break;
            case EQ: op = BinaryExpression.Op.ASSIGN; break;
            case EQEQ: op = BinaryExpression.Op.EQ; break;
            case BANGEQ: op = BinaryExpression.Op.NEQ; break;
            case ARROW: op = BinaryExpression.Op.ARROW; break;
            default: return left;
        }
        // @formatter:on

        final int precedence = op.precedence();
        if (lastPrecedence >= precedence) {
            return left;
        }

        lexer.next();
        // a right-associative operator takes everything on its right: "v.x = a ? 1 : 2" assigns the conditional,
        // "v.a = v.b = 1" assigns both and "v.p ?? 0 ? 2 : 3" falls back to the conditional
        final int rightPrecedence = op.rightAssociative() ? precedence - 1 : precedence;
        Expression compoundExpression = parseCompoundExpression(rightPrecedence, depth + 1);
        if (compoundExpression == null || left == null) return null;
        return new BinaryExpression(op, left, compoundExpression);
    }

    @Override
    public @NotNull MolangLexer lexer() {
        return lexer;
    }

    @Override
    public @Nullable Expression current() {
        if (current == UNSET_FLAG) {
            throw new IllegalStateException("No current parsed expression, call next() at least once!");
        }
        return (Expression) current;
    }

    @Override
    public @Nullable Expression next() throws IOException {
        final Expression expr = next0();
        current = expr;
        return expr;
    }

    //
    // Parses an expression until it finds an unexpected token,
    // a semicolon, or an end-of-file token.
    //
    private @Nullable Expression next0() throws IOException {
        Token token = lexer.next();

        // empty statements are skipped, like Bedrock does with "v.a = 1;; v.b = 2"
        while (token.kind() == TokenKind.SEMICOLON) {
            token = lexer.next();
        }

        if (token.kind() == TokenKind.EOF) {
            // reached end-of-file!
            return null;
        }

        if (token.kind() == TokenKind.ERROR) {
            // tokenization error!
            throw new ParseException("Found an invalid token (error): " + token.value(), cursor());
        }

        final Expression expression = parseCompoundExpression(0, 1);

        // check current token, should be a semicolon or an eof
        token = lexer.current();
        if (token.kind() != TokenKind.EOF && token.kind() != TokenKind.SEMICOLON) {
            throw new ParseException("Expected a semicolon, but was " + token, lexer.cursor());
        }

        return expression;
    }

    @Override
    public void close() throws IOException {
        this.lexer.close();
    }

}