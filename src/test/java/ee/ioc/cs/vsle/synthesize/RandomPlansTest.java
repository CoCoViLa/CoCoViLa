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
import java.util.List;
import java.util.Random;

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
 */
@EnabledIfSystemProperty(named = PlanExportTest.PLANS_PROPERTY, matches = ".+")
public class RandomPlansTest {

    private static final int SPECS_PER_SEED = 2000;

    /** Default; repeated subtasks; incremental; no optimization in subtasks; two of them together. */
    private static final List<String> SETTINGS = List.of("def", "rep", "inc", "noopt", "rep+inc");

    @TempDir
    Path packageDir;

    private Random random;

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
            Path component = packageDir.resolve("C.java");
            Files.deleteIfExists(component); // ext4 flushes a file that is overwritten to the disk, which is slow
            Files.writeString(component,
                    "class C {\n/*@ specification C {\n" + component(vars, aliases) + "}@*/\n}\n");

            StringBuilder main = new StringBuilder("C c;\n");
            for (String var : some(vars, 1, 3)) {
                main.append("c.").append(var).append(" = 1;\n");
            }
            boolean computeAll = random.nextBoolean();
            if (!computeAll) {
                main.append("-> c.").append(some(vars, 1, 1).get(0)).append(";\n");
            }

            String name = settings + " " + seed + "/" + i + (computeAll ? " all" : " goal");
            String json = PlanExport.of(name, () -> SynthesizedProgram.fromSpec(packageDir.toFile(),
                    "public class Main {\n/*@ specification Main {\n" + main + "}@*/\n}\n", computeAll));
            // One file for all specifications of a seed.
            problems.add(json.substring(json.indexOf("[\n") + 2, json.lastIndexOf("\n]}")));
        }
        return "{\"name\":\"random " + seed + "\",\"problems\":[\n" + String.join(",\n", problems) + "\n]}\n";
    }

    private String component(List<String> vars, boolean aliases) {
        StringBuilder spec = new StringBuilder("double " + String.join(", ", vars) + ";\n");
        List<String> all = new ArrayList<>(vars);
        for (int i = 0; aliases && i < 1 + random.nextInt(2); i++) {
            if (i == 0) {
                spec.append("alias (double) p0 = (").append(String.join(", ", some(vars, 2, 3))).append(");\n");
            } else {
                List<String> elements = some(vars, 1, 2);
                elements.add(random.nextInt(2), "p0");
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
            spec.append(String.join(", ", inputs)).append(" -> ")
                    .append(String.join(", ", some(all, 1, random.nextInt(3) == 0 ? 2 : 1)))
                    .append(" {f").append(i).append("};\n");
        }
        return spec.toString();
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
