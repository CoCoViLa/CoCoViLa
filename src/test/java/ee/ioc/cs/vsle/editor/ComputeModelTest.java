package ee.ioc.cs.vsle.editor;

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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.nio.file.Files;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ee.ioc.cs.vsle.vclass.Scheme;
import ee.ioc.cs.vsle.vclass.VPackage;

/** Models computed by a running program, through {@code ProgramContext.computeModel}. */
public class ComputeModelTest {

    @TempDir
    File packageDir;

    @Test
    public void fieldsOfPrimitiveAndJavaTypes() throws Exception {
        write( "Square", "public class Square {\n"
                + "    /*@ specification Square {\n"
                + "        int n, r;\n"
                + "        String text;\n"
                + "        n -> r {square};\n"
                + "        r -> text {show};\n"
                + "    }@*/\n"
                + "    public int square(int n) { return n * n; }\n"
                + "    public String show(int r) { return \"r=\" + r; }\n"
                + "}\n" );
        assertArrayEquals( new Object[] { 25, "r=25" }, scheme().computeModel( "Square",
                new String[] { "n" }, new String[] { "r", "text" }, new Object[] { 5 }, true ) );
    }

    /** The inner calls must not change the value of a, which the outer ones add last. */
    @Test
    public void nestedCallsOfTheSameModel() throws Exception {
        write( "Sum", "import ee.ioc.cs.vsle.api.ProgramContext;\n"
                + "public class Sum {\n"
                + "    /*@ specification Sum {\n"
                + "        int n, a, p, r;\n"
                + "        n -> a {id};\n"
                + "        a, n -> p {rest};\n"
                + "        a, p -> r {add};\n"
                + "    }@*/\n"
                + "    public int id(int n) { return n; }\n"
                + "    public int add(int a, int p) { return a + p; }\n"
                + "    public int rest(int a, int n) {\n"
                + "        return n == 0 ? 0 : (Integer) ProgramContext.computeModel(\"Sum\",\n"
                + "                new String[] { \"n\" }, new String[] { \"r\" }, new Object[] { n - 1 })[0];\n"
                + "    }\n"
                + "}\n" );
        assertEquals( 15, scheme().computeModel( "Sum",
                new String[] { "n" }, new String[] { "r" }, new Object[] { 5 }, true )[0] );
    }

    private void write( String className, String source ) throws Exception {
        Files.writeString( new File( packageDir, className + ".java" ).toPath(), source );
    }

    private Scheme scheme() {
        RuntimeProperties.setCompilationClasspath( "" );
        VPackage pkg = new VPackage( new File( packageDir, "package.xml" ) );
        SchemeContainer container = new SchemeContainer( pkg, pkg.getDir() );
        Scheme scheme = new Scheme( container );
        container.setScheme( scheme );
        return scheme;
    }
}
