package ee.ioc.cs.vsle.editor.code;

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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ee.ioc.cs.vsle.vclass.PackageClass;
import ee.ioc.cs.vsle.vclass.VPackage;

/**
 * A context belongs to the classes of one package; an editor keeps it only for their sources.
 */
public class SpecContextTest {

    @TempDir
    File root;

    private File source( String dir, String className ) throws IOException {
        File d = new File( root, dir );
        d.mkdirs();
        File f = new File( d, className + ".java" );
        Files.writeString( f.toPath(), "public class " + className + " {}\n" );
        return f;
    }

    @Test
    public void filesOfTheDirectoryBelongToIt() throws IOException {
        File adder = source( "pkg", "Adder" );
        File other = source( "elsewhere", "Adder" );
        SpecContext context = SpecContext.forDirectory( adder.getParentFile() );

        assertTrue( context.isSourceOf( adder ) );
        assertTrue( context.isSourceOf( new File( root, "elsewhere/../pkg/Adder.java" ) ), "the same file by another path" );
        assertTrue( context.isSourceOf( new File( adder.getParentFile(), "Missing.java" ) ), "a file not written yet" );
        assertFalse( context.isSourceOf( other ), "a class of the same name in another directory" );
        assertFalse( context.isSourceOf( source( "pkg/sub", "Adder" ) ), "a subdirectory" );
    }

    @Test
    public void mappedSourcesBelongToThePackage() throws IOException {
        File mapped = source( "pkg/impl", "MotorSource" );
        VPackage pkg = new VPackage( new File( root, "pkg/pkg.xml" ) );
        PackageClass motor = new PackageClass( "Motor" );
        motor.setSource( "impl/MotorSource.java" );
        pkg.getClasses().add( motor );
        SpecContext context = SpecContext.forPackage( pkg );

        assertTrue( context.isSourceOf( mapped ), "a source whose name is not the class name, in a subdirectory" );
        assertEquals( mapped.getCanonicalFile(), context.getSourceFile( "Motor" ).getCanonicalFile() );
        assertFalse( context.isSourceOf( source( "pkg/impl", "Unmapped" ) ) );
    }

    @Test
    public void classSourcesDoNotSeeTheVariablesOfAScheme() throws IOException {
        File adder = source( "pkg", "Adder" );
        SpecContext scheme = SpecContext.forDirectory( adder.getParentFile() ).withVariables( Map.of( "adder", "Adder" ) );
        SpecContext source = scheme.withoutVariables();

        assertEquals( Map.of(), source.getVariables() );
        assertEquals( Map.of( "adder", "Adder" ), scheme.getVariables(), "the scheme keeps its variables" );
        assertTrue( source.isSourceOf( adder ), "the same package" );
        assertEquals( adder.getCanonicalFile(), source.getSourceFile( "Adder" ).getCanonicalFile() );
    }

    @Test
    public void onlyClassNamesHaveSources() throws IOException {
        File adder = source( "pkg", "Adder" );
        SpecContext context = SpecContext.forDirectory( adder.getParentFile() );

        assertEquals( adder.getCanonicalFile(), context.getSourceFile( "Adder" ).getCanonicalFile() );
        assertNull( context.getSourceFile( "../pkg/Adder" ) );
        assertNull( context.getSourceFile( "Missing" ) );
        assertNull( context.getSourceFile( "" ) );
    }
}
