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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ee.ioc.cs.vsle.ccl.CompileException;

/**
 * End-to-end synthesis: specifications are parsed, planned, turned into Java
 * code, compiled in-process with ecj and executed; the tests check the
 * values the generated program computes.
 */
public class SynthesisTest {

    private static final String ADDER =
            "class Adder {\n" +
            "    /*@ specification Adder {\n" +
            "        double a, b, sum;\n" +
            "        a, b -> sum {add};\n" +
            "    }@*/\n" +
            "    double add(double a, double b) { return a + b; }\n" +
            "}\n";

    @TempDir
    File packageDir;

    private void component(String name, String source) throws IOException {
        Files.write(new File(packageDir, name + ".java").toPath(),
                source.getBytes(StandardCharsets.UTF_8));
    }

    private SynthesizedProgram synthesize(String rootSpec, boolean computeAll) {
        return SynthesizedProgram.fromSpec(packageDir, rootSpec, computeAll);
    }

    private static String root(String spec) {
        return "public class Main {\n    /*@ specification Main {\n" + spec + "\n    }@*/\n}\n";
    }

    @Test
    public void axiomIsRealizedByComponentMethod() throws Throwable {
        component("Adder", ADDER);

        SynthesizedProgram program = synthesize(root(
                "Adder x;\n" +
                "x.a = 1.5;\n" +
                "x.b = 2;"), true).run();

        assertEquals(3.5, (Double) program.get("x.sum"), 0);
    }

    @Test
    public void valuesFlowBetweenComponentsThroughEqualities() throws Throwable {
        component("Adder", ADDER);

        // the same shape the Scheme Editor generates for a port connection
        SynthesizedProgram program = synthesize(root(
                "Adder x, y;\n" +
                "x.a = 1;\n" +
                "x.b = 2;\n" +
                "y.b = 10;\n" +
                "y.a = x.sum;"), true).run();

        assertEquals(13.0, (Double) program.get("y.sum"), 0);
    }

    @Test
    public void equationIsSolvedForTheUnknownVariable() throws Throwable {
        component("Rect",
                "class Rect {\n" +
                "    /*@ specification Rect {\n" +
                "        double w, h, area;\n" +
                "        area = w * h;\n" +
                "    }@*/\n" +
                "}\n");

        SynthesizedProgram forward = synthesize(root(
                "Rect r;\n" +
                "r.w = 3;\n" +
                "r.h = 4;"), true).run();
        assertEquals(12.0, (Double) forward.get("r.area"), 0);

        SynthesizedProgram inverse = synthesize(root(
                "Rect r;\n" +
                "r.w = 3;\n" +
                "r.area = 12;"), true).run();
        assertEquals(4.0, (Double) inverse.get("r.h"), 0);
    }

    @Test
    public void goalDirectedPlanningRunsOnlyWhatTheGoalNeeds() throws Throwable {
        component("Probe",
                "class Probe {\n" +
                "    /*@ specification Probe {\n" +
                "        int a, b, c;\n" +
                "        a -> b {copy};\n" +
                "        a -> c {fail};\n" +
                "    }@*/\n" +
                "    int copy(int a) { return a; }\n" +
                "    int fail(int a) { throw new IllegalStateException(\"not needed for the goal\"); }\n" +
                "}\n");

        String spec = root(
                "Probe p;\n" +
                "p.a = 7;\n" +
                "-> p.b;");

        assertEquals(7, synthesize(spec, false).run().get("p.b"));

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> synthesize(spec, true).run(),
                "computing everything must also run the axiom that is not needed for the goal");
        assertEquals("not needed for the goal", e.getMessage());
    }

    /**
     * compute() takes the goal inputs in the order the goal declares them,
     * whatever numbers the variables got from the global variable counter.
     */
    @Test
    public void goalInputsArePassedAsComputeArgumentsInDeclaredOrder() throws Throwable {
        component("Difference",
                "class Difference {\n" +
                "    /*@ specification Difference {\n" +
                "        double a, b, diff;\n" +
                "        a, b -> diff {subtract};\n" +
                "    }@*/\n" +
                "    double subtract(double a, double b) { return a - b; }\n" +
                "}\n");
        String spec = root(
                "Difference d;\n" +
                "d.a, d.b -> d.diff;");

        // Start numbering the variables at each position of a 16-slot hash table,
        // so an order derived from hash codes differs from the declared one at least once.
        for (int slot = 0; slot < 16; slot++) {
            while (RelType.nextVarNr() % 16 != slot) {
                // advance the counter
            }
            SynthesizedProgram program = synthesize(spec, false).run(10.0, 3.0);
            assertEquals(7.0, (Double) program.get("d.diff"), 0, "variable numbering starting at slot " + slot);
        }
    }

    @Test
    public void subtaskIsSynthesizedAndInvokedByTheComponent() throws Throwable {
        component("Factorial",
                "class Factorial {\n" +
                "    /*@ specification Factorial {\n" +
                "        double n, f, arg, val;\n" +
                "        [arg -> val], n -> f {fact};\n" +
                "        val = arg - 1;\n" +
                "    }@*/\n" +
                "    double fact(Subtask predecessor, double n) {\n" +
                "        if (n == 0) return 1;\n" +
                "        double prev = (Double) predecessor.run(new Object[] { n })[0];\n" +
                "        return n * fact(predecessor, prev);\n" +
                "    }\n" +
                "}\n");

        SynthesizedProgram program = synthesize(root(
                "Factorial x;\n" +
                "x.n = 5;"), true).run();

        assertEquals(120.0, (Double) program.get("x.f"), 0);
    }

    /**
     * An independent subtask is planned once. Its plan must still be there after
     * another independent subtask with a subtask of its own (issue #145).
     */
    @Test
    public void independentSubtaskIsReusedAfterAnotherWithItsOwnSubtask() throws Throwable {
        component("C1", """
                class C1 {
                    /*@ specification C1 {
                        double x, y;
                        x -> y {f};
                    }@*/
                    double f(double x) { return x + 1; }
                }
                """);
        component("C2", """
                class C2 {
                    /*@ specification C2 {
                        double u, v, p, q;
                        [p -> q], u -> v {h};
                        p -> q {f};
                    }@*/
                    double f(double p) { return p; }
                    double h(Subtask s, double u) { return u + (Double) s.run(new Object[] { 1.0 })[0]; }
                }
                """);
        component("UseC1", """
                class UseC1 {
                    /*@ specification UseC1 {
                        double r;
                        [C1 |- x -> y] -> r {m};
                    }@*/
                    double m(Subtask s) { return (Double) s.run(new Object[] { 1.0 })[0]; }
                }
                """);
        component("UseC2", """
                class UseC2 {
                    /*@ specification UseC2 {
                        double r;
                        [C2 |- u -> v] -> r {m};
                    }@*/
                    double m(Subtask s) { return (Double) s.run(new Object[] { 5.0 })[0]; }
                }
                """);

        SynthesizedProgram program = synthesize(root(
                "UseC1 a;\n" +
                "UseC2 b;\n" +
                "UseC1 c;\n" +
                "-> a.r, b.r, c.r;"), false).run();

        assertEquals(2.0, program.get("a.r"));
        assertEquals(6.0, program.get("b.r"));
        assertEquals(2.0, program.get("c.r"));
    }

    /**
     * The optimizer removes {fa}, as {g} also gives a. This does not make
     * the goal a unsolved (issue #146).
     */
    @Test
    public void independentSubtaskIsSolvedWhenTwoRelationsGiveAGoal() throws Throwable {
        component("N", """
                class N {
                    /*@ specification N {
                        int x, a, b, c;
                        alias (int) al = (a, b);
                        x -> a {fa};
                        a -> c {k};
                        x -> al {g};
                    }@*/
                    int fa(int x) { return 1; }
                    int k(int a) { return a * 10; }
                    int[] g(int x) { return new int[] { 2, 7 }; }
                }
                """);
        component("V", """
                class V {
                    /*@ specification V {
                        int r;
                        [N |- x -> a, b, c] -> r {m};
                    }@*/
                    int m(Subtask s) {
                        Object[] out = s.run(new Object[] { 1 });
                        return 100 * (Integer) out[0] + 10 * (Integer) out[1] + (Integer) out[2];
                    }
                }
                """);

        SynthesizedProgram program = synthesize(root("V v;\n-> v.r;"), false).run();

        assertEquals(290, program.get("v.r"));
    }

    /**
     * Independent subtasks are the same only if their inputs and outputs are,
     * in the same order (issue #147).
     */
    @Test
    public void independentSubtasksWithTheSameVariablesAreNotMixedUp() throws Throwable {
        component("Ctx", """
                class Ctx {
                    /*@ specification Ctx {
                        int a, b, c;
                        a, b -> c {minus};
                        a -> b {ten};
                    }@*/
                    int minus(int a, int b) { return a - b; }
                    int ten(int a) { return 10 * a; }
                }
                """);
        component("U", """
                class U {
                    /*@ specification U {
                        int r1, r2, r3;
                        [Ctx |- a, b -> c] -> r1 {m1};
                        [Ctx |- a -> b, c] -> r2 {m2};
                        [Ctx |- b, a -> c] -> r3 {m1};
                    }@*/
                    int m1(Subtask s) { return (Integer) s.run(new Object[] { 1, 2 })[0]; }
                    int m2(Subtask s) { return (Integer) s.run(new Object[] { 1 })[1]; }
                }
                """);

        SynthesizedProgram program = synthesize(root("U u;\n-> u.r1, u.r2, u.r3;"), false).run();

        assertEquals(-1, program.get("u.r1"));
        assertEquals(-9, program.get("u.r2"));
        assertEquals(1, program.get("u.r3"));
    }

    /** A method gets an object for each subtask of its relation, also if they are the same (issue #158). */
    @Test
    public void sameIndependentSubtaskTwiceGivesTwoObjects() throws Throwable {
        component("Counter", """
                class Counter {
                    /*@ specification Counter {
                        int a, b;
                        a -> b {count};
                    }@*/
                    int calls;
                    int count(int a) { return a + ++calls; }
                }
                """);
        component("U", """
                class U {
                    /*@ specification U {
                        int r;
                        [Counter |- a -> b], [Counter |- a -> b] -> r {m};
                    }@*/
                    int m(Subtask s, Subtask t) {
                        return (Integer) s.run(new Object[] { 100 })[0] + (Integer) t.run(new Object[] { 20 })[0];
                    }
                }
                """);

        SynthesizedProgram program = synthesize(root("U u;\n-> u.r;"), false).run();

        assertEquals(101 + 21, program.get("u.r"));
    }

    @Test
    public void typedAliasIsPassedAsTypedArray() throws Throwable {
        component("Sum",
                "class Sum {\n" +
                "    /*@ specification Sum {\n" +
                "        double a, b, c, total;\n" +
                "        alias (double) values = (a, b, c);\n" +
                "        values -> total {sum};\n" +
                "    }@*/\n" +
                "    double sum(double[] values) {\n" +
                "        double total = 0;\n" +
                "        for (double v : values) total += v;\n" +
                "        return total;\n" +
                "    }\n" +
                "}\n");

        SynthesizedProgram program = synthesize(root(
                "Sum s;\n" +
                "s.a = 1;\n" +
                "s.b = 2;\n" +
                "s.c = 3;"), true).run();

        assertEquals(6.0, (Double) program.get("s.total"), 0);
    }

    /** The alias p is an argument itself and also an element of the argument q. */
    @Test
    public void aliasIsPassedTogetherWithAnAliasThatContainsIt() throws Throwable {
        component("Nested",
                "class Nested {\n" +
                "    /*@ specification Nested {\n" +
                "        double a, b, c, r;\n" +
                "        alias (double) p = (a, b);\n" +
                "        alias q = (p, c);\n" +
                "        p, q -> r {f};\n" +
                "    }@*/\n" +
                "    double f(double[] p, Object[] q) {\n" +
                "        return p[0] + 10 * ((double[]) q[0])[1] + 100 * (Double) q[1];\n" +
                "    }\n" +
                "}\n");

        SynthesizedProgram program = synthesize(root(
                "Nested n;\n" +
                "n.a = 1;\n" +
                "n.b = 2;\n" +
                "n.c = 3;"), true).run();

        assertEquals(321.0, program.get("n.r"));
    }

    @Test
    public void untypedAliasIsPassedAsObjectArray() throws Throwable {
        component("Describe",
                "class Describe {\n" +
                "    /*@ specification Describe {\n" +
                "        int count;\n" +
                "        String label, text;\n" +
                "        alias parts = (count, label);\n" +
                "        parts -> text {join};\n" +
                "    }@*/\n" +
                "    String join(Object[] parts) {\n" +
                "        return parts[0] + \" \" + parts[1];\n" +
                "    }\n" +
                "}\n");

        SynthesizedProgram program = synthesize(root(
                "Describe d;\n" +
                "d.count = 3;\n" +
                "d.label = \"apples\";"), true).run();

        assertEquals("3 apples", program.get("d.text"));
    }

    @Test
    public void compilationErrorsInComponentCodeAreReported() throws Throwable {
        component("Broken",
                "class Broken {\n" +
                "    /*@ specification Broken {\n" +
                "        int a, b;\n" +
                "        a -> b {calc};\n" +
                "    }@*/\n" +
                "    int calc(int a) { return \"not an int\"; }\n" +
                "}\n");

        SynthesizedProgram program = synthesize(root(
                "Broken x;\n" +
                "x.a = 1;"), true);
        CompileException e = assertThrows(CompileException.class, program::compile);
        assertTrue(e.getMessage().contains("Type mismatch: cannot convert from String to int"), e.getMessage());
    }

    @Test
    public void componentsCanUseJava8LanguageFeaturesAndLibraries() throws Throwable {
        component("Stats",
                "import java.util.Arrays;\n" +
                "import java.util.function.DoubleUnaryOperator;\n" +
                "class Stats {\n" +
                "    /*@ specification Stats {\n" +
                "        double a, b, c, sumOfSquares;\n" +
                "        a, b, c -> sumOfSquares {calc};\n" +
                "    }@*/\n" +
                "    double calc(double a, double b, double c) {\n" +
                "        DoubleUnaryOperator square = x -> x * x;\n" +
                "        return Arrays.stream(new double[] { a, b, c }).map(square).sum();\n" +
                "    }\n" +
                "}\n");

        SynthesizedProgram program = synthesize(root(
                "Stats s;\n" +
                "s.a = 1;\n" +
                "s.b = 2;\n" +
                "s.c = 3;"), true).run();

        assertEquals(14.0, (Double) program.get("s.sumOfSquares"), 0);
    }

    /** Package code is compiled at the Java level of CoCoViLa's minimum supported Java version. */
    @Test
    public void componentsCanUseJava17LanguageFeatures() throws Throwable {
        component("Shapes",
                "class Shapes {\n" +
                "    /*@ specification Shapes {\n" +
                "        int sides;\n" +
                "        double size, area;\n" +
                "        String description;\n" +
                "        sides, size -> area {area};\n" +
                "        sides, area -> description {describe};\n" +
                "    }@*/\n" +
                "    record Polygon(int sides, double size) {}\n" +
                "    double area(int sides, double size) {\n" +
                "        Object shape = new Polygon(sides, size);\n" +
                "        if (shape instanceof Polygon p && p.sides() == 4) return p.size() * p.size();\n" +
                "        throw new IllegalArgumentException(\"only squares\");\n" +
                "    }\n" +
                "    String describe(int sides, double area) {\n" +
                "        var name = switch (sides) {\n" +
                "            case 3 -> \"triangle\";\n" +
                "            case 4 -> \"square\";\n" +
                "            default -> \"polygon\";\n" +
                "        };\n" +
                "        return \"\"\"\n" +
                "            %s of area %s\"\"\".formatted(name, area);\n" +
                "    }\n" +
                "}\n");

        SynthesizedProgram program = synthesize(root(
                "Shapes s;\n" +
                "s.sides = 4;\n" +
                "s.size = 1.5;"), true).run();

        assertEquals("square of area 2.25", program.get("s.description"));
    }

    /**
     * Packages in the wild draw charts with JFreeChart, which CoCoViLa ships
     * for them; component code must keep compiling and linking against it.
     */
    @Test
    public void componentsCanUseTheBundledJFreeChart() throws Throwable {
        component("Series",
                "import org.jfree.data.xy.XYSeries;\n" +
                "import org.jfree.data.xy.XYSeriesCollection;\n" +
                "class Series {\n" +
                "    /*@ specification Series {\n" +
                "        int n, count;\n" +
                "        n -> count {build};\n" +
                "    }@*/\n" +
                "    int build(int n) {\n" +
                "        XYSeries series = new XYSeries(\"squares\");\n" +
                "        for (int i = 0; i < n; i++) series.add(i, i * i);\n" +
                "        return new XYSeriesCollection(series).getItemCount(0);\n" +
                "    }\n" +
                "}\n");

        SynthesizedProgram program = synthesize(root(
                "Series s;\n" +
                "s.n = 5;"), true).run();

        assertEquals(5, program.get("s.count"));
    }
}
