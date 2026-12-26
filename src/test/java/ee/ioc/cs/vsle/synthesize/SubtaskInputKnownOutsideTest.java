package ee.ioc.cs.vsle.synthesize;

/*-
 * #%L
 * CoCoViLa
 * %%
 * Copyright (C) 2003 - 2017 Institute of Cybernetics at Tallinn University of Technology
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A subtask whose input already has a value outside: the body has to compute
 * again everything that depends on the input, and may reuse the rest.
 * In every test {@code at10} calls the subtask with 10.
 */
public class SubtaskInputKnownOutsideTest {

    private static final String AT_10 = """
            double at10(Subtask s) { return (Double) s.run(new Object[] { 10.0 })[0]; }
            """;

    @TempDir
    Path packageDir;

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void valueComputedFromTheInput(boolean computeAll) throws Throwable {
        component("""
                double x, y, r;
                x -> y {sq};
                [x -> y] -> r {at10};""", """
                double sq(double x) { return x * x; }
                """);

        SynthesizedProgram program = run("c.x = 3;", computeAll);

        assertEquals(100.0, program.get("c.r"));
        if (computeAll) {
            assertEquals(9.0, program.get("c.y"));
        }
    }

    /** y depends on x through t, and also on a, which is taken from outside. */
    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void valueComputedFromTheInputIndirectly(boolean computeAll) throws Throwable {
        component("""
                double b, a, x, t, y, r;
                b -> a {once};
                x -> t {sq};
                t, a -> y {add};
                [x -> y] -> r {at10};""", """
                int calls;
                double once(double b) { if (calls++ > 0) throw new IllegalStateException(); return b + 1; }
                double sq(double x) { return x * x; }
                double add(double t, double a) { return t + a; }
                """);

        assertEquals(105.0, run("c.x = 3; c.b = 4;", computeAll).get("c.r"));
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void valueComputedByAnEquation(boolean computeAll) throws Throwable {
        component("""
                double x, y, r;
                y = 2 * x + 1;
                [x -> y] -> r {at10};""", "");

        assertEquals(21.0, run("c.x = 3;", computeAll).get("c.r"));
    }

    /** z depends on x, as the body of the first subtask uses the value of y. */
    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void valueComputedWithASubtaskThatUsedTheInput(boolean computeAll) throws Throwable {
        component("""
                double x, y, u, v, z, r;
                x -> y {sq};
                u, y -> v {add};
                [u -> v] -> z {at1};
                [x -> z] -> r {at10};""", """
                double sq(double x) { return x * x; }
                double add(double u, double y) { return u + y; }
                double at1(Subtask s) { return (Double) s.run(new Object[] { 1.0 })[0]; }
                """);

        assertEquals(101.0, run("c.x = 3;", computeAll).get("c.r"));
    }

    /** The body of the first subtask computes t, which is given in the second one: s is 3 * 10 there. */
    @ParameterizedTest
    @ValueSource(strings = {
            "[n -> t] -> s {sum}; [t -> s] -> r {at10};",
            "[t -> s] -> r {at10}; [n -> t] -> s {sum};" })
    public void valueComputedWithASubtaskThatComputesTheInput(String subtasks) throws Throwable {
        component("""
                double n, t, s, r;
                n -> t {twice};
                """ + subtasks, """
                double twice(double n) { return 2 * n; }
                double sum(Subtask s) {
                    double sum = 0;
                    for (double n = 1; n <= 3; n++) sum += (Double) s.run(new Object[] { n })[0];
                    return sum;
                }
                """);

        assertEquals(30.0, run("", false).get("c.r"));
        SynthesizedProgram all = run("", true);
        assertEquals(30.0, all.get("c.r"));
        assertEquals(12.0, all.get("c.s"));
    }

    /** The first subtask binds x itself, so z does not depend on the value of x outside. */
    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void valueComputedWithASubtaskOverTheSameInput(boolean computeAll) throws Throwable {
        component("""
                double x, y, z, w, r;
                x -> y {sq};
                [x -> y] -> z {at1};
                z, x -> w {add};
                [x -> w] -> r {at10};""", """
                double sq(double x) { return x * x; }
                double add(double u, double y) { return u + y; }
                int calls;
                double at1(Subtask s) {
                    if (calls++ > 0) throw new IllegalStateException();
                    return (Double) s.run(new Object[] { 2.0 })[0];
                }
                """);

        assertEquals(14.0, run("c.x = 3;", computeAll).get("c.r"));
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void valueComputedFromAnAliasOfTheInput(boolean computeAll) throws Throwable {
        component("""
                double x, b, y, r;
                alias (double) p = (x, b);
                p -> y {sum};
                [x -> y] -> r {at10};""", """
                double sum(double[] p) { return p[0] + p[1]; }
                """);

        assertEquals(14.0, run("c.x = 3; c.b = 4;", computeAll).get("c.r"));
    }

    /** The alias is computed as a whole, so its value doesn't come from x. */
    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void valueComputedFromAnAliasSetAsAWhole(boolean computeAll) throws Throwable {
        component("""
                double a, x, b, y, r;
                alias (double) p = (x, b);
                a -> p {both};
                p -> y {sum};
                [x -> y] -> r {at10};""", """
                double[] both(double a) { return new double[] { a, a + 1 }; }
                double sum(double[] p) { return p[0] + p[1]; }
                """);

        assertEquals(14.0, run("c.a = 3;", computeAll).get("c.r"));
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void inputIsAnAlias(boolean computeAll) throws Throwable {
        component("""
                double x, b, y, r;
                alias (double) p = (x, b);
                x, b -> y {add};
                [p -> y] -> r {at1020};""", """
                double add(double x, double b) { return x + b; }
                double at1020(Subtask s) { return (Double) s.run(new Object[] { new double[] { 10, 20 } })[0]; }
                """);

        assertEquals(30.0, run("c.x = 3; c.b = 4;", computeAll).get("c.r"));
    }

    /** The second relation sets z again, from x, so this value of z counts. */
    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void valueSetAgainFromTheInput(boolean computeAll) throws Throwable {
        component("""
                double a, x, z, w, r;
                alias (double) both = (z, w);
                a -> z {id};
                x, a -> both {squares};
                [x -> both] -> r {at10sum};""", """
                double id(double a) { return a; }
                double[] squares(double x, double a) { return new double[] { x * x, a }; }
                double at10sum(Subtask s) {
                    double[] both = (double[]) s.run(new Object[] { 10.0 })[0];
                    return both[0] + both[1];
                }
                """);

        assertEquals(105.0, run("c.a = 5; c.x = 3;", computeAll).get("c.r"));
    }

    /** Only w would need pair again, but nothing needs w, and pair would replace the given z. */
    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void inputIsNotReplacedByARelationTheBodyDoesNotNeed(boolean computeAll) throws Throwable {
        component("""
                double x, z, w, u, y, r;
                alias (double) both = (z, w);
                x -> both {pair};
                z, u -> y {add};
                [x, z, u -> y] -> r {apply};""", """
                double[] pair(double x) { return new double[] { x, x + 1 }; }
                double add(double z, double u) { return z + u; }
                double apply(Subtask s) { return (Double) s.run(new Object[] { 10.0, 20.0, 1.0 })[0]; }
                """);

        assertEquals(21.0, run("c.x = 3;", computeAll).get("c.r"));
        assertEquals(21.0, run("", computeAll).get("c.r"));
    }

    /** In the outer body y comes from the given a, so it does not depend on x there. */
    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void valueRecomputedInTheOuterBodyIsUsedInTheInnerOne(boolean computeAll) throws Throwable {
        component("""
                double x, a, y, u, z, r;
                x -> a {inc};
                a -> y {sq};
                [x -> y], u -> z {inner};
                [a, u -> z] -> r {outer};""", """
                double inc(double x) { return x + 1; }
                double sq(double a) { return a * a; }
                double inner(Subtask s, double u) { return at10(s) + u; }
                double outer(Subtask s) { return (Double) s.run(new Object[] { 5.0, 1.0 })[0]; }
                """);

        assertEquals(26.0, run("c.x = 3;", computeAll).get("c.r"));
    }

    /** a comes from the caller of the outermost subtask, so it is not computed from the innermost x. */
    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void inputOfTheOutermostSubtaskIsKeptInTheInnermostOne(boolean computeAll) throws Throwable {
        component("""
                double x, a, y, v, z, u, w, r;
                x -> a {inc};
                a -> y {sq};
                [x -> y], v -> z {inner};
                [v -> z], u -> w {inner};
                [a, u -> w] -> r {outer};""", """
                double inc(double x) { return x + 1; }
                double sq(double a) { return a * a; }
                double inner(Subtask s, double v) { return at10(s) + v; }
                double outer(Subtask s) { return (Double) s.run(new Object[] { 5.0, 1.0 })[0]; }
                """);

        assertEquals(36.0, run("c.x = 3;", computeAll).get("c.r"));
    }

    /**
     * The first method computes y outside, so the relation x, t -> y is not needed there.
     * It is in the last subtask, where the first method would need r itself.
     */
    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void valueComputedByARelationNotNeededOutside(boolean computeAll) throws Throwable {
        component("""
                double x, y, p, t, r;
                p -> y {inc};
                x, t -> y {add};
                [p -> r], x -> y {withR};
                [p -> y] -> t {at10};
                [x -> y] -> r {at10};""", """
                double inc(double p) { return p + 1; }
                double add(double x, double t) { return x + t; }
                double withR(Subtask s, double x) { return at10(s) + x; }
                """);

        assertEquals(21.0, run("c.x = 3;", computeAll).get("c.r"));
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    public void inputIsAnElementOfAnAliasInAnAlias(boolean computeAll) throws Throwable {
        component("""
                double k, x, b, c, y, r;
                alias (double) in = (x, b);
                alias all = (in, c);
                k -> all {make};
                all -> y {sum};
                [x -> y] -> r {at10};""", """
                Object[] make(double k) { return new Object[] { new double[] { k, k + 1 }, k + 2 }; }
                double sum(Object[] all) { double[] in = (double[]) all[0]; return in[0] + in[1] + (Double) all[1]; }
                """);

        assertEquals(19.0, run("c.k = 3;", computeAll).get("c.r"));
    }

    /** The subtask gets x from its caller, so nothing needs the method that computes x (issue #150). */
    @Test
    public void inputIsNotComputedOutsideOnlyForTheSubtask() throws Throwable {
        component("""
                double a, x, y, r;
                a -> x {fail};
                x -> y {sq};
                [x -> y] -> r {at10};""", """
                double fail(double a) { throw new IllegalStateException(); }
                double sq(double x) { return x * x; }
                """);

        assertEquals(100.0, run("c.a = 3;", false).get("c.r"));
    }

    private void component(String spec, String methods) throws IOException {
        Files.writeString(packageDir.resolve("Comp.java"),
                "class Comp {\n/*@ specification Comp {\n" + spec + "\n}@*/\n" + methods + AT_10 + "}\n");
    }

    private SynthesizedProgram run(String values, boolean computeAll) throws Throwable {
        return SynthesizedProgram.fromSpec(packageDir.toFile(),
                "public class Main {\n/*@ specification Main {\nComp c;\n" + values
                + (computeAll ? "" : "\n-> c.r;") + "\n}@*/\n}\n", computeAll).run();
    }
}
