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

import java.io.File;
import java.net.URISyntaxException;

import org.junit.jupiter.api.Test;

/**
 * Runs the Scheme Editor's path without the GUI: the package is loaded from
 * its XML descriptor, the scheme from a .syn file, the specification is
 * generated from the scheme, and the synthesized program is compiled and run.
 * <p>
 * The fixture package (src/test/resources/packages/calc) connects a
 * component realized by an expert table to one realized by a Java method.
 */
public class SchemeSynthesisTest {

    private static File fixture(String name) throws URISyntaxException {
        return new File(SchemeSynthesisTest.class.getResource("/packages/calc/" + name).toURI());
    }

    @Test
    public void schemeWithInputsGoalAndConnectionIsComputed() throws Throwable {
        SynthesizedProgram program = SynthesizedProgram
                .fromScheme(fixture("calc.xml"), fixture("pipeline.syn"), false)
                .run(3, 4);

        // mul.x and mul.y are scheme inputs, mul.product comes from the expert table,
        // flows over the connection to scale.in and is scaled by the field value 10
        assertEquals(12, program.get("mul.product"));
        assertEquals(120, program.get("scale.out"));
    }

    private static File literals(String name) throws URISyntaxException {
        return new File(SchemeSynthesisTest.class.getResource("/packages/literals/" + name).toURI());
    }

    /*
     * The fixture package (src/test/resources/packages/literals) gives float,
     * float[] and long fields defaults written without a suffix, as in
     * DemoPackages/Dif ("1.0" for a float), and the schemes leave them so or
     * set them likewise. Java reads 1.5 as a double and 10000000000 as an
     * out-of-range int, so the values must get their type's suffix in the
     * generated program.
     */

    @Test
    public void floatAndLongDefaultsFromThePackageAreUsed() throws Throwable {
        SynthesizedProgram program = SynthesizedProgram
                .fromScheme(literals("literals.xml"), literals("defaults.syn"), false)
                .run();

        // 2 * 1.5 * (0.5 + 0.25) + 10000000000
        assertEquals(10000000002.25, program.get("mixer.out"));
    }

    @Test
    public void floatAndLongValuesFromTheSchemeAreUsed() throws Throwable {
        SynthesizedProgram program = SynthesizedProgram
                .fromScheme(literals("literals.xml"), literals("values.syn"), false)
                .run();

        // 2 * 3.0 * (1.0 + 0.5) + 20000000000
        assertEquals(20000000009.0, program.get("mixer.out"));
    }
}
