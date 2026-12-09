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

import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Compatibility check against real CoCoViLa packages: every scheme found under
 * the directory given by the {@code cocovila.packages} system property is
 * loaded with its package, synthesized and compiled with ecj. The generated
 * programs are not run, as many of them open windows or run simulations.
 * <p>
 * Skipped unless the property is set; CI checks out the public packages from
 * github.com/CoCoViLa and runs this test against them.
 */
public class PackageCompatibilityTest {

    static final String PACKAGES_PROPERTY = "cocovila.packages";

    /**
     * Schemes that do not synthesize or compile for reasons unrelated to the
     * CoCoViLa version, by path prefix relative to the packages directory; they
     * are skipped with the reason shown. Remove an entry once its cause is fixed.
     */
    private static final String[][] KNOWN_ISSUES = {
        { "DemoPackages/_unmaintained/", "package is unmaintained" },
        { "DemoPackages/Dif/ex2.syn", "float field value is generated as a double literal" },
        { "DemoPackages/Dif/example.syn", "float field value is generated as a double literal" },
        { "DemoPackages/Dif/ode1.syn", "float field value is generated as a double literal" },
        { "DemoPackages/Dif/ode2_cos.syn", "float field value is generated as a double literal" },
        { "DemoPackages/Dif/ode2_cos_rk2.syn", "float field value is generated as a double literal" },
        { "DemoPackages/Dif/ode2_cos_rk4.syn", "float field value is generated as a double literal" },
        { "DemoPackages/Dif/oscillator.syn", "float field value is generated as a double literal" },
        { "DemoPackages/Dif/predator-prey_euler.syn", "float field value is generated as a double literal" },
        { "DemoPackages/Kripke/44.syn", "planning takes longer than the timeout" },
        { "DemoPackages/Kripke/8.syn", "planning takes longer than the timeout" },
        { "DemoPackages/Kripke/bitree3.syn", "planning takes longer than the timeout" },
        { "HydraulicsDemo/1TubeZ_3D.syn", "requires Java 3D (javax.media.j3d)" },
        { "HydraulicsDemo/28TubeG_p1_step_3D.syn", "requires Java 3D (javax.media.j3d)" },
        { "HydraulicsDemo/6TubeG_1Tubeg_3D.syn", "requires Java 3D (javax.media.j3d)" },
        { "HydraulicsDemo/TubeG_Sil_RY_TH_TZ_2x3D.syn", "requires Java 3D (javax.media.j3d)" },
        { "HydraulicsDemo/TubeG_Sil_RY_TH_V_2x3D.syn", "requires Java 3D (javax.media.j3d)" },
    };

    /** Generous; a scheme that takes longer has hit a planning blow-up. */
    private static final Duration TIMEOUT = Duration.ofSeconds(120);

    private static final Pattern SCHEME_PACKAGE = Pattern.compile("<scheme[^>]*\\spackage=\"([^\"]+)\"");
    private static final Pattern PACKAGE_NAME = Pattern.compile("<package[^>]*>\\s*<name>([^<]+)</name>");

    /** Arguments of {@link #schemeSynthesizesAndCompiles}: name, package descriptor, scheme. */
    static Collection<Object[]> schemes() throws IOException {
        String dir = System.getProperty(PACKAGES_PROPERTY);
        if (dir == null || dir.isEmpty()) {
            return Collections.singletonList(new Object[] { "skipped: -D" + PACKAGES_PROPERTY + " not set", null, null });
        }
        Path root = new File(dir).toPath();
        List<Object[]> result = new ArrayList<Object[]>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path syn : files.filter(p -> p.toString().endsWith(".syn")).sorted().collect(Collectors.toList())) {
                String packageName = firstGroup(SCHEME_PACKAGE, syn);
                File xml = packageName == null ? null : findPackageXml(syn.getParent(), packageName);
                result.add(new Object[] { root.relativize(syn).toString(), xml, syn.toFile() });
            }
        }
        if (result.isEmpty()) {
            throw new IllegalStateException("No schemes found under " + root);
        }
        return result;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("schemes")
    public void schemeSynthesizesAndCompiles(String name, File packageXml, File scheme) {
        assumeTrue(scheme != null);
        String path = name.replace(File.separatorChar, '/');
        for (String[] issue : KNOWN_ISSUES) {
            assumeTrue(!path.startsWith(issue[0]), "known issue: " + issue[1]);
        }
        if (packageXml == null) {
            throw new AssertionError(path + ": no package descriptor found");
        }
        // Failures name the scheme, as the build log identifies a parameterized
        // test only by its index. Planning does not react to interrupts, so a
        // scheme that times out is left running in its own thread.
        assertTimeoutPreemptively(TIMEOUT, () -> {
            SynthesizedProgram program = null;
            try {
                program = SynthesizedProgram.fromScheme(packageXml, scheme, true);
                program.compile();
            } catch (Exception e) {
                String problems = program != null && !program.packageProblems.isEmpty()
                        ? "\npackage problems: " + program.packageProblems : "";
                throw new AssertionError(path + ": " + e + problems, e);
            }
        }, () -> path + ": synthesis did not finish in time");
    }

    private static File findPackageXml(Path dir, String packageName) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            for (Path xml : files.filter(p -> p.toString().endsWith(".xml")).sorted().collect(Collectors.toList())) {
                if (packageName.equals(firstGroup(PACKAGE_NAME, xml))) {
                    return xml.toFile();
                }
            }
        }
        return null;
    }

    private static String firstGroup(Pattern pattern, Path file) throws IOException {
        Matcher m = pattern.matcher(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        return m.find() ? m.group(1).trim() : null;
    }
}
