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

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.IntFunction;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/**
 * Writes the planner's plans for 40,000 random specifications as JSON, to be checked
 * with {@code ssp-check} (see {@link PlanExport}). Runs only with
 * {@code -Dcocovila.plans=DIR}.
 * <p>
 * The seeds are fixed and every run makes the same specifications. The numbers in the
 * report of ssp-lean depend on them, so a change here changes these numbers.
 * <p>
 * With {@code -Dcocovila.run=true} it also runs the programs, which takes much longer,
 * and adds the {@code values} they compute to the JSON, or null if a program fails.
 * {@code ssp-run} of ssp-lean runs the plans with the same methods and compares.
 */
@EnabledIfSystemProperty(named = PlanExportTest.PLANS_PROPERTY, matches = ".+")
public class RandomPlansTest {

    private static final int SPECS_PER_SEED = 2000;

    private static final boolean RUN = Boolean.getBoolean("cocovila.run");

    /** Default; repeated subtasks; incremental; no optimization in subtasks; two of them together. */
    private static final List<String> SETTINGS = List.of("def", "rep", "inc", "noopt", "rep+inc");

    @TempDir
    Path packageDir;

    private Random random;

    /** The elements of the aliases, which can be aliases too. */
    private final Map<String, List<String>> aliasElements = new HashMap<>();

    @Test
    public void writePlans() throws Exception {
        Path dir = Files.createDirectories(Path.of(System.getProperty(PlanExportTest.PLANS_PROPERTY)));
        int seed = 2001;
        try {
            for (boolean aliases : new boolean[] { false, true }) {
                for (String settings : SETTINGS) {
                    configurePlanner(settings);
                    for (int i = 0; i < 2; i++, seed++) {
                        Files.writeString(dir.resolve("random-" + seed + ".json"), plans(seed, aliases, settings));
                    }
                }
            }
        } finally {
            configurePlanner("def");
        }
    }

    private String plans(int seed, boolean aliases, String settings) throws IOException {
        random = new Random(seed);
        List<String> problems = new ArrayList<>();
        for (int i = 0; i < SPECS_PER_SEED; i++) {
            List<String> vars = new ArrayList<>();
            int count = 4 + random.nextInt(4);
            for (int v = 0; v < count; v++) {
                vars.add("a" + v);
            }
            StringBuilder methods = new StringBuilder();
            String spec = component(vars, aliases, methods);
            Path component = packageDir.resolve("C.java");
            Files.deleteIfExists(component); // ext4 flushes a file that is overwritten to the disk, which is slow
            Files.writeString(component,
                    "class C {\n/*@ specification C {\n" + spec + "}@*/\n" + methods + "}\n");

            StringBuilder main = new StringBuilder("C c;\n");
            for (String var : some(vars, 1, 3)) {
                main.append("c.").append(var).append(" = 1;\n");
            }
            boolean computeAll = random.nextBoolean();
            if (!computeAll) {
                main.append("-> c.").append(some(vars, 1, 1).get(0)).append(";\n");
            }

            String name = settings + " " + seed + "/" + i + (computeAll ? " all" : " goal");
            SynthesizedProgram[] program = new SynthesizedProgram[1];
            String json = PlanExport.of(name, () -> program[0] = SynthesizedProgram.fromSpec(packageDir.toFile(),
                    "public class Main {\n/*@ specification Main {\n" + main + "}@*/\n}\n", computeAll));
            // One file for all specifications of a seed.
            String problem = json.substring(json.indexOf("[\n") + 2, json.lastIndexOf("\n]}"));
            problems.add(!RUN ? problem : problem.substring(0, problem.length() - 1)
                    + ",\n\"values\":" + values(program[0], vars) + "}");
        }
        return "{\"name\":\"random " + seed + "\",\"problems\":[\n" + String.join(",\n", problems) + "\n]}\n";
    }

    /** What the program computes for each variable. One without a value is 0. */
    private static String values(SynthesizedProgram program, List<String> vars) {
        try {
            program.run();
            List<String> values = new ArrayList<>();
            for (String var : vars) {
                values.add("\"c." + var + "\":" + ((Double) program.get("c." + var)).longValue());
            }
            return "{" + String.join(",", values) + "}";
        } catch (Throwable e) {
            return "null";
        }
    }

    private String component(List<String> vars, boolean aliases, StringBuilder methods) {
        StringBuilder spec = new StringBuilder("double " + String.join(", ", vars) + ";\n");
        List<String> all = new ArrayList<>(vars);
        for (int i = 0; aliases && i < 1 + random.nextInt(2); i++) {
            if (i == 0) {
                aliasElements.put("p0", some(vars, 2, 3));
                spec.append("alias (double) p0 = (").append(String.join(", ", aliasElements.get("p0"))).append(");\n");
            } else {
                List<String> elements = some(vars, 1, 2);
                elements.add(random.nextInt(2), "p0");
                aliasElements.put("p1", elements);
                spec.append("alias p1 = (").append(String.join(", ", elements)).append(");\n");
            }
            all.add("p" + i);
        }
        int relations = 3 + random.nextInt(6);
        for (int i = 0; i < relations; i++) {
            List<String> inputs = some(all, 0, 2);
            int n = random.nextInt(5);
            int subtasks = n < 2 ? 0 : n < 4 ? 1 : 2;
            for (int j = 0; j < subtasks; j++) {
                inputs.add(0, "[" + String.join(", ", some(all, 1, random.nextInt(4) == 0 ? 2 : 1))
                        + " -> " + some(all, 1, 1).get(0) + "]");
            }
            if (inputs.isEmpty()) {
                inputs = some(all, 1, 1);
            }
            List<String> outputs = some(all, 1, random.nextInt(3) == 0 ? 2 : 1);
            spec.append(String.join(", ", inputs)).append(" -> ").append(String.join(", ", outputs))
                    .append(" {f").append(i).append("};\n");
            methods.append(method(i, inputs, outputs));
        }
        return spec.toString();
    }

    /**
     * A method that mixes its number, its inputs and what each subtask computes from two
     * different inputs, so that another value anywhere almost surely changes the result.
     */
    private String method(int number, List<String> inputs, List<String> outputs) {
        List<String> parameters = new ArrayList<>();
        StringBuilder body = new StringBuilder("long h = " + (number + 1) + ";\n");
        Map<Integer, String> values = new HashMap<>();
        int subtask = 0;
        for (String input : inputs) {
            if (!input.startsWith("[")) {
                parameters.add(type(input) + " " + input);
                elements(input, input, values);
                continue;
            }
            parameters.add("Subtask s" + subtask);
            String[] sides = input.substring(1, input.length() - 1).split(" -> ");
            for (int call = 0; call < 2; call++) {
                int j = subtask, k = call;
                String result = "r" + j + k;
                body.append("Object[] ").append(result).append(" = s").append(j).append(".run(new Object[] { ")
                        .append(List.of(sides[0].split(", ")).stream().map(v -> value(v, n -> factor(2, number, j, k, n) + "L"))
                                .collect(Collectors.joining(", "))).append(" });\n");
                Map<Integer, String> results = new HashMap<>();
                elements(sides[1], result + "[0]", results);
                results.forEach((n, value) -> add(body, value, factor(3, j, k, n)));
            }
            subtask++;
        }
        values.forEach((n, value) -> add(body, value, factor(1, n)));
        // The generated code assigns only the first output.
        for (String output : outputs.subList(1, outputs.size())) {
            Map<Integer, String> assigned = new HashMap<>();
            elements(output, output, assigned);
            assigned.keySet().forEach(n -> body.append("this.a").append(n).append(" = ").append(output(n)).append(";\n"));
        }
        return type(outputs.get(0)) + " f" + number + "(" + String.join(", ", parameters) + ") {\n" + body
                + "return " + value(outputs.get(0), RandomPlansTest::output) + ";\n}\n";
    }

    private static final int PRIME = Integer.MAX_VALUE;

    /** A number that depends on the whole key. With it, a product of two values fits into a long. */
    private static long factor(int... key) {
        long h = 7;
        for (int x : key) {
            h = (h * 1000003 + x * 48271 + 11) % PRIME;
        }
        return h % (1 << 20) + 1;
    }

    private static void add(StringBuilder body, String value, long factor) {
        body.append("h = (h + (long) (double) (Double) ").append(value).append(" * ").append(factor)
                .append("L) % ").append(PRIME).append(";\n");
    }

    private static String output(int n) {
        return "(h * " + factor(4, n) + "L + " + n + ") % " + PRIME;
    }

    private static String type(String name) {
        return name.equals("p0") ? "double[]" : name.equals("p1") ? "Object[]" : "double";
    }

    /** Maps the numbers of the variables in {@code name} to their places in the Java value. */
    private void elements(String name, String java, Map<Integer, String> result) {
        if (name.startsWith("a")) {
            result.putIfAbsent(Integer.parseInt(name.substring(1)), java);
            return;
        }
        List<String> elements = aliasElements.get(name);
        for (int i = 0; i < elements.size(); i++) {
            elements(elements.get(i), "((" + type(name) + ") " + java + ")[" + i + "]", result);
        }
    }

    /** A Java value for {@code name}, made of the values of its variables. */
    private String value(String name, IntFunction<String> values) {
        if (name.startsWith("a")) {
            return "(double) (" + values.apply(Integer.parseInt(name.substring(1))) + ")";
        }
        return "new " + type(name) + " { " + aliasElements.get(name).stream().map(e -> value(e, values))
                .collect(Collectors.joining(", ")) + " }";
    }

    /** From {@code min} to {@code max} different names, in random order. */
    private List<String> some(List<String> names, int min, int max) {
        List<String> result = new ArrayList<>(names);
        Collections.shuffle(result, random);
        return new ArrayList<>(result.subList(0, min + random.nextInt(max - min + 1)));
    }

    /** The planner has only a dialog for its settings. */
    private static void configurePlanner(String settings) throws ReflectiveOperationException {
        boolean repeat = settings.contains("rep");
        set("s_isSubtaskRepetitionAllowed", repeat);
        set("s_maxDepth", repeat ? 3 : 2);
        set("s_isIncremental", settings.contains("inc"));
        set("s_disableOptimizationInSubtasks", settings.contains("noopt"));
    }

    private static void set(String name, Object value) throws ReflectiveOperationException {
        Field field = DepthFirstPlanner.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }
}
