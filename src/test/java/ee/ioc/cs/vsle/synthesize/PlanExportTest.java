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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collection;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests {@link PlanExport}. With {@code -Dcocovila.packages=DIR} and
 * {@code -Dcocovila.plans=DIR}, also writes the plans of all schemes of the
 * packages.
 */
public class PlanExportTest {

    static final String PLANS_PROPERTY = "cocovila.plans";

    @TempDir
    Path packageDir;

    @Test
    public void subtaskWithInputKnownOutside() throws IOException {
        component("Sq", """
                double x, y, r;
                x -> y {sq};
                [x -> y] -> r {at10};""");

        // The body computes y again; its value outside is for another x (issue #144).
        assertEquals("""
                {"name":"test",
                "problems":[
                {"name":"test",
                "attributes":[
                "s.x",
                "s.y",
                "s.r"
                ],
                "relations":[
                {"method":"this: s.x = 3","inputs":[],"outputs":[0],"subtasks":[],"independent":[]},
                {"method":"s: sq","inputs":[0],"outputs":[1],"subtasks":[],"independent":[]},
                {"method":"s: at10","inputs":[],"outputs":[2],"subtasks":[{"inputs":[0],"outputs":[1]}],"independent":[]}
                ],
                "given":[],
                "goals":[2],
                "missed":[],
                "plan":[
                {"relation":2,"bodies":[[{"relation":1,"bodies":[]}]]}
                ]}
                ]}
                """, export("Sq s; s.x = 3; -> s.r;", false));
    }

    @Test
    public void aliasesAreReplacedByTheirElements() throws IOException {
        component("Pair", """
                double a, b, c;
                alias (double) p = (a, b);
                p -> c {f};""");

        assertEquals("""
                {"name":"test",
                "problems":[
                {"name":"test",
                "attributes":[
                "q.a",
                "q.b",
                "q.c"
                ],
                "relations":[
                {"method":"this: q.a = 1","inputs":[],"outputs":[0],"subtasks":[],"independent":[]},
                {"method":"this: q.b = 2","inputs":[],"outputs":[1],"subtasks":[],"independent":[]},
                {"method":"q: f","inputs":[0,1],"outputs":[2],"subtasks":[],"independent":[]}
                ],
                "given":[],
                "goals":[0,1,2],
                "missed":[],
                "plan":[
                {"relation":0,"bodies":[]},
                {"relation":1,"bodies":[]},
                {"relation":2,"bodies":[]}
                ]}
                ]}
                """, export("Pair q; q.a = 1; q.b = 2;", true));
    }

    @Test
    public void overriddenDefaultIsLeftOutAndUnsolvedGoalIsMissed() throws IOException {
        component("Dflt", """
                double x, y, z;
                x = 1;
                x -> y {f};""");

        assertEquals("""
                {"name":"test",
                "problems":[
                {"name":"test",
                "attributes":[
                "d.x",
                "d.y",
                "d.z"
                ],
                "relations":[
                {"method":"this: d.x = 2","inputs":[],"outputs":[0],"subtasks":[],"independent":[]},
                {"method":"d: f","inputs":[0],"outputs":[1],"subtasks":[],"independent":[]}
                ],
                "given":[],
                "goals":[0,1],
                "missed":[2],
                "plan":[
                {"relation":0,"bodies":[]},
                {"relation":1,"bodies":[]}
                ]}
                ]}
                """, export("Dflt d; d.x = 2; -> d.z;", true));
    }

    @Test
    public void goalWithOverriddenDefaultIsComputed() throws IOException {
        component("Dflt", """
                double x;
                x = 1;""");

        assertEquals("""
                {"name":"test",
                "problems":[
                {"name":"test",
                "attributes":[
                "d.x"
                ],
                "relations":[
                {"method":"this: d.x = 2","inputs":[],"outputs":[0],"subtasks":[],"independent":[]}
                ],
                "given":[],
                "goals":[0],
                "missed":[],
                "plan":[
                {"relation":0,"bodies":[]}
                ]}
                ]}
                """, export("Dflt d; d.x = 2; -> d.x;", false));
    }

    @Test
    public void independentSubtaskIsAProblemOfItsOwn() throws IOException {
        component("Ctx", """
                double a, b;
                a -> b {f};""");
        component("Use", """
                double r, q;
                [Ctx |- a -> b] -> r {m};
                [Ctx |- b -> a] -> q {m};""");

        assertEquals("""
                {"name":"test",
                "problems":[
                {"name":"test, independent subtask [Ctx|-a->b]",
                "attributes":[
                "_ctx.a",
                "_ctx.b"
                ],
                "relations":[
                {"method":"_ctx: f","inputs":[0],"outputs":[1],"subtasks":[],"independent":[]}
                ],
                "given":[0],
                "goals":[1],
                "missed":[],
                "plan":[
                {"relation":0,"bodies":[]}
                ]},
                {"name":"test, independent subtask [Ctx|-b->a]",
                "attributes":[
                "_ctx.a",
                "_ctx.b"
                ],
                "relations":[
                {"method":"_ctx: f","inputs":[0],"outputs":[1],"subtasks":[],"independent":[]}
                ],
                "given":[1],
                "goals":[],
                "missed":[0],
                "plan":null},
                {"name":"test",
                "attributes":[
                "u.r",
                "u.q"
                ],
                "relations":[
                {"method":"u: m","inputs":[],"outputs":[0],"subtasks":[],"independent":[0]},
                {"method":"u: m","inputs":[],"outputs":[1],"subtasks":[],"independent":[1]}
                ],
                "given":[],
                "goals":[0],
                "missed":[],
                "plan":[
                {"relation":0,"bodies":[]}
                ]}
                ]}
                """, export("Use u; -> u.r;", false));
    }

    static Collection<Object[]> schemes() throws IOException {
        return PackageCompatibilityTest.schemes();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("schemes")
    public void exportSchemes(String name, File packageXml, File scheme) throws IOException {
        String dir = System.getProperty(PLANS_PROPERTY);
        assumeTrue(scheme != null && dir != null && !dir.isEmpty(), "-D" + PLANS_PROPERTY + " not set");
        String path = name.replace(File.separatorChar, '/');
        assumeTrue(!path.matches("DemoPackages/Kripke/(44|8|bitree3)\\.syn"), "planning takes too long");
        assumeTrue(!path.equals("DemoPackages/_unmaintained/petrinet/example.syn"), "package is broken");

        String json = assertTimeoutPreemptively(Duration.ofSeconds(120),
                () -> PlanExport.of(path, () -> SynthesizedProgram.fromScheme(packageXml, scheme, true)));
        assertNotNull(json, path);
        Files.createDirectories(Path.of(dir));
        Files.writeString(Path.of(dir, path.replace('/', '_') + ".json"), json);
    }

    private void component(String name, String spec) throws IOException {
        Files.writeString(packageDir.resolve(name + ".java"),
                "class " + name + " {\n/*@ specification " + name + " {\n" + spec + "\n}@*/\n}\n");
    }

    private String export(String spec, boolean computeAll) {
        return PlanExport.of("test", () -> SynthesizedProgram.fromSpec(packageDir.toFile(),
                "public class Main {\n/*@ specification Main {\n" + spec + "\n}@*/\n}\n", computeAll));
    }
}
